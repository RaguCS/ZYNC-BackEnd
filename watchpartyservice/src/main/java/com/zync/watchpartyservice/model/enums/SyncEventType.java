package com.zync.watchpartyservice.model.enums;

public enum SyncEventType {
    PLAY,
    PAUSE,
    SEEK,
    COUNTDOWN,      // 3 / 2 / 1 before PLAY — extraData holds the count
    SYNC_STATE,     // sent to late-joining members with current position
    MEMBER_JOINED,
    MEMBER_LEFT,
    HOST_CHANGED,   // extraData = new host userId
    KICKED,         // per-user queue — recipient was removed by host
    PARTY_ENDED
}
