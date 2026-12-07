# MultiWaypoints+

Fabric client mod + Node.js WebSocket relay for sharing Minecraft markers.

## Target

- Minecraft 26.3
- Fabric Loader 0.19.5+
- Fabric API 0.161.0+26.3
- Java 25+

## Current implementation status

- The relay now has server-authoritative party creation, UUID-based membership, invites/accept/reject, kick, leadership transfer, leave, and disband operations.
- Party size is capped at 30 members.
- Party markers are retained by the relay while it is running, broadcast as updates, and sent as a snapshot when a player joins/reconnects or accepts an invite.
- Party markers are separated by the configured relay channel and Minecraft dimension; the client renderer already filters markers by dimension.
- Legacy all-channel transient pings remain supported.
- Relay input frames and outgoing socket buffers are bounded; party-control and marker events are rate-limited.

**Not yet complete:** the in-game party management screen/player browser and end-to-end two-client Minecraft test. The Java client has protocol methods and receives party-marker updates, but the existing radial ping wheel is not a finished party GUI. Do not treat this snapshot as a release-ready JAR.

## Relay

Requires Node.js 20+; no npm packages are required.

```sh
cd relay
node server.js
```

Environment variables:

- `PORT` (default `8080`)
- `RELAY_TOKEN` (optional shared relay access token)
- `TRUST_PROXY=1` only when running behind a trusted reverse proxy

Run the relay smoke test:

```sh
node relay/test/smoke.js
```

The relay keeps party state and shared markers in memory. Restarting the relay clears them. UUIDs are supplied by the client; this standalone relay does not cryptographically authenticate Minecraft accounts. Use it only on a trusted server/network unless an authenticated identity bridge is added.

## Client config

On first launch, the mod creates `config/multiwaypoints.json`. Set `relayUrl` to your relay address and make sure all players use the same `channel`. Leave `token` empty unless the relay operator configured `RELAY_TOKEN`.

## Build

The GitHub Actions workflow builds on Java 25 and Gradle 9.6.0. Push this project to a GitHub repository, then open **Actions → build**. The workflow runs the relay smoke test, builds the Fabric mod, and uploads the JARs as an artifact. The local environment used to prepare this archive has Java 21 and no installed Gradle, so a release JAR has not been built or verified here.

## Third-party notices

No source code or textures from the previously researched third-party mods were copied into this revision. Their repositories were used only as design references. This avoids importing code or art under licenses that would impose additional distribution obligations.
