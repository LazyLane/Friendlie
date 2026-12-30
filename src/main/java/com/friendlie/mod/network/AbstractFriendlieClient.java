package com.friendlie.mod.network;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public abstract class AbstractFriendlieClient implements FriendlieClient {
    protected UnsupportedOperationException unavailable() {
        return new UnsupportedOperationException(
                "Friendlie backend is not configured. Enable useMockBackend or deploy a backend.");
    }

    @Override public List<Friend> getFriends() { throw unavailable(); }
    @Override public List<FriendRequest> getIncomingFriendRequests() { throw unavailable(); }
    @Override public List<FriendRequest> getOutgoingFriendRequests() { throw unavailable(); }
    @Override public List<PartyInvite> getIncomingPartyInvites() { throw unavailable(); }
    @Override public void sendFriendRequest(UUID id, String username) { throw unavailable(); }
    @Override public void respondFriendRequest(String id, boolean accept) { throw unavailable(); }
    @Override public void cancelFriendRequest(String id) { throw unavailable(); }
    @Override public void respondPartyInvite(String id, boolean accept) { throw unavailable(); }
    @Override public Party getParty() { throw unavailable(); }
    @Override public void createParty() { throw unavailable(); }
    @Override public void inviteToParty(UUID id) { throw unavailable(); }
    @Override public void leaveParty() { throw unavailable(); }
    @Override public void kickPartyMember(UUID id) { throw unavailable(); }
    @Override public void promotePartyMember(UUID id) { throw unavailable(); }
    @Override public WarpTarget registerHostedSession(Set<UUID> allowed, String endpoint) {
        throw unavailable();
    }
    @Override public WarpTarget createServerWarpTarget(String address) { throw unavailable(); }
    @Override public void broadcastWarp(WarpTarget target) { throw unavailable(); }
    @Override public WarpTarget pollWarp() { throw unavailable(); }
}
