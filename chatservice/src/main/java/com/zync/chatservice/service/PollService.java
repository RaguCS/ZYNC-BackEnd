package com.zync.chatservice.service;

import com.zync.chatservice.dto.request.PollVoteRequest;
import com.zync.chatservice.dto.request.SendMessageRequest;
import com.zync.chatservice.dto.response.MessageResponse;
import com.zync.chatservice.dto.response.PollResultResponse;
import com.zync.chatservice.kafka.ChatEventPublisher;
import com.zync.common.exception.ApiException;
import com.zync.common.exception.ErrorCode;
import com.zync.chatservice.model.entity.*;
import com.zync.chatservice.model.enums.MessageType;
import com.zync.chatservice.repository.*;
import com.zync.common.tracing.Traced;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class PollService {

    private final PollRepository pollRepository;
    private final PollOptionRepository pollOptionRepository;
    private final PollVoteRepository pollVoteRepository;
    private final MessageRepository messageRepository;
    private final ConversationRepository conversationRepository;
    private final ConversationMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final UserResolver userResolver;
    private final ChatEventPublisher chatEventPublisher;
    private final SimpMessagingTemplate messagingTemplate;

    /** Endpoint #27 — POST /conversations/:convId/messages (type=POLL) — creates poll message */
    @Transactional
    @SuppressWarnings("unchecked")
    @Traced("createPollMessage")
    public PollResultResponse.PollMessageResponse createPollMessage(String userId, String convId,
                                                                      SendMessageRequest request) {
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
                .type(MessageType.POLL)
                .metadata(request.getMetadata())
                .build();
        messageRepository.save(message);

        Map<String, Object> meta = request.getMetadata();
        String pollId = "poll_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        Poll poll = Poll.builder()
                .id(pollId)
                .message(message)
                .question((String) meta.get("question"))
                .isMultiple(Boolean.TRUE.equals(meta.get("isMultiple")))
                .isAnonymous(Boolean.TRUE.equals(meta.get("isAnonymous")))
                .closesAt(meta.get("closesAt") != null ? Instant.parse((String) meta.get("closesAt")) : null)
                .build();
        pollRepository.save(poll);

        List<String> options = (List<String>) meta.get("options");
        List<PollResultResponse.PollOptionResult> optionResults = new ArrayList<>();
        for (int i = 0; i < options.size(); i++) {
            String optId = "opt_" + (i + 1);
            PollOption po = PollOption.builder()
                    .id(optId)
                    .poll(poll)
                    .text(options.get(i))
                    .position(i + 1)
                    .voteCount(0)
                    .build();
            pollOptionRepository.save(po);
            optionResults.add(PollResultResponse.PollOptionResult.builder()
                    .id(optId).text(options.get(i)).position(i + 1).voteCount(0).build());
        }

        conversation.setLastActivityAt(Instant.now());
        conversationRepository.save(conversation);

        // Publish Kafka event
        chatEventPublisher.publishPollCreated(convId, msgId, userId, pollId);

        // Broadcast to WebSocket subscribers
        PollResultResponse pollRes = PollResultResponse.builder()
                .id(pollId)
                .question(poll.getQuestion())
                .isMultiple(poll.isMultiple())
                .isAnonymous(poll.isAnonymous())
                .closesAt(poll.getClosesAt())
                .totalVotes(0)
                .options(optionResults)
                .createdAt(poll.getCreatedAt())
                .build();

        PollResultResponse.PollMessageResponse pollMsgResponse = PollResultResponse.PollMessageResponse.builder()
                .id(msgId)
                .type("POLL")
                .poll(pollRes)
                .createdAt(message.getCreatedAt())
                .build();

        messagingTemplate.convertAndSend("/topic/conversation." + convId, (Object) Map.of(
                "eventType", "POLL_CREATED",
                "conversationId", convId,
                "timestamp", Instant.now().toString(),
                "payload", pollMsgResponse
        ));

        return pollMsgResponse;
    }

    /** Endpoint #28 — POST /conversations/:convId/messages/:messageId/poll/vote */
    @Transactional
    @Traced("castVote")
    public PollResultResponse.PollVoteResponse castVote(String userId, String convId,
                                                         String messageId, PollVoteRequest request) {
        Poll poll = pollRepository.findByMessageId(messageId)
                .orElseThrow(() -> new ApiException(ErrorCode.POLL_NOT_FOUND));

        User user = userResolver.resolveUser(userId);

        // Remove existing votes if not multiple choice
        if (!poll.isMultiple()) {
            pollVoteRepository.deleteByPollIdAndUserId(poll.getId(), userId);
        }

        for (String optionId : request.getOptionIds()) {
            PollOption option = pollOptionRepository.findById(optionId)
                    .orElseThrow(() -> new ApiException(ErrorCode.OPTION_NOT_FOUND));
            PollVote vote = PollVote.builder()
                    .poll(poll)
                    .user(user)
                    .option(option)
                    .build();
            pollVoteRepository.save(vote);
            option.setVoteCount(option.getVoteCount() + 1);
            pollOptionRepository.save(option);
        }

        poll.setTotalVotes(poll.getTotalVotes() + request.getOptionIds().size());
        pollRepository.save(poll);

        List<PollOption> allOptions = pollOptionRepository.findByPollIdOrderByPositionAsc(poll.getId());
        List<PollVote> myVotes = pollVoteRepository.findByPollIdAndUserId(poll.getId(), userId);
        Set<String> myVotedOptions = new HashSet<>();
        myVotes.forEach(v -> myVotedOptions.add(v.getOption().getId()));

        List<PollResultResponse.PollOptionResult> optionResults = allOptions.stream()
                .map(opt -> PollResultResponse.PollOptionResult.builder()
                        .id(opt.getId())
                        .text(opt.getText())
                        .voteCount(opt.getVoteCount())
                        .percentage(poll.getTotalVotes() > 0
                                ? Math.round(opt.getVoteCount() * 1000.0 / poll.getTotalVotes()) / 10.0 : 0.0)
                        .votedByMe(myVotedOptions.contains(opt.getId()))
                        .build())
                .toList();

        PollResultResponse.PollVoteResponse voteResponse = PollResultResponse.PollVoteResponse.builder()
                .pollId(poll.getId())
                .totalVotes(poll.getTotalVotes())
                .options(optionResults)
                .build();

        // Publish Kafka event
        chatEventPublisher.publishPollVoted(convId, messageId, userId, poll.getId(), request.getOptionIds());

        // Broadcast to WebSocket subscribers
        messagingTemplate.convertAndSend("/topic/conversation." + convId, (Object) Map.of(
                "eventType", "POLL_VOTED",
                "conversationId", convId,
                "timestamp", Instant.now().toString(),
                "payload", voteResponse
        ));

        return voteResponse;
    }
}
