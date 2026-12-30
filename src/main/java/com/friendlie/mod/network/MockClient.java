package com.friendlie.mod.network;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

public final class MockClient implements FriendlieClient {
    private static final UUID ALEX_ID = UUID.fromString("c06f8906-4c8a-4911-9c29-ea1dbd1aab82");
    private static final UUID STEVE_ID = UUID.fromString("8667ba71-b85a-4004-af54-457a9734eed7");

    private final List<Friend> friends = new ArrayList<Friend>();
    private final List<FriendRequest> incoming = new ArrayList<FriendRequest>();
    private final List<FriendRequest> outgoing = new ArrayList<FriendRequest>();
    private final List<PartyInvite> invites = new ArrayList<PartyInvite>();
    private final List<PartyInvite> sentInvites = new ArrayList<PartyInvite>();
    private final List<PartyMember> members = new ArrayList<PartyMember>();
    private final ConcurrentLinkedQueue<WarpTarget> warps = new ConcurrentLinkedQueue<WarpTarget>();
    private final String localPlayerName;
    private String leader;
    private int nextId = 1;

    public MockClient(String localPlayerName) {
        this.localPlayerName = localPlayerName;
        friends.add(new Friend(ALEX_ID, "Alex", "Online"));
        friends.add(new Friend(STEVE_ID, "Steve", "Offline"));
        incoming.add(new FriendRequest("request-" + nextId++, UUID.randomUUID(), "Builder"));
        outgoing.add(new FriendRequest("request-" + nextId++, UUID.randomUUID(), "RedstoneFan"));
        invites.add(new PartyInvite("invite-" + nextId++, ALEX_ID, "Alex",
                System.currentTimeMillis() + 300000L));
    }

    @Override public List<Friend> getFriends() { return new ArrayList<Friend>(friends); }
    @Override public List<FriendRequest> getIncomingFriendRequests() {
        return new ArrayList<FriendRequest>(incoming);
    }
    @Override public List<FriendRequest> getOutgoingFriendRequests() {
        return new ArrayList<FriendRequest>(outgoing);
    }

    @Override
    public List<PartyInvite> getIncomingPartyInvites() {
        long now = System.currentTimeMillis();
        for (Iterator<PartyInvite> it = invites.iterator(); it.hasNext();) {
            if (it.next().expiresAt <= now) {
                it.remove();
            }
        }
        return new ArrayList<PartyInvite>(invites);
    }

    @Override
    public void sendFriendRequest(UUID playerId, String username) {
        outgoing.add(new FriendRequest("request-" + nextId++, playerId, username));
    }

    @Override
    public void respondFriendRequest(String requestId, boolean accept) {
        FriendRequest request = findRequest(incoming, requestId);
        incoming.remove(request);
        if (accept) {
            friends.add(new Friend(request.playerId, request.username, "Offline"));
        }
    }

    @Override public void cancelFriendRequest(String requestId) {
        outgoing.remove(findRequest(outgoing, requestId));
    }

    @Override
    public void respondPartyInvite(String inviteId, boolean accept) {
        PartyInvite found = null;
        for (PartyInvite invite : invites) {
            if (invite.id.equals(inviteId)) {
                found = invite;
                break;
            }
        }
        if (found == null) {
            throw new IllegalArgumentException("Party invite has expired or does not exist.");
        }
        invites.remove(found);
        if (accept) {
            if (leader == null) {
                leader = found.sender;
                members.add(new PartyMember(found.senderId, found.sender));
            }
            addLocalPlayer();
        }
    }

    @Override
    public Party getParty() {
        return leader == null ? null : new Party(leader, new ArrayList<PartyMember>(members));
    }

    @Override
    public void createParty() {
        if (leader != null) {
            throw new IllegalStateException("You are already in a party.");
        }
        leader = localPlayerName;
        members.clear();
        addLocalPlayer();
    }

    @Override
    public void inviteToParty(UUID playerId) {
        requireParty();
        Friend friend = friend(playerId);
        if (friend == null) {
            throw new IllegalArgumentException("That player is not on your friends list.");
        }
        sentInvites.add(new PartyInvite("invite-" + nextId++, playerId, friend.username,
                System.currentTimeMillis() + 300000L));
    }

    @Override public void leaveParty() {
        members.remove(member(localId()));
        if (localPlayerName.equals(leader) || members.isEmpty()) {
            leader = null;
            members.clear();
        }
    }

    @Override
    public void kickPartyMember(UUID playerId) {
        requireLeader();
        members.remove(member(playerId));
        if (members.isEmpty()) {
            leader = null;
        }
    }

    @Override
    public void promotePartyMember(UUID playerId) {
        requireLeader();
        PartyMember selected = member(playerId);
        if (selected == null) {
            throw new IllegalArgumentException("Party member was not found.");
        }
        leader = selected.username;
    }

    @Override
    public WarpTarget registerHostedSession(Set<UUID> allowedPlayers, String localEndpoint) {
        return new WarpTarget(localEndpoint, "mock-relay-token", System.currentTimeMillis());
    }

    @Override
    public WarpTarget createServerWarpTarget(String serverAddress) {
        return new WarpTarget(serverAddress, "", System.currentTimeMillis());
    }

    @Override public void broadcastWarp(WarpTarget target) { warps.offer(target); }
    @Override public WarpTarget pollWarp() { return warps.poll(); }

    private FriendRequest findRequest(List<FriendRequest> requests, String id) {
        for (FriendRequest request : requests) {
            if (request.id.equals(id)) {
                return request;
            }
        }
        throw new IllegalArgumentException("Friend request was not found.");
    }

    private void addLocalPlayer() {
        if (member(localId()) == null) {
            members.add(new PartyMember(localId(), localPlayerName));
        }
    }

    private UUID localId() {
        return UUID.nameUUIDFromBytes("friendlie-mock-player".getBytes());
    }

    private Friend friend(UUID id) {
        for (Friend friend : friends) {
            if (friend.id.equals(id)) {
                return friend;
            }
        }
        return null;
    }

    private PartyMember member(UUID id) {
        for (PartyMember member : members) {
            if (member.id.equals(id)) {
                return member;
            }
        }
        return null;
    }

    private void requireParty() {
        if (leader == null) {
            throw new IllegalStateException("You are not in a party.");
        }
    }

    private void requireLeader() {
        requireParty();
        if (!localPlayerName.equals(leader)) {
            throw new IllegalStateException("Only the party leader can do that.");
        }
    }
}
