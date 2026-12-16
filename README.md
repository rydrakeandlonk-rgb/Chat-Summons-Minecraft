# Spectrum Chat Summons — Minecraft

A client-side Fabric mod that turns Twitch Channel Point redemptions into approved Minecraft mob summons on a server where the connected player has permission to run commands.

**Target:** Minecraft Java 26.3 · Fabric · client-side only

## Current status

This repository is the game adapter. The Spectrum connection is intentionally not faked or replaced with a second Twitch integration: it will use the shared Spectrum Base Mod protocol once the Java transport and Cloudflare routing are ready.

The first milestone is a clean, reproducible Fabric client build. Live Twitch redemption delivery and in-game summoning are not implemented yet.

## Intended flow

1. A viewer redeems the configured Channel Point reward on a connected Spectrum Twitch channel.
2. Spectrum Event Hub routes the verified redemption to the matching Minecraft installation.
3. The client validates and deduplicates the instruction.
4. The mod selects an entity from its local allowlist and requests a summon through the player's permitted server command interface.
5. The server confirms the summon; the client announces the result in chat, for example: `ViewerName spawned a Creeper on RydrakeLive!`
6. The client acknowledges the instruction to Spectrum.

## Safety boundaries

- Client-side only; no mod installation is required on the Minecraft server or other players.
- No arbitrary command execution from Twitch payloads.
- Entity identifiers must be selected from a local allowlist.
- Announcements must only be sent after the summon has been accepted by the server.
- No new Twitch OAuth, EventSub receiver, Worker, or database is created for this mod.

## Build

Requires JDK 25 and Gradle 9.6.

```bash
gradle build
```

The distributable jar is written to `build/libs/`.

## Configuration (planned)

The initial config will cover the Spectrum installation connection, target streamer/channel label, reward mapping, enabled entity pool, spawn safety limits, and announcement formatting. Secrets must be stored locally and never committed.

## Development milestones

- [x] Repository foundation and CI build scaffold
- [ ] Shared Java Spectrum protocol client and authenticated connection
- [ ] Control Center installation registration and pairing
- [ ] Event Hub redemption routing and instruction acknowledgement
- [ ] Configurable, allowlisted mob selection
- [ ] Safe spawn request and server confirmation
- [ ] Chat announcement and end-to-end test on the live server

See [the project issues](https://github.com/rydrakeandlonk-rgb/Chat-Summons-Minecraft/issues) for implementation work.
