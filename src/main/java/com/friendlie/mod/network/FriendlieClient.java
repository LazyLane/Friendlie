package com.friendlie.mod.network;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface FriendlieClient {
    List<Friend> getFriends();

    List<FriendRequest> getIncomingFriendRequests();

    List<FriendRequest> getOutgoingFriendRequests();

    List<PartyInvite> getIncomingPartyInvites();

    void sendFriendRequest(UUID playerId, String username);

    void respondFriendRequest(String requestId, boolean accept);

    void cancelFriendRequest(String requestId);

    void respondPartyInvite(String inviteId, boolean accept);

    Party getParty();

    void createParty();

    void inviteToParty(UUID playerId);

    void leaveParty();

    void kickPartyMember(UUID playerId);

    void promotePartyMember(UUID playerId);

    WarpTarget registerHostedSession(Set<UUID> allowedPlayers, String localEndpoint);

    WarpTarget createServerWarpTarget(String serverAddress);

    void broadcastWarp(WarpTarget target);

    WarpTarget pollWarp();

    final class Friend {
        public final UUID id;
        public final String username;
        public final String status;

        public Friend(UUID id, String username, String status) {
            this.id = id;
            this.username = username;
            this.status = status;
        }
    }

    final class FriendRequest {
        public final String id;
        public final UUID playerId;
        public final String username;

        public FriendRequest(String id, UUID playerId, String username) {
            this.id = id;
            this.playerId = playerId;
            this.username = username;
        }
    }

    final class PartyInvite {
        public final String id;
        public final UUID senderId;
        public final String sender;
        public final long expiresAt;

        public PartyInvite(String id, UUID senderId, String sender, long expiresAt) {
            this.id = id;
            this.senderId = senderId;
            this.sender = sender;
            this.expiresAt = expiresAt;
        }
    }

    final class Party {
        public final String leader;
        public final List<PartyMember> members;

        public Party(String leader, List<PartyMember> members) {
            this.leader = leader;
            this.members = members;
        }
    }

    final class PartyMember {
        public final UUID id;
        public final String username;
        public final String status;

        public PartyMember(UUID id, String username) {
            this(id, username, "Online");
        }

        public PartyMember(UUID id, String username, String status) {
            this.id = id;
            this.username = username;
            this.status = status;
        }
    }

    final class WarpTarget {
        public final String endpoint;
        public final String token;
        public final long createdAt;

        public WarpTarget(String endpoint, String token, long createdAt) {
            this.endpoint = endpoint;
            this.token = token;
            this.createdAt = createdAt;
        }
    }
}
