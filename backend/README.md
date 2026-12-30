# Self-hosted Friendlie backend

This is a real, self-hosted friend/request/party service. It uses only the Go
standard library, has no vendor account or paid API dependency, and imposes no
application-level friend-count cap. Your host's available CPU, memory, storage,
network, and Mojang's own service limits still apply. Data is stored in a JSON
file; keep backups.

## Run it

Install Go 1.21 or newer, then from this directory:

```sh
go test ./...
go run ./server
```

By default it listens only on `127.0.0.1:8080` and stores state in
`backend/data/friendlie.json`. Configure with `FRIENDLIE_LISTEN` and
`FRIENDLIE_DATA`. For a public service, terminate HTTPS with a reverse proxy
(such as Caddy) and proxy to this loopback listener. Never expose the plain HTTP
listener to the internet: bearer credentials are sent after login. Alternatively
set both `FRIENDLIE_TLS_CERT` and `FRIENDLIE_TLS_KEY` to serve HTTPS directly.

On each Minecraft client, set `backendUrl` under `[backend]` in
`.minecraft/config/friendlie.cfg` to the HTTPS URL of your service. The client
authenticates by asking Mojang's official session service to verify a
short-lived challenge. The Minecraft session token is sent only to Mojang by
the existing game session service; it is never sent to Friendlie. Both players
must use the same service URL.

## What works

- Minecraft-session-verified account registration and online presence.
- UUID-verified Java profile friend requests, accept/decline/cancel, and mutual
  friend lists.
- Persistent parties, friend-only invites that expire after 300 seconds,
  leader promotion, kick/leave, and live member status.
- Party server-destination notifications and friend-scoped world join
  notifications.

## Hosting singleplayer worlds

Minecraft 1.12.2 LAN sharing is not an internet relay. For internet guests,
configure `hosting.publicHost` to a DNS name or public IP, enable port forwarding
from that host to the computer running Minecraft, and allow the LAN port shown
by Minecraft through the firewall. The mod sends `publicHost:LAN-port` only to
selected friends. A guest's normal Minecraft online-mode authentication is still
required. The included service does not provide NAT traversal or a TCP relay;
players who cannot port-forward need a separately operated relay tunnel.

Do not use `localhost` as `publicHost` for friends on other computers. For IPv6,
enter the unbracketed address; the client adds brackets when constructing the
destination.

## API contract

- `POST /v1/auth/challenge`, `POST /v1/auth/verify`: one-time Mojang session
  proof and bearer token.
- `/v1/friends`, `/v1/friend-requests`: authenticated friend graph and request
  lifecycle.
- `/v1/party`, `/v1/party/invites`, `/v1/party/members`, `/v1/party/leader`:
  authenticated party management.
- `POST /v1/hosted-sessions`, `POST /v1/party/warp`, `GET /v1/events`: selected
  friend and party destination notifications.

The service verifies requested usernames against Mojang's public profile API
and verifies account ownership through Mojang's `hasJoined` session endpoint.
It does not store Minecraft passwords or session tokens.
