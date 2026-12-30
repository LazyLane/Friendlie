# Friendlie

Friendlie is a Minecraft Forge 1.12.2 client mod for friends, requests, party
management, and hosting a singleplayer world for a chosen group. The repository
also defines the backend/relay contract and includes an offline mock client for
trying the interface without a service.

## Project layout

- `src/main/java/com/friendlie/mod/client`: Forge GUI screens and client events.
- `src/main/java/com/friendlie/mod/network`: service API, mock, and unconfigured
  backend reference stub.
- `src/main/java/com/friendlie/mod/state`: client configuration and host state.
- `backend/README.md`: backend endpoints, security responsibilities, and relay
  contract.
- `src/main/resources/assets/friendlie/logo.svg`: blocky Friendlie lightning
  mark.

## Build and run

ForgeGradle 2.3 must run under **JDK 8** and Gradle 4.10.3. Its Java compiler can
be forked from **JDK 17** while targeting Java 8 bytecode; the included GitHub
Actions workflow builds this way. ForgeGradle 2.3 and Minecraft 1.12.2 are
legacy software and do not support running the Gradle process itself on Java 17.

```sh
gradle setupDecompWorkspace
gradle build
```

For an IDE development run, use the ForgeGradle `runClient` task after workspace
setup. The produced mod jar is in `build/libs/`. The Gradle build script pins
ForgeGradle `2.3.10`. ForgeGradle 2.3 requires a published `userdev.jar` to
compile; Forge did not publish that artifact for 1.12.2 builds `14.23.5.2848`
through `14.23.5.2860`. The project therefore compiles against `14.23.5.2847`,
whose API is compatible with newer 1.12.2 Forge releases (including `2855+`).
GitHub Actions publishes the jar as a workflow artifact. Its `build` task runs
Gradle with JDK 8 and forks `javac` from JDK 17 using JDK 8's bootstrap classes.

## Try the UI offline

The mock client is enabled by default. Launch the client and select **Friends**
from the main menu. Mock friends, an incoming friend request, and a party invite
are seeded for exercising the screens; party invites expire after 300 seconds.
The mock profile lookup still uses Mojang's public username profile endpoint.
Set `useMockBackend=false` in `config/friendlie.cfg` to select the reference
backend stub; its operations intentionally report that a backend is not
configured rather than pretending that remote requests succeeded.

## Networking and account notes

Forge's integrated server and the 1.12.2 LAN sharing feature do not provide
internet NAT traversal, access control for selected friends, or a relay. Direct
internet play generally requires a reachable forwarded port; players behind
restrictive NATs need a separately operated relay service. Friendlie's backend
contract describes authenticated friend/party operations and a relay handshake,
but this mod does not ship a production backend or relay. The local mock uses
synthetic relay targets and loopback warp events only.

Friendlie never handles Minecraft passwords or session tokens. Username lookup
uses Mojang's public profile API and does not authenticate the player. Actual
Minecraft connections remain subject to Mojang/Microsoft session authentication
and the normal server online-mode checks. A username lookup alone is not proof
of identity; the backend must bind accounts to authenticated Minecraft UUIDs.