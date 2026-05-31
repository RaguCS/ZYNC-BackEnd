package com.zync.chatservice.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

import java.security.Principal;

/**
 * STOMP Channel Interceptor — extracts user identity from the WebSocket ticket.
 *
 * On CONNECT frames, reads the "ticket" STOMP header (or query param passed as header)
 * and sets the user principal so that @MessageMapping handlers and user-scoped
 * destinations (/user/queue/...) work correctly.
 *
 * Current implementation: stub that extracts userId from ticket format "wst_{userId}_{random}".
 * Phase 7 will add full Redis-backed ticket validation.
 */
@Component
public class WebSocketAuthInterceptor implements ChannelInterceptor {

    private static final Logger log = LoggerFactory.getLogger(WebSocketAuthInterceptor.class);

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() != StompCommand.CONNECT) {
            return message;
        }

        // Try to get ticket from STOMP native headers
        String ticket = accessor.getFirstNativeHeader("ticket");

        // Extract userId from ticket
        // Ticket format: wst_{userId}_{random} (e.g., wst_usr_abc123_x7k9m2)
        // Stub implementation — Phase 7 will validate against Redis
        String userId = extractUserIdFromTicket(ticket);

        if (userId != null) {
            accessor.setUser(new StompPrincipal(userId));
            log.debug("WebSocket CONNECT — userId: {} (ticket: {})", userId,
                    ticket != null ? ticket.substring(0, Math.min(ticket.length(), 20)) + "..." : "null");
        } else {
            // Allow anonymous connections for now — userId will be "usr_anonymous"
            accessor.setUser(new StompPrincipal("usr_anonymous"));
            log.warn("WebSocket CONNECT — no valid ticket, using anonymous principal");
        }

        return message;
    }

    private String extractUserIdFromTicket(String ticket) {
        if (ticket == null || ticket.isBlank()) return null;

        // Stub: ticket format "wst_{userId}_{random}"
        // e.g., "wst_usr_abc123_x7k9m2" → "usr_abc123"
        if (ticket.startsWith("wst_")) {
            String remainder = ticket.substring(4); // remove "wst_"
            // Find the userId part (format: usr_XXXX)
            if (remainder.startsWith("usr_")) {
                // Find the second underscore after "usr_" to split userId from random suffix
                int usrPrefixEnd = 4; // after "usr_"
                int nextUnderscore = remainder.indexOf('_', usrPrefixEnd);
                if (nextUnderscore > 0) {
                    return remainder.substring(0, nextUnderscore);
                }
                return remainder; // entire remainder is the userId
            }
        }

        // Fallback: treat entire ticket as userId (for testing)
        return ticket;
    }

    /**
     * Simple Principal implementation for STOMP sessions.
     */
    private record StompPrincipal(String name) implements Principal {
        @Override
        public String getName() {
            return name;
        }
    }
}

