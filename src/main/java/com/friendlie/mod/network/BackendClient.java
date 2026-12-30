package com.friendlie.mod.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.friendlie.mod.FriendlieMod;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.exceptions.AuthenticationException;
import com.mojang.authlib.minecraft.MinecraftSessionService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class BackendClient extends AbstractFriendlieClient {
    private static final Logger LOGGER = LogManager.getLogger(FriendlieMod.MOD_ID);
    private final String baseUrl;
    private final GameProfile profile;
    private final String sessionToken;
    private final MinecraftSessionService sessionService;
    private final ConcurrentLinkedQueue<WarpTarget> warps = new ConcurrentLinkedQueue<WarpTarget>();
    private final ConcurrentHashMap<String, CachedResponse> cache = new ConcurrentHashMap<String, CachedResponse>();
    private final ScheduledExecutorService poller = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "Friendlie-Backend-Poll");
        thread.setDaemon(true);
        return thread;
    });
    private volatile String accessToken;
    private volatile long retryPollAt;

    public BackendClient(String baseUrl, GameProfile profile, String sessionToken,
                         MinecraftSessionService sessionService) {
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.profile = profile;
        this.sessionToken = sessionToken;
        this.sessionService = sessionService;
        poller.scheduleWithFixedDelay(new Runnable() {
            @Override
            public void run() {
                try {
                    if (System.currentTimeMillis() < retryPollAt) return;
                    JsonObject response = request("GET", "/v1/events", null);
                    JsonArray events = response.getAsJsonArray("warps");
                    if (events != null) {
                        for (JsonElement event : events) {
                            JsonObject warp = event.getAsJsonObject();
                            warps.offer(new WarpTarget(warp.get("endpoint").getAsString(),
                                    warp.has("token") ? warp.get("token").getAsString() : "",
                                    warp.get("createdAt").getAsLong()));
                        }
                    }
                    retryPollAt = 0L;
                } catch (RuntimeException ex) {
                    retryPollAt = System.currentTimeMillis() + 15000L;
                    LOGGER.error("Friendlie could not check for friend or party warp events.", ex);
                }
            }
        }, 5L, 2L, TimeUnit.SECONDS);
    }

    @Override
    public List<Friend> getFriends() {
        JsonArray array = request("GET", "/v1/friends", null).getAsJsonArray("friends");
        List<Friend> result = new ArrayList<Friend>();
        for (JsonElement element : array) {
            JsonObject item = element.getAsJsonObject();
            result.add(new Friend(UUID.fromString(item.get("id").getAsString()),
                    item.get("username").getAsString(), item.get("status").getAsString()));
        }
        return result;
    }

    @Override
    public List<FriendRequest> getIncomingFriendRequests() {
        return requests("/v1/friend-requests/incoming");
    }

    @Override
    public List<FriendRequest> getOutgoingFriendRequests() {
        return requests("/v1/friend-requests/outgoing");
    }

    private List<FriendRequest> requests(String path) {
        JsonArray array = request("GET", path, null).getAsJsonArray("requests");
        List<FriendRequest> result = new ArrayList<FriendRequest>();
        for (JsonElement element : array) {
            JsonObject item = element.getAsJsonObject();
            result.add(new FriendRequest(item.get("id").getAsString(),
                    UUID.fromString(item.get("playerId").getAsString()),
                    item.get("username").getAsString()));
        }
        return result;
    }

    @Override
    public List<PartyInvite> getIncomingPartyInvites() {
        JsonArray array = request("GET", "/v1/party/invites", null).getAsJsonArray("invites");
        List<PartyInvite> result = new ArrayList<PartyInvite>();
        for (JsonElement element : array) {
            JsonObject item = element.getAsJsonObject();
            result.add(new PartyInvite(item.get("id").getAsString(),
                    UUID.fromString(item.get("senderId").getAsString()),
                    item.get("sender").getAsString(), item.get("expiresAt").getAsLong()));
        }
        return result;
    }

    @Override
    public void sendFriendRequest(UUID playerId, String username) {
        JsonObject body = new JsonObject();
        body.addProperty("targetId", playerId.toString());
        body.addProperty("username", username);
        request("POST", "/v1/friend-requests", body);
    }

    @Override
    public void respondFriendRequest(String requestId, boolean accept) {
        JsonObject body = new JsonObject();
        body.addProperty("accept", accept);
        request("POST", "/v1/friend-requests/" + path(requestId) + "/respond", body);
    }

    @Override
    public void cancelFriendRequest(String requestId) {
        request("DELETE", "/v1/friend-requests/" + path(requestId), null);
    }

    @Override
    public void respondPartyInvite(String inviteId, boolean accept) {
        JsonObject body = new JsonObject();
        body.addProperty("accept", accept);
        request("POST", "/v1/party/invites/" + path(inviteId) + "/respond", body);
    }

    @Override
    public Party getParty() {
        JsonObject response = request("GET", "/v1/party", null);
        if (response.get("party").isJsonNull()) return null;
        JsonObject item = response.getAsJsonObject("party");
        JsonArray memberArray = item.getAsJsonArray("members");
        List<PartyMember> members = new ArrayList<PartyMember>();
        for (JsonElement element : memberArray) {
            JsonObject member = element.getAsJsonObject();
            members.add(new PartyMember(UUID.fromString(member.get("id").getAsString()),
                    member.get("username").getAsString(), member.get("status").getAsString()));
        }
        return new Party(item.get("leader").getAsString(), members);
    }

    @Override public void createParty() { request("POST", "/v1/party", new JsonObject()); }

    @Override
    public void inviteToParty(UUID playerId) {
        JsonObject body = new JsonObject();
        body.addProperty("targetId", playerId.toString());
        request("POST", "/v1/party/invites", body);
    }

    @Override public void leaveParty() { request("DELETE", "/v1/party/members/me", null); }

    @Override
    public void kickPartyMember(UUID playerId) {
        request("DELETE", "/v1/party/members/" + playerId, null);
    }

    @Override
    public void promotePartyMember(UUID playerId) {
        JsonObject body = new JsonObject();
        body.addProperty("targetId", playerId.toString());
        request("POST", "/v1/party/leader", body);
    }

    @Override
    public WarpTarget registerHostedSession(Set<UUID> allowedPlayers, String localEndpoint) {
        JsonObject body = new JsonObject();
        body.addProperty("endpoint", localEndpoint);
        JsonArray allowed = new JsonArray();
        for (UUID id : allowedPlayers) allowed.add(id.toString());
        body.add("allowedPlayers", allowed);
        JsonObject response = request("POST", "/v1/hosted-sessions", body);
        JsonObject target = response.getAsJsonObject("target");
        return new WarpTarget(target.get("endpoint").getAsString(),
                target.get("token").getAsString(), target.get("createdAt").getAsLong());
    }

    @Override
    public WarpTarget createServerWarpTarget(String serverAddress) {
        return new WarpTarget(serverAddress, "", System.currentTimeMillis());
    }

    @Override
    public void broadcastWarp(WarpTarget target) {
        JsonObject body = new JsonObject();
        body.addProperty("endpoint", target.endpoint);
        body.addProperty("token", target.token);
        request("POST", "/v1/party/warp", body);
    }

    @Override public WarpTarget pollWarp() { return warps.poll(); }

    private JsonObject request(String method, String route, JsonObject body) {
        return request(method, route, body, true);
    }

    private JsonObject request(String method, String route, JsonObject body, boolean retryUnauthorized) {
        try {
            if ("GET".equals(method)) {
                CachedResponse cached = cache.get(route);
                if (cached != null && System.currentTimeMillis() - cached.createdAt < 1000L) {
                    return cached.value;
                }
            }
            ensureAuthenticated();
            HttpURLConnection connection = openConnection(route);
            try {
                connection.setRequestMethod(method);
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(5000);
                connection.setRequestProperty("Accept", "application/json");
                connection.setRequestProperty("Authorization", "Bearer " + accessToken);
                if (body != null) {
                    connection.setDoOutput(true);
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    OutputStream output = connection.getOutputStream();
                    try {
                        output.write(body.toString().getBytes(StandardCharsets.UTF_8));
                    } finally {
                        output.close();
                    }
                }
                int status = connection.getResponseCode();
                InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
                JsonObject response = stream == null ? new JsonObject() : parse(stream);
                if (status == 401 && retryUnauthorized) {
                    accessToken = null;
                    cache.clear();
                    return request(method, route, body, false);
                }
                if (status < 200 || status >= 300) {
                    String error = response.has("error") ? response.get("error").getAsString()
                            : "HTTP " + status;
                    throw new IllegalStateException(error);
                }
                if ("GET".equals(method)) {
                    cache.put(route, new CachedResponse(response, System.currentTimeMillis()));
                } else {
                    cache.clear();
                }
                return response;
            } finally {
                connection.disconnect();
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot reach Friendlie backend at " + baseUrl + ": "
                    + ex.getMessage(), ex);
        }
    }

    private synchronized void ensureAuthenticated() {
        if (accessToken != null) return;
        try {
            JsonObject challengeRequest = new JsonObject();
            challengeRequest.addProperty("id", profile.getId().toString());
            challengeRequest.addProperty("username", profile.getName());
            JsonObject challenge = rawRequest("POST", "/v1/auth/challenge", challengeRequest, null);
            String serverId = challenge.get("serverId").getAsString();
            sessionService.joinServer(profile, sessionToken, serverId);

            JsonObject proof = new JsonObject();
            proof.addProperty("id", profile.getId().toString());
            proof.addProperty("username", profile.getName());
            proof.addProperty("serverId", serverId);
            for (int attempt = 0; attempt < 10; attempt++) {
                try {
                    JsonObject response = rawRequest("POST", "/v1/auth/verify", proof, null);
                    accessToken = response.get("token").getAsString();
                    return;
                } catch (IllegalStateException ex) {
                    if (attempt == 9) throw ex;
                    Thread.sleep(500L);
                }
            }
        } catch (AuthenticationException ex) {
            throw new IllegalStateException("Minecraft session verification failed: " + ex.getMessage(), ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while verifying the Minecraft account.", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot authenticate with Friendlie backend at " + baseUrl
                    + ": " + ex.getMessage(), ex);
        }
    }

    private JsonObject rawRequest(String method, String route, JsonObject body, String token)
            throws IOException {
        HttpURLConnection connection = openConnection(route);
        try {
            connection.setRequestMethod(method);
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            connection.setRequestProperty("Accept", "application/json");
            if (token != null) connection.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                OutputStream output = connection.getOutputStream();
                try {
                    output.write(body.toString().getBytes(StandardCharsets.UTF_8));
                } finally {
                    output.close();
                }
            }
            int status = connection.getResponseCode();
            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            JsonObject response = stream == null ? new JsonObject() : parse(stream);
            if (status < 200 || status >= 300) {
                String error = response.has("error") ? response.get("error").getAsString()
                        : "HTTP " + status;
                throw new IllegalStateException(error);
            }
            return response;
        } finally {
            connection.disconnect();
        }
    }

    private JsonObject parse(InputStream input) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
        try {
            return new JsonParser().parse(reader).getAsJsonObject();
        } finally {
            reader.close();
        }
    }

    private HttpURLConnection openConnection(String route) throws IOException {
        URL url = new URL(baseUrl + route);
        String host = url.getHost().toLowerCase(Locale.ROOT);
        boolean loopback = "localhost".equals(host) || "127.0.0.1".equals(host)
                || "[::1]".equals(host) || "::1".equals(host);
        if (!"https".equalsIgnoreCase(url.getProtocol()) && !loopback) {
            throw new IllegalStateException("Use HTTPS for a Friendlie backend outside this computer.");
        }
        return (HttpURLConnection) url.openConnection();
    }

    private String path(String value) {
        return value.replaceAll("[^A-Za-z0-9_-]", "");
    }

    private static final class CachedResponse {
        private final JsonObject value;
        private final long createdAt;

        private CachedResponse(JsonObject value, long createdAt) {
            this.value = value;
            this.createdAt = createdAt;
        }
    }
}
