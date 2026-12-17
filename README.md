# Spectrum Chat Summons — Minecraft

A client-side Fabric mod for Spectrum stream interactions on Minecraft Java 26.3.

## Current test build

**Important:** This is not a Twitch-connected release.

The first playable test build compiles successfully in GitHub Actions. It currently provides a local keybind test only; Spectrum/Twitch redemption delivery is not connected yet.

### Test the local summon

1. Install Fabric Loader and Fabric API for Minecraft Java 26.3 in the client profile.
2. Put the `spectrum-chat-summons` JAR from the GitHub Actions artifact into that profile's `mods` folder.
3. Join a server using an account with permission to run `/summon` (the streamers' OP access is suitable).
4. Press **K** in-game. The mod picks a random entity from its built-in allowlist and sends a summon request one block above the player.
5. Check whether the mob appears and whether the server accepts the command.

The key can be rebound in Minecraft's Controls menu. The mod currently prints a local “test summon requested” message; that message is not proof the server accepted the command.

### Download the test build

Open [GitHub Actions](https://github.com/rydrakeandlonk-rgb/Chat-Summons-Minecraft/actions), select the successful **Use Loom no-remap plugin configurations for Minecraft 26.3** run, and download the `spectrum-chat-summons` artifact.

## Architecture and intended integration

This repository is the Minecraft game adapter. It will use the shared Spectrum Base Mod protocol and existing Cloudflare/Event Hub infrastructure rather than creating a second Twitch integration.

Intended flow:

1. A viewer redeems the configured Channel Point reward on a connected Spectrum Twitch channel.
2. Spectrum Event Hub routes the verified redemption to the matching Minecraft installation.
3. The client validates and deduplicates the instruction.
4. The mod selects an entity from its local allowlist and requests a summon through the player's permitted server command interface.
5. The server confirms the summon; only then does the client announce the result.
6. The client acknowledges the instruction to Spectrum.

## Safety boundaries

- Client-side only; no mod installation is required on the Minecraft server or other players.
- No arbitrary command execution from Twitch payloads.
- Entity identifiers must be selected from a local allowlist.
- Announcements must only be sent after the summon has been accepted by the server.
- No new Twitch OAuth, EventSub receiver, Worker, or database is created for this mod.

## Build

Requires JDK 25. GitHub Actions currently builds with Gradle 9.9.4.

```bash
gradle build
```

The distributable JAR is written to `build/libs/`.

## Planned milestones

- [x] Repository foundation and CI build
- [x] Local keybind summon test
- [ ] Server-confirmed summon result and announcement
- [ ] Shared Java Spectrum protocol client and authenticated connection
- [ ] Control Center installation registration and pairing
- [ ] Event Hub redemption routing and instruction acknowledgement
- [ ] Configurable reward mapping, mob pool, and spawn safety limits
- [ ] End-to-end test with a real Twitch redemption

See [the project issues](https://github.com/rydrakeandlonk-rgb/Chat-Summons-Minecraft/issues) for implementation work.
