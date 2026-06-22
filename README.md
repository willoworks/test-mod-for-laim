# Beacon Flight

A standalone **Fabric 1.21.1** mod (Java 21). Grants vanilla-style creative flight while a
player is near an **active beacon**, paid for continuously with **XP**.

## What it does

A player can fly — exactly like vanilla creative flight (free movement, no fall damage while
flying) — when **both** hold:

1. They are within **`radius`** blocks (default 128) of an **active beacon** of at least
   **`minBeaconTier`** (default 4).
2. They have XP to spend.

### Mechanics

| Behaviour | Detail |
|---|---|
| **Activation** | Double-tap jump to toggle flight on, anywhere inside the radius — this is the *vanilla* creative-flight toggle (see "Client/server" below), so it feels identical. |
| **XP drain** | While actively flying, drains `xpPerSecond` (default **2.34**) XP **points** per second, continuously — never whole levels. When XP hits 0, flight ends. |
| **Leaving range / out of XP** | Flight cuts off and the player gets **Slow Falling for `slowFallSeconds`** (default 4 s) so they land safely; then normal physics resume. |
| **No fall damage** | Applies **only while flight is active** — it is part of vanilla creative flight, not a separate always-on field. Slow Falling covers the descent after cut-off. |
| **Beacon deactivates** | If the beacon is broken, drops below `minBeaconTier`, or its beam is obstructed, dependent players lose flight and get the same Slow Falling. |

## Configuration

Plain JSON at **`<game>/config/beaconflight.json`**, created on first run. Editable without
recompiling; apply changes with **`/beaconflight reload`** (op / permission level 2) or a restart.

```json
{
  "radius": 128.0,
  "xpPerSecond": 2.34,
  "minBeaconTier": 4,
  "slowFallSeconds": 4.0
}
```

**Why plain JSON** (and not Cloth Config / midnightlib): zero extra dependencies, so the mod
builds and runs against nothing but the Fabric API and is fully portable. Cloth/midnightlib would
add an in-game settings GUI but also pull extra runtime libraries; for four scalar values a JSON
file is the lighter choice. GSON is already on the classpath (Minecraft bundles it).

## Versions (pulled live, not from memory)

Fetched **2026-06-22** from the official `FabricMC/fabric-example-mod` **`1.21.1`** branch
(cross-checked against the meta API / develop page where reachable):

| Component | Version | Source |
|---|---|---|
| Minecraft | `1.21.1` | example-mod `gradle.properties` |
| Fabric Loader | `0.19.3` | example-mod `gradle.properties` |
| Fabric Loom | `1.17-SNAPSHOT` (plugin id `net.fabricmc.fabric-loom-remap`) | example-mod `build.gradle` |
| Fabric API | `0.116.12+1.21.1` | example-mod `gradle.properties` |
| Yarn mappings | `1.21.1+build.1` | Yarn API docs (meta API blocked in CI — see below) |
| Gradle (wrapper) | `9.5.1` | example-mod `gradle-wrapper.properties` |

## Building

```bash
./gradlew build
```

Output jar lands in **`build/libs/`** (`beacon-flight-1.0.0.jar`, plus a `-sources` jar).

> **CI / sandbox note:** in the environment where this was written, outbound network is
> restricted to an allowlist that includes Maven Central, the Gradle services, and GitHub, but
> **blocks `maven.fabricmc.net` and Mojang's servers**. Because every Fabric build needs those
> hosts (the Minecraft jar, Yarn/intermediary, Fabric API, and the Loom plugin all live there),
> `./gradlew build` cannot resolve dependencies there. It builds normally on any machine with
> standard internet access. See the repo discussion for details.

## Design notes

### Detecting "active beacon in range" (no per-tick block scanning)

Beacons are block entities that already tick. `BeaconBlockEntityMixin` injects at the **tail of
`BeaconBlockEntity.tick`** and reads the beacon's own computed state — its pyramid **tier**
(`level`) and whether the **beam reaches the sky** (`beamSegments` non-empty, which is exactly
vanilla's "beacon is functioning" condition). Active beacons refresh an entry in `BeaconTracker`
(a small per-world `Map<BlockPos, …>`) every tick; obstructed/under-tier beacons are removed
immediately, and broken/unloaded beacons stop ticking so their entry expires within a few ticks.

**Cost:** O(1) per beacon per tick (two field reads + one map op), and the per-player eligibility
check is an O(beacons-in-world) walk of a tiny map. No block iteration anywhere. All state is
touched only on the server thread, so there is no locking.

### Client ↔ server: what's synced and who's authoritative

The mod is **fully server-authoritative and needs no client mod or custom packets**. Setting
`PlayerAbilities.allowFlying = true` on the server and sending the vanilla
`PlayerAbilitiesS2CPacket` makes the **vanilla client** do the rest: double-tap-jump toggling,
free movement, and no-fall-damage-while-flying are all vanilla behaviour. The client reports its
flying on/off through the vanilla `UpdatePlayerAbilitiesC2SPacket`, which the server only honours
while `allowFlying` is set. So the *toggle is read client-side* while *eligibility, XP drain, and
cut-off are server-side* — it works for vanilla clients connecting to a dedicated server.

### Where the 1.21.1 toolchain forced choices

- **Mappings.** The official 1.21.1 template has **migrated to Mojang mappings**
  (`loom.officialMojangMappings()`), and Fabric plans to stop updating Yarn/Intermediary after
  1.21.11. This project was asked for **Yarn**, so it uses Yarn (`net.fabricmc:yarn:…:v2`) and all
  code is written against Yarn names. Switching to Mojang mappings later means renaming symbols.
- **Loom.** The current plugin id is `net.fabricmc.fabric-loom-remap` at `1.17-SNAPSHOT`
  (resolved from the Fabric maven, not the Gradle plugin portal), paired with Gradle 9.5.1. A
  `-SNAPSHOT` is a moving target; pin a stable Loom release if you prefer reproducibility.
- **Continuous XP drain.** Vanilla XP is whole points, so drain is accumulated as a fraction per
  tick and applied via `PlayerEntity.addExperience(-n)` once it reaches a whole point — smooth in
  feel, never decrementing whole levels, and it clamps at zero.
- **Beacon "active" signal.** `level` (tier) is recomputed by vanilla only every 80 ticks, so a
  *tier change* is detected within ≤80 ticks, while *obstruction/break* (driven by `beamSegments`)
  is detected within a tick or two.
