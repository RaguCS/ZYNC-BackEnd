package com.zync.chatservice.service;

import com.zync.chatservice.dto.request.EditMessageRequest;
import com.zync.chatservice.dto.request.ForwardMessageRequest;
import com.zync.chatservice.dto.request.ReadReceiptRequest;
import com.zync.chatservice.dto.request.SendMessageRequest;
import com.zync.chatservice.dto.response.MessageResponse;
import com.zync.chatservice.kafka.ChatEventPublisher;
import com.zync.common.exception.ApiException;
import com.zync.common.exception.ErrorCode;
import com.zync.chatservice.model.cassandra.CassandraMessage;
import com.zync.chatservice.model.entity.*;
import com.zync.chatservice.model.enums.DeleteScope;
import com.zync.chatservice.model.enums.MessageStatus;
import com.zync.chatservice.model.enums.MessageType;
import com.zync.chatservice.repository.*;
import com.zync.chatservice.repository.cassandra.CassandraMessageRepository;
import com.zync.common.tracing.Traced;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class MessageService {

    private final MessageRepository messageRepository;
    private final ConversationRepository conversationRepository;
    private final ConversationMemberRepository memberRepository;
    private final MessageReceiptRepository receiptRepository;
    private final UserRepository userRepository;
    private final UserResolver userResolver;
    private final ChatEventPublisher chatEventPublisher;
    private final SimpMessagingTemplate messagingTemplate;

    // Optional — present only when zync.features.database.cassandra-enabled=true
    // and the dev profile is not active. In dev, this is Optional.empty() and the
    // dual-write is a no-op. Astra writes happen AFTER the Postgres commit so a
    // rolled-back transaction never leaves a phantom row in Cassandra.
    private final Optional<CassandraMessageRepository> cassandraMessageRepository;

    /** #18 — POST /conversations/:convId/messages — Send message (also covers #27 type=POLL)
     *
     * Request: { "type":"TEXT", "content", "replyToMessageId", "mentions":[], "viewOnce", "maxViews", "disappearsAt", "metadata" }
     * Media variant: { "type":"IMAGE", "content":null, "metadata": { "url", "mimeType", "size", "width", "height", "fileName", "blurHash" }, "viewOnce":true, "maxViews":1 }
     *
     * Response 201: { id, conversationId, sender:{id,username,displayName,avatarUrl}, type, content, mentions, replyTo, forwardedFrom, viewOnce, maxViews, status:"SENT", reactions:{}, isPinned, disappearsAt, editedAt, deletedAt, createdAt }
     *
     * Errors: 404 CONVERSATION_NOT_FOUND, 403 NOT_A_MEMBER, 429 RATE_LIMIT_EXCEEDED
     */
    @Transactional
    @Traced("sendMessage")
    public MessageResponse sendMessage(String userId, String convId, SendMessageRequest request) {
        Conversation conversation = conversationRepository.findById(convId)
                .orElseThrow(() -> new ApiException(ErrorCode.CONVERSATION_NOT_FOUND));

        memberRepository.findByConversationIdAndUserId(convId, userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_A_MEMBER));

        User sender = userResolver.resolveUser(userId);

        String msgId = "msg_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);

        Message message = Message.builder()
                .id(msgId)
                .conversation(conversation)
                .sender(sender)
                .type(MessageType.valueOf(request.getType()))
                .content(request.getContent())
                .mentions(request.getMentions())
                .replyToMessageId(request.getReplyToMessageId())
                .viewOnce(request.isViewOnce())
                .maxViews(request.getMaxViews())
                .disappearsAt(request.getDisappearsAt())
                .metadata(request.getMetadata())
                .status(MessageStatus.SENT)
                .build();
        // saveAndFlush so @CreationTimestamp is populated before we build the
        // Cassandra row — Cassandra's primary key is (conversation_id, created_at),
        // so future edits/deletes need the same timestamp to UPSERT the same row.
        message = messageRepository.saveAndFlush(message);

        conversation.setLastActivityAt(Instant.now());
        conversationRepository.save(conversation);

        MessageResponse response = mapToMessageResponse(message);

        // Dual-write to Astra Cassandra (high-throughput read store).
        // Postgres is the source of truth; we only persist to Cassandra after
        // the Postgres commit succeeds.
        scheduleCassandraUpsert(message);

        // Publish Kafka event
        chatEventPublisher.publishMessageCreated(convId, msgId, userId);

        // Publish mention events if any
        if (request.getMentions() != null && !request.getMentions().isEmpty()) {
            chatEventPublisher.publishMentions(convId, msgId, userId, request.getMentions());
        }

        // Broadcast to WebSocket subscribers
        messagingTemplate.convertAndSend("/topic/conversation." + convId, (Object) Map.of(
                "eventType", "MESSAGE_CREATED",
                "conversationId", convId,
                "timestamp", Instant.now().toString(),
                "payload", response
        ));

        return response;
    }

    /** #19 — GET /conversations/:convId/messages?limit=30&cursor=msg_xyz — Message history */
    @Traced("getMessages")
    public List<MessageResponse> getMessages(String userId, String convId, int limit, String cursor) {
        memberRepository.findByConversationIdAndUserId(convId, userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_A_MEMBER));

        List<Message> messages = messageRepository
                .findByConversationIdAndDeletedAtIsNullOrderByCreatedAtDesc(convId, PageRequest.of(0, limit));

        return messages.stream().map(this::mapToMessageResponse).toList();
    }

    /** #20 — PATCH /conversations/:convId/messages/:messageId — Edit message
     * Request: { "content", "mentions":[] }
     * Only sender can edit. Sets editedAt. Kafka publishes MESSAGE_EDITED event.
     * Errors: 404 MESSAGE_NOT_FOUND, 403 FORBIDDEN_EDIT
     */
    @Transactional
    @Traced("editMessage")
    public MessageResponse editMessage(String userId, String convId, String messageId, EditMessageRequest request) {
        Message message = messageRepository.findByIdAndConversationId(messageId, convId)
                .orElseThrow(() -> new ApiException(ErrorCode.MESSAGE_NOT_FOUND));

        if (!message.getSender().getId().equals(userId)) {
            throw new ApiException(ErrorCode.FORBIDDEN_EDIT);
        }

        if (request.getContent() != null) message.setContent(request.getContent());
        if (request.getMentions() != null) message.setMentions(request.getMentions());
        message.setEditedAt(Instant.now());
        messageRepository.save(message);

        MessageResponse response = mapToMessageResponse(message);

        // Mirror the edit into Cassandra after the Postgres commit succeeds.
        scheduleCassandraUpsert(message);

        // Publish Kafka event
        chatEventPublisher.publishMessageEdited(convId, messageId, userId);

        // Broadcast to WebSocket subscribers
        messagingTemplate.convertAndSend("/topic/conversation." + convId, (Object) Map.of(
                "eventType", "MESSAGE_EDITED",
                "conversationId", convId,
                "timestamp", Instant.now().toString(),
                "payload", response
        ));

        return response;
    }

    /** #21 — DELETE /conversations/:convId/messages/:messageId?scope=EVERYONE — Delete message
     * scope: ME (hides for caller only) | EVERYONE (soft delete, requires sender or ADMIN). Returns 204.
     * Errors: 404 MESSAGE_NOT_FOUND, 403 FORBIDDEN_DELETE
     */
    @Transactional
    @Traced("deleteMessage")
    public void deleteMessage(String userId, String convId, String messageId, String scope) {
        Message message = messageRepository.findByIdAndConversationId(messageId, convId)
                .orElseThrow(() -> new ApiException(ErrorCode.MESSAGE_NOT_FOUND));

        DeleteScope deleteScope = DeleteScope.valueOf(scope);

        if (deleteScope == DeleteScope.EVERYONE) {
            if (!message.getSender().getId().equals(userId)) {
                throw new ApiException(ErrorCode.FORBIDDEN_DELETE);
            }
            message.setDeletedAt(Instant.now());
            messageRepository.save(message);

            // Mirror the soft-delete into Cassandra so the row carries deletedAt.
            scheduleCassandraUpsert(message);

            // Publish Kafka event
            chatEventPublisher.publishMessageDeleted(convId, messageId, userId, scope);

            // Broadcast to WebSocket subscribers
            messagingTemplate.convertAndSend("/topic/conversation." + convId, (Object) Map.of(
                    "eventType", "MESSAGE_DELETED",
                    "conversationId", convId,
                    "timestamp", Instant.now().toString(),
                    "payload", Map.of("messageId", messageId, "scope", scope)
            ));
        }
        // TODO: For DeleteScope.ME, add to user's hidden messages list
    }

    /** #22 — POST /conversations/:convId/messages/:messageId/receipts — Mark as read
     * Request: { "status": "READ" }
     * Updates message_receipts row. Also updates conversation_members.last_read_message_id. Kafka publishes READ_RECEIPT event.
     */
    @Transactional
    @Traced("markAsRead")
    public void markAsRead(String userId, String convId, String messageId, ReadReceiptRequest request) {
        messageRepository.findByIdAndConversationId(messageId, convId)
                .orElseThrow(() -> new ApiException(ErrorCode.MESSAGE_NOT_FOUND));

        User user = userResolver.resolveUser(userId);
        Message msg = messageRepository.findById(messageId).orElseThrow();

        MessageReceipt receipt = receiptRepository.findByMessageIdAndUserId(messageId, userId)
                .orElse(MessageReceipt.builder()
                        .message(msg)
                        .user(user)
                        .build());

        receipt.setStatus(MessageStatus.valueOf(request.getStatus()));
        receipt.setReadAt(Instant.now());
        receiptRepository.save(receipt);

        // Update last read message in conversation member
        memberRepository.findByConversationIdAndUserId(convId, userId).ifPresent(cm -> {
            cm.setLastReadMessageId(messageId);
            cm.setUnreadCount(0);
            memberRepository.save(cm);
        });

        // Publish Kafka event
        chatEventPublisher.publishReadReceipt(convId, messageId, userId);

        // Broadcast to WebSocket subscribers
        messagingTemplate.convertAndSend("/topic/conversation." + convId, (Object) Map.of(
                "eventType", "READ_RECEIPT",
                "conversationId", convId,
                "timestamp", Instant.now().toString(),
                "payload", Map.of("messageId", messageId, "userId", userId)
        ));
    }

    /** #23 — POST /conversations/:convId/messages/:messageId/forward — Forward message
     * Request: { "targetConversationIds": ["conv_xyz111", "conv_pqr222"] }
     */
    @Transactional
    @Traced("forwardMessage")
    public List<MessageResponse> forwardMessage(String userId, String convId, String messageId,
                                                 ForwardMessageRequest request) {
        Message original = messageRepository.findByIdAndConversationId(messageId, convId)
                .orElseThrow(() -> new ApiException(ErrorCode.MESSAGE_NOT_FOUND));

        User sender = userResolver.resolveUser(userId);

        return request.getTargetConversationIds().stream().map(targetConvId -> {
            Conversation targetConv = conversationRepository.findById(targetConvId)
                    .orElseThrow(() -> new ApiException(ErrorCode.TARGET_CONVERSATION_NOT_FOUND));

            String fwdMsgId = "msg_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
            Message forwarded = Message.builder()
                    .id(fwdMsgId)
                    .conversation(targetConv)
                    .sender(sender)
                    .type(original.getType())
                    .content(original.getContent())
                    .metadata(original.getMetadata())
                    .forwardedFromMessageId(original.getId())
                    .build();
            messageRepository.save(forwarded);

            targetConv.setLastActivityAt(Instant.now());
            conversationRepository.save(targetConv);

            // Publish Kafka event
            chatEventPublisher.publishMessageForwarded(convId, messageId, targetConvId, fwdMsgId, userId);

            MessageResponse response = mapToMessageResponse(forwarded);

            // Broadcast to WebSocket subscribers
            messagingTemplate.convertAndSend("/topic/conversation." + targetConvId, (Object) Map.of(
                    "eventType", "MESSAGE_FORWARDED",
                    "conversationId", targetConvId,
                    "timestamp", Instant.now().toString(),
                    "payload", response
            ));

            return response;
        }).toList();
    }

    private void scheduleCassandraUpsert(Message message) {
        if (cassandraMessageRepository.isEmpty()) return;

        User sender = message.getSender();
        CassandraMessage row = CassandraMessage.builder()
                .conversationId(message.getConversation().getId())
                // Cassandra clustering key — must match the timestamp written on
                // first send so edits/deletes UPSERT the same row instead of
                // inserting a duplicate at a different clustering position.
                .createdAt(message.getCreatedAt())
                .messageId(message.getId())
                .senderId(sender.getId())
                .senderUsername(sender.getUsername())
                .senderDisplayName(sender.getDisplayName())
                .senderAvatarUrl(sender.getAvatarUrl())
                .type(message.getType().name())
                .content(message.getContent())
                .mentions(message.getMentions())
                .replyToMessageId(message.getReplyToMessageId())
                .forwardedFromMessageId(message.getForwardedFromMessageId())
                .viewOnce(message.isViewOnce())
                .maxViews(message.getMaxViews())
                .isPinned(message.isPinned())
                .status(message.getStatus().name())
                .disappearsAt(message.getDisappearsAt())
                .editedAt(message.getEditedAt())
                .deletedAt(message.getDeletedAt())
                .build();

        Runnable upsert = () -> {
            try {
                cassandraMessageRepository.get().save(row);
            } catch (Exception e) {
                log.error("Cassandra dual-write failed for msg {} (Postgres row remains source of truth)",
                        message.getId(), e);
            }
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { upsert.run(); }
            });
        } else {
            upsert.run();
        }
    }

    private MessageResponse mapToMessageResponse(Message message) {
        User sender = message.getSender();
        return MessageResponse.builder()
                .id(message.getId())
                .conversationId(message.getConversation().getId())
                .sender(MessageResponse.SenderInfo.builder()
                        .id(sender.getId())
                        .username(sender.getUsername())
                        .displayName(sender.getDisplayName())
                        .avatarUrl(sender.getAvatarUrl())
                        .build())
                .type(message.getType().name())
                .content(message.getContent())
                .mentions(message.getMentions() != null ? message.getMentions() : Collections.emptyList())
                .replyTo(message.getReplyToMessageId())
                .forwardedFrom(message.getForwardedFromMessageId())
                .viewOnce(message.isViewOnce())
                .maxViews(message.getMaxViews())
                .status(message.getStatus().name())
                .reactions(Collections.emptyMap())
                .isPinned(message.isPinned())
                .disappearsAt(message.getDisappearsAt())
                .editedAt(message.getEditedAt())
                .deletedAt(message.getDeletedAt())
                .createdAt(message.getCreatedAt())
                .metadata(message.getMetadata())
                .build();
    }
}
