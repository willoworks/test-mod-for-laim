package com.willoworks.beaconflight;

import net.minecraft.registry.RegistryKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Server-side registry of currently-active beacons, keyed by world.
 *
 * <p><b>How "active beacon in range" is detected without scanning blocks:</b> beacons are
 * block entities that already tick themselves. {@code BeaconBlockEntityMixin} reads each
 * beacon's own computed state from that tick (its pyramid tier and whether its beam reaches
 * the sky) and refreshes an entry here. Active beacons refresh every tick; a beacon that is
 * broken or whose chunk unloads simply stops refreshing and its entry expires; a beacon that
 * becomes obstructed or drops below its tier is removed/updated by the mixin. The per-tick
 * eligibility check is therefore just an O(beacons-in-world) walk of a small map — no block
 * iteration. All access happens on the server thread, so no synchronization is required.
 */
public final class BeaconTracker {

	/**
	 * Entries not refreshed within this many ticks are treated as gone. Active beacons refresh
	 * every tick, so this only needs to cover the gap before a broken/unloaded beacon's entry
	 * is pruned. Kept small so flight cuts off promptly when a beacon disappears.
	 */
	private static final long EXPIRY_TICKS = 5L;

	private record Entry(int tier, long lastSeenTick) {}

	private static final Map<RegistryKey<World>, Map<BlockPos, Entry>> WORLDS = new HashMap<>();

	private BeaconTracker() {}

	/** Called from the beacon tick mixin when a beacon is active. */
	public static void update(ServerWorld world, BlockPos pos, int tier, long now) {
		WORLDS.computeIfAbsent(world.getRegistryKey(), k -> new HashMap<>())
				.put(pos.toImmutable(), new Entry(tier, now));
	}

	/** Called from the beacon tick mixin when a beacon is inactive (obstructed / no tier). */
	public static void remove(ServerWorld world, BlockPos pos) {
		Map<BlockPos, Entry> beacons = WORLDS.get(world.getRegistryKey());
		if (beacons != null) {
			beacons.remove(pos);
		}
	}

	public static void clearAll() {
		WORLDS.clear();
	}

	/**
	 * @return {@code true} if at least one active beacon of tier {@code >= minTier} is within
	 *         {@code radius} blocks of {@code playerPos} in the given world. Also lazily prunes
	 *         stale entries while walking the map.
	 */
	public static boolean hasBeaconInRange(ServerWorld world, Vec3d playerPos,
											double radius, int minTier, long now) {
		Map<BlockPos, Entry> beacons = WORLDS.get(world.getRegistryKey());
		if (beacons == null || beacons.isEmpty()) {
			return false;
		}
		final double radiusSq = radius * radius;
		boolean found = false;

		Iterator<Map.Entry<BlockPos, Entry>> it = beacons.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<BlockPos, Entry> mapEntry = it.next();
			Entry entry = mapEntry.getValue();

			if (now - entry.lastSeenTick() > EXPIRY_TICKS) {
				it.remove(); // beacon stopped ticking (broken / chunk unloaded)
				continue;
			}
			if (found || entry.tier() < minTier) {
				continue; // keep pruning the remaining entries, but no need to range-test
			}

			BlockPos pos = mapEntry.getKey();
			double dx = (pos.getX() + 0.5) - playerPos.x;
			double dy = (pos.getY() + 0.5) - playerPos.y;
			double dz = (pos.getZ() + 0.5) - playerPos.z;
			if (dx * dx + dy * dy + dz * dz <= radiusSq) {
				found = true;
			}
		}
		return found;
	}
}
