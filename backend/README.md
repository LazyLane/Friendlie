# Friendlie backend and relay contract (reference stub)

The in-game `FriendlieClient` is the transport boundary. `BackendClientStub`
deliberately fails explicitly until a service implementation is configured.
The default `MockClient` is local-only and is not a backend or security
mechanism.

## Suggested protocol

All endpoints require TLS. Bind the authenticated Minecraft Java profile UUID
to the service account using a server-verified login flow; never trust a UUID or
username supplied by an unauthenticated client. Use short-lived access tokens,
rate limits, request idempotency keys, and server-side authorization checks.

- `POST /v1/auth/minecraft` — exchange a server-verified game identity for a
  Friendlie access token.
- `GET /v1/friends` — friend graph and presence.
- `POST /v1/friend-requests` — request a UUID; `GET` lists incoming/outgoing;
  `DELETE /v1/friend-requests/{id}` cancels; `POST .../{id}/accept` or
  `.../{id}/decline` answers an incoming request.
- `GET /v1/party` — party, leader, members, and status; `POST /v1/party`
  creates; `POST /v1/party/invites` invites; `POST /v1/party/invites/{id}`
  accepts/declines; `DELETE /v1/party/members/{uuid}` kicks; `POST
  /v1/party/leader` promotes; `DELETE /v1/party/members/me` leaves.
- `POST /v1/hosted-sessions` — register a local host, selected UUID allowlist,
  and relay allocation request; responds with an expiring opaque session ID,
  relay endpoint, and one-time join credentials.
- `POST /v1/party/warp` — leader-only, sends an authorized destination payload
  to current party members. Deliver over authenticated WebSocket events or
  equivalent push transport.
- Multiplayer server destinations use the same leader-authorized warp operation
  with a server address (or relay allocation); do not treat a public server as
  a hosted session owned by the player.

Party invite records expire server-side after 300 seconds. Clients display a
countdown but the backend is authoritative. Relay join tokens must be
recipient-scoped, short-lived, single-use, and must not expose the host's
Minecraft session credentials. Do not send a raw local address to recipients
unless the host explicitly selects direct-connect mode and the address is
reachable.

## Relay lifecycle

The service allocates a relay route, returns per-recipient credentials, proxies
Minecraft TCP traffic between the host and authorized guests, and tears down
the route on disconnect, expiry, or host loss. The host integration must bridge
the integrated server's TCP listener into this route. Stock Forge 1.12.2 LAN
sharing does not implement that bridge, firewall traversal, or an internet
relay; the shipped mod therefore exposes this as a contract and reference
binding point only.
