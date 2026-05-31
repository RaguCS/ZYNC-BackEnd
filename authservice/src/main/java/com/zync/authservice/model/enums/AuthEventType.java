package com.zync.authservice.model.enums;

/**
 * Event types published to the {@code auth.events} Kafka topic.
 * Consumed by Notification Service, Analytics, and audit systems.
 */
public enum AuthEventType {
    /** A new user account was created. */
    USER_REGISTERED,
    /** A user logged in from a device not seen before. */
    NEW_DEVICE_LOGIN,
    /** A user logged out (token revoked). */
    LOGOUT,
    /** Access token was refreshed. */
    TOKEN_REFRESHED
}

