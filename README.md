# Friendlie

Friendlie is a Minecraft Forge 1.12.2 client mod for friends, requests, party
management, and hosting a singleplayer world for selected friends. It includes
a real, self-hostable Go backend; mock mode is optional and has no seeded users.

## Project layout

- `src/main/java/com/friendlie/mod/client`: Forge GUI screens and client events.
- `src/main/java/com/friendlie/mod/network`: service API, HTTP client, and empty
  mock for UI testing.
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
ForgeGradle 2.3. ForgeGradle 2.3 requires a published `userdev.jar` to compile;
Forge did not publish that artifact for 1.12.2 builds `14.23.5.2848`
through `14.23.5.2860`. The project therefore compiles against `14.23.5.2847`,
whose API is compatible with newer 1.12.2 Forge releases (including `2855+`).
GitHub Actions publishes the jar as a workflow artifact. Its `build` task runs
Gradle with JDK 8 and forks `javac` from JDK 17 using JDK 8's bootstrap classes.

## Real friends and backend setup

The client defaults to `http://localhost:8080` and real backend mode; it will not
show invented players. Run the self-hosted service by following
[`backend/README.md`](backend/README.md), then set `backendUrl` under
`[backend]` in `.minecraft/config/friendlie.cfg` on every player's client to the
same HTTPS service. Mojang session verification registers each actual account.
For UI-only testing, set `useMockBackend=true`; mock mode starts with empty
friends and requests.

## Networking and account notes

Forge's integrated server and 1.12.2 LAN sharing feature do not provide internet
NAT traversal or a relay. Configure `hosting.publicHost`, forward the LAN port
to the host, and allow the port through the firewall. Friendlie sends that
reachable endpoint only to selected friends. Players behind restrictive NATs
need a separately operated relay tunnel; the included backend does not provide
NAT traversal.

Friendlie never handles Minecraft passwords or receives session tokens.
Username lookup is checked against Mojang's profile API, while account ownership
is verified using Mojang's session service. Actual Minecraft connections still
require normal server online-mode authentication.