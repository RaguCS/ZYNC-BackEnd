package com.zync.watchpartyservice.service;

final class PartyRedisKeys {

    private PartyRedisKeys() {}

    // Hash: status, movieId, hostUserId, positionSecs, serverTime
    static String state(String partyId)   { return "party:" + partyId + ":state"; }

    // Set: active member userIds
    static String members(String partyId) { return "party:" + partyId + ":members"; }

    // String (SETNX): distributed lock for synchronized host operations
    static String lock(String partyId)    { return "party:" + partyId + ":lock"; }

    // Hash field names
    static final String F_STATUS       = "status";
    static final String F_MOVIE_ID     = "movieId";
    static final String F_HOST         = "hostUserId";
    static final String F_POSITION     = "positionSecs";
    static final String F_SERVER_TIME  = "serverTime";
}
