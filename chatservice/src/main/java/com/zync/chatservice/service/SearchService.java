package com.zync.chatservice.service;

import com.zync.chatservice.dto.response.SearchConversationResult;
import com.zync.chatservice.dto.response.SearchMessageResult;
import com.zync.chatservice.dto.response.MessageResponse;
import com.zync.chatservice.model.entity.Conversation;
import com.zync.chatservice.model.entity.Message;
import com.zync.chatservice.repository.ConversationRepository;
import com.zync.chatservice.repository.MessageRepository;
import com.zync.common.tracing.Traced;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SearchService {

    private final MessageRepository messageRepository;
    private final ConversationRepository conversationRepository;

    /** Endpoint #32 — GET /search/messages */
    @Traced("searchMessages")
    public List<SearchMessageResult> searchMessages(String userId, String query, String convId, int limit) {
        List<Message> messages;
        if (convId != null && !convId.isBlank()) {
            messages = messageRepository.searchInConversation(convId, query, PageRequest.of(0, limit));
        } else {
            // Premium tier — global search across user's conversations
            messages = messageRepository.searchGlobal(userId, query, PageRequest.of(0, limit));
        }

        return messages.stream().map(m -> SearchMessageResult.builder()
                .id(m.getId())
                .conversationId(m.getConversation().getId())
                .conversationTitle(m.getConversation().getTitle())
                .sender(MessageResponse.SenderInfo.builder()
                        .id(m.getSender().getId())
                        .displayName(m.getSender().getDisplayName())
                        .build())
                .content(m.getContent())
                .highlight(null) // TODO: implement highlight extraction
                .createdAt(m.getCreatedAt())
                .build()).toList();
    }

    /** Endpoint #33 — GET /search/conversations */
    @Traced("searchConversations")
    public List<SearchConversationResult> searchConversations(String userId, String query, int limit) {
        List<Conversation> conversations = conversationRepository
                .searchUserConversations(userId, query, PageRequest.of(0, limit));

        return conversations.stream().map(c -> SearchConversationResult.builder()
                .id(c.getId())
                .type(c.getType().name())
                .title(c.getTitle())
                .avatarUrl(c.getAvatarUrl())
                .memberCount(c.getMemberCount())
                .lastActivityAt(c.getLastActivityAt())
                .build()).toList();
    }
}
