package com.zync.chatservice.model.enums;

/**
 * Event types published to Kafka topics by Chat Service.
 *
 * chat.messages  → MESSAGE_CREATED, MESSAGE_EDITED, MESSAGE_DELETED, MESSAGE_FORWARDED
 * chat.mentions  → USER_MENTIONED
 * chat.typing    → TYPING_STARTED, TYPING_STOPPED (ephemeral, 1min retention)
 */
public enum ChatEventType {

    // ── Messages ──
    MESSAGE_CREATED,
    MESSAGE_EDITED,
    MESSAGE_DELETED,
    MESSAGE_FORWARDED,

    // ── Reactions ──
    REACTION_ADDED,
    REACTION_REMOVED,

    // ── Read Receipts ──
    READ_RECEIPT,

    // ── Polls ──
    POLL_CREATED,
    POLL_VOTED,

    // ── Mentions ──
    USER_MENTIONED,

    // ── Typing ──
    TYPING_STARTED,
    TYPING_STOPPED
}

