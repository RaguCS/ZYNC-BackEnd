package com.zync.common.exception;

/**
 * Unified error codes for all ZYNC microservices.
 * Each code maps to an HTTP status and a default human-readable message.
 *
 * Services use the subset of codes relevant to them — unused codes are harmless.
 */
public enum ErrorCode {

    // ── Auth ──────────────────────────────────────────────
    USERNAME_TAKEN(409, "Username is already taken"),
    EMAIL_TAKEN(409, "Email is already registered"),
    INVALID_CREDENTIALS(401, "Invalid email or password"),
    ACCOUNT_SUSPENDED(403, "Account has been suspended"),
    ACCOUNT_DEACTIVATED(403, "Account has been deactivated"),
    INVALID_REFRESH_TOKEN(401, "Refresh token is invalid"),
    EXPIRED_REFRESH_TOKEN(401, "Refresh token has expired"),
    UNAUTHORIZED(401, "Authentication required"),

    // ── Users ─────────────────────────────────────────────
    USER_NOT_FOUND(404, "User not found"),

    // ── Contacts & Blocks ─────────────────────────────────
    CONTACT_ALREADY_EXISTS(409, "Contact request already exists"),
    CONTACT_REQUEST_NOT_FOUND(404, "Contact request not found"),
    CONTACT_USER_NOT_FOUND(404, "Contact user not found"),
    ALREADY_BLOCKED(409, "User is already blocked"),

    // ── Conversations ─────────────────────────────────────
    CONVERSATION_NOT_FOUND(404, "Conversation not found"),
    NOT_A_MEMBER(403, "You are not a member of this conversation"),
    MEMBER_NOT_FOUND(404, "Member not found"),

    // ── Messages ──────────────────────────────────────────
    MESSAGE_NOT_FOUND(404, "Message not found"),
    FORBIDDEN_EDIT(403, "Only the sender can edit this message"),
    FORBIDDEN_DELETE(403, "Requires sender or ADMIN role to delete for everyone"),
    TARGET_CONVERSATION_NOT_FOUND(404, "Target conversation not found"),

    // ── Reactions ─────────────────────────────────────────
    ALREADY_REACTED(409, "You have already reacted with this emoji"),

    // ── Polls ─────────────────────────────────────────────
    POLL_NOT_FOUND(404, "Poll not found"),
    OPTION_NOT_FOUND(404, "Poll option not found"),
    POLL_CLOSED(400, "Poll has been closed"),

    // ── Channels ──────────────────────────────────────────
    CHANNEL_NOT_FOUND(404, "Channel not found"),
    FORBIDDEN_ROLE(403, "Requires ADMIN, MODERATOR, or OWNER role"),

    // ── Notifications ─────────────────────────────────────
    PREFERENCES_NOT_FOUND(404, "Notification preferences not found"),

    // ── Media ─────────────────────────────────────────────
    MEDIA_NOT_FOUND(404, "Media not found"),
    FILE_TOO_LARGE(400, "File exceeds maximum size limit"),

    // ── Subscriptions ─────────────────────────────────────
    SUBSCRIPTION_NOT_FOUND(404, "Subscription not found"),

    // ── Movies / Streaming ────────────────────────────────
    MOVIE_NOT_FOUND(404, "Movie not found"),
    STREAM_TOKEN_INVALID(401, "Stream token is invalid or expired"),
    PREMIUM_REQUIRED(403, "Premium subscription required"),

    // ── Watch Party ───────────────────────────────────────
    PARTY_NOT_FOUND(404, "Watch party not found"),
    PARTY_FULL(400, "Watch party has reached maximum members"),
    PARTY_ENDED(400, "Watch party has ended"),
    PARTY_WRONG_PASSWORD(401, "Incorrect party password"),
    NOT_HOST(403, "Only the host can perform this action"),
    ALREADY_IN_PARTY(409, "You are already a member of this party"),

    // ── General ───────────────────────────────────────────
    VALIDATION_ERROR(400, "Validation failed"),
    RATE_LIMIT_EXCEEDED(429, "Too many requests. Slow down."),
    SERVICE_UNAVAILABLE(503, "Service temporarily unavailable"),
    INTERNAL_ERROR(500, "Internal server error");

    private final int httpStatus;
    private final String defaultMessage;

    ErrorCode(int httpStatus, String defaultMessage) {
        this.httpStatus = httpStatus;
        this.defaultMessage = defaultMessage;
    }

    public int getHttpStatus() { return httpStatus; }
    public String getDefaultMessage() { return defaultMessage; }
}

