package com.willoworks.beaconflight;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Plain-JSON config, loaded from {@code <config>/beaconflight.json}.
 *
 * <p>Why this approach (and not Cloth Config / midnightlib): it needs zero extra
 * dependencies, so the mod builds and runs against nothing but the Fabric API, and
 * the file is fully editable without recompiling (edit JSON, then {@code /beaconflight
 * reload} or restart). Cloth/midnightlib would add an in-game GUI but also pull extra
 * runtime libraries; for four scalar values a JSON file is the lighter, more portable
 * choice. GSON is already on the classpath (Minecraft bundles it).
 */
public final class BeaconFlightConfig {

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path PATH =
			FabricLoader.getInstance().getConfigDir().resolve("beaconflight.json");

	// ---- Persisted settings (defaults from the project spec) --------------------

	/** Horizontal+vertical radius (blocks) from a beacon within which flight is available. */
	public double radius = 128.0;

	/** XP points drained per second while actively flying (continuous, never whole levels). */
	public double xpPerSecond = 2.34;

	/** Minimum active beacon tier required (1-4). */
	public int minBeaconTier = 4;

	/** Seconds of Slow Falling granted when flight is cut off, so the player lands safely. */
	public double slowFallSeconds = 4.0;

	// ---- Runtime singleton ------------------------------------------------------

	private static BeaconFlightConfig instance = new BeaconFlightConfig();

	public static BeaconFlightConfig get() {
		return instance;
	}

	// ---- Derived helpers --------------------------------------------------------

	public int slowFallTicks() {
		return Math.max(0, (int) Math.round(slowFallSeconds * 20.0));
	}

	/** XP points to drain per server tick. */
	public double xpPerTick() {
		return xpPerSecond / 20.0;
	}

	private void clamp() {
		if (radius < 1.0) radius = 1.0;
		if (xpPerSecond < 0.0) xpPerSecond = 0.0;
		if (minBeaconTier < 1) minBeaconTier = 1;
		if (minBeaconTier > 4) minBeaconTier = 4;
		if (slowFallSeconds < 0.0) slowFallSeconds = 0.0;
	}

	// ---- Load / save ------------------------------------------------------------

	public static void load(Logger log) {
		BeaconFlightConfig loaded = null;
		if (Files.exists(PATH)) {
			try {
				loaded = GSON.fromJson(Files.readString(PATH), BeaconFlightConfig.class);
			} catch (Exception e) {
				log.warn("[Beacon Flight] Could not parse {}, falling back to defaults: {}",
						PATH, e.toString());
			}
		}
		if (loaded == null) {
			loaded = new BeaconFlightConfig();
		}
		loaded.clamp();
		instance = loaded;
		// Re-write so a missing file is created and any clamped / newly-added fields persist.
		save(log);
	}

	public static void save(Logger log) {
		try {
			Files.createDirectories(PATH.getParent());
			Files.writeString(PATH, GSON.toJson(instance));
		} catch (IOException e) {
			log.warn("[Beacon Flight] Could not write {}: {}", PATH, e.toString());
		}
	}
}
