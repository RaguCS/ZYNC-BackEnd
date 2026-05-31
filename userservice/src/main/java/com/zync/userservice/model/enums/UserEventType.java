package com.zync.userservice.model.enums;

/**
 * Event types published to the {@code user.events} Kafka topic.
 * Consumed by Notification Service, Chat Service (presence), and Analytics.
 */
public enum UserEventType {
    /** Auth Service created the user; User Service profile now exists. */
    USER_REGISTERED,
    /** User updated their display name, bio, or avatar. */
    PROFILE_UPDATED,
    /** A friend/contact request was sent. */
    FRIEND_REQUEST_SENT,
    /** A friend/contact request was accepted. */
    FRIEND_REQUEST_ACCEPTED,
    /** A friend/contact request was rejected. */
    FRIEND_REQUEST_REJECTED,
    /** A contact was removed. */
    CONTACT_REMOVED,
    /** A user blocked another user. */
    USER_BLOCKED,
    /** A user unblocked another user. */
    USER_UNBLOCKED,
    /** A subscription tier changed (FREE → PREMIUM, etc.). */
    SUBSCRIPTION_CHANGED
}

