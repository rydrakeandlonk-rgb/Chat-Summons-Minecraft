# Spectrum Chat Summons — Minecraft

A client-side Fabric mod for Spectrum stream interactions on Minecraft Java 26.3.

## Current test build

Version `0.1.0-alpha.6` adds live runtime version reporting to the Control Center while retaining centrally selected shared mob summons while retaining the Minecraft-native Control Center pairing screen and shared Spectrum Base Mod connection. The mod uses the existing Control Center Twitch authorisation flow; it does not contain a separate Twitch OAuth client or application secret.

The current branch build can pair a Minecraft client, maintain its authenticated Base Mod WebSocket connection, and process typed mob-spawn instructions. Full live redemption testing also requires the matching `spectrum-cloudflare` backend changes to be merged and deployed, the Minecraft EventSub readiness flag to be enabled, and the Channel Points reward to be created through Control Center.

### Shared mob pool

Live Channel Point redemptions use the authoritative shared pool in:

[ spectrum-cloudflare / workers/spectrum-game-mods/src/minecraft-mob-pool.json ](https://github.com/rydrakeandlonk-rgb/spectrum-cloudflare/blob/main/workers/spectrum-game-mods/src/minecraft-mob-pool.json)

- Set `"enabled": false` to remove an entry from the pool for every connected channel.
- Each entry has an entity identifier and display name.
- Optional `"nbt"` objects add entity data, including the temperate, cold, and warm cow variants.
- Add another entry to give a mob or variant additional weight in the random selection.
- The Game Mods Worker selects one entry per redemption and sends the same selection to every eligible connected installation.

Changes to the shared JSON take effect after the Game Mods Worker is redeployed. No mod JAR update is required for ordinary pool edits.

The local `.minecraft/config/spectrum-chat-summons/mob-pool.json` is retained only for the **K-key local test summon**. It does not affect live Twitch redemptions.

NBT is represented as ordinary JSON values and converted to Minecraft SNBT by the mod. Do not put command text in either pool file.

### Connect to Spectrum

1. Install Fabric Loader and Fabric API for Minecraft Java 26.3 in the client profile.
2. Put the `spectrum-chat-summons` JAR from the GitHub Actions artifact into that profile's `mods` folder.
3. Launch Minecraft and open the pause menu.
4. Choose **Spectrum: Connect to Twitch**. The mod starts a short-lived pairing request and opens Control Center in your browser.
5. Sign in using the Twitch account for the channel you want this Minecraft client to serve, then approve the pairing.
6. Return to Minecraft. The client retrieves its one-time installation credential and connects to Spectrum automatically.
7. In Control Center, open the Minecraft page and enable redemptions for the connected channel (or use **Enable all connected channels**).

The Minecraft connection screen shows connection status and provides a Disconnect action. The credential is stored locally in `.minecraft/config/spectrum-chat-summons/connection.json`; do not share this file.

### Test a local summon

Join a server using an account with permission to run `/summon` (the streamers' OP access is suitable) and press **K**. The mod picks a random enabled entry and sends a summon request one block above the player. The key can be rebound in Minecraft's Controls menu.

### Download the test build

Open [GitHub Actions](https://github.com/rydrakeandlonk-rgb/Chat-Summons-Minecraft/actions), select the latest successful **Build** run, and download the `spectrum-chat-summons` artifact.

## Architecture

This repository is the Minecraft game adapter. It uses the shared Spectrum Base Mod protocol and existing Cloudflare/Event Hub infrastructure rather than creating a second Twitch integration.

Flow:

1. A viewer redeems the configured Channel Point reward on a connected Spectrum Twitch channel.
2. Spectrum Event Hub routes the verified redemption to the matching Minecraft installation.
3. The client validates and deduplicates the instruction.
4. The mod selects an entity from its local allowlist and requests a summon through the player's permitted server command interface.
5. The server confirms the summon; only then does the client announce the result.
6. The client acknowledges the instruction to Spectrum.

## Safety boundaries

- Client-side only; no mod installation is required on the Minecraft server or other players.
- No arbitrary command execution from Twitch payloads.
- Entity identifiers are validated and selected from a local mob pool; NBT data is locally configured.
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
- [x] Editable JSON mob pool with per-entry NBT variants
- [ ] Server-confirmed summon result and announcement
- [x] Shared Java Spectrum protocol client and authenticated connection
- [x] Control Center installation registration and pairing
- [x] Event Hub redemption routing and instruction acknowledgement (backend PR)
- [x] Channel Points reward template in the existing Reward Manager (backend PR)
- [ ] End-to-end test with a real Twitch redemption

See [the project issues](https://github.com/rydrakeandlonk-rgb/Chat-Summons-Minecraft/issues) for implementation work.
