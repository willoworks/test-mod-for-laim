package com.willoworks.beaconflight;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class BeaconFlight implements ModInitializer {

	public static final String MOD_ID = "beaconflight";
	public static final Logger LOGGER = LoggerFactory.getLogger("Beacon Flight");

	private final FlightManager flightManager = new FlightManager();

	@Override
	public void onInitialize() {
		BeaconFlightConfig.load(LOGGER);
		logConfig("Loaded");

		// Reload config on (re)start so dedicated-server operators can edit it between runs.
		ServerLifecycleEvents.SERVER_STARTING.register(server -> BeaconFlightConfig.load(LOGGER));
		// Drop tracked beacons when a server (incl. an integrated/singleplayer one) shuts down.
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> BeaconTracker.clearAll());

		// The server-authoritative heartbeat: eligibility, XP drain, and flight cut-off.
		ServerTickEvents.END_SERVER_TICK.register(flightManager::onServerTick);

		ServerPlayConnectionEvents.DISCONNECT.register(
				(handler, server) -> flightManager.onPlayerDisconnect(handler.player.getUuid()));

		CommandRegistrationCallback.EVENT.register(
				(dispatcher, registryAccess, environment) -> registerCommands(dispatcher));
	}

	private void registerCommands(CommandDispatcher<ServerCommandSource> dispatcher) {
		dispatcher.register(CommandManager.literal(MOD_ID)
				.requires(source -> source.hasPermissionLevel(2))
				.then(CommandManager.literal("reload").executes(ctx -> {
					BeaconFlightConfig.load(LOGGER);
					logConfig("Reloaded");
					BeaconFlightConfig cfg = BeaconFlightConfig.get();
					ctx.getSource().sendFeedback(() -> Text.literal(
							"[Beacon Flight] reloaded — radius=" + cfg.radius
									+ ", xpPerSecond=" + cfg.xpPerSecond
									+ ", minBeaconTier=" + cfg.minBeaconTier
									+ ", slowFallSeconds=" + cfg.slowFallSeconds), true);
					return 1;
				})));
	}

	private static void logConfig(String what) {
		BeaconFlightConfig cfg = BeaconFlightConfig.get();
		LOGGER.info("[Beacon Flight] {}: radius={}, xpPerSecond={}, minBeaconTier={}, slowFallSeconds={}",
				what, cfg.radius, cfg.xpPerSecond, cfg.minBeaconTier, cfg.slowFallSeconds);
	}
}
