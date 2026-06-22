package com.willoworks.beaconflight;

import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerAbilities;
import net.minecraft.network.packet.s2c.play.PlayerAbilitiesS2CPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server-side authority for beacon flight. Runs once per server tick.
 *
 * <p><b>Client/server split:</b> we never read keyboard input. Setting
 * {@code abilities.allowFlying = true} on the server (and syncing it) makes the vanilla client
 * enable its normal creative-flight handling — double-tap-jump to toggle, free movement, and
 * "no fall damage while flying" all come from vanilla, with the exact vanilla feel. The client
 * sends its flying on/off via the vanilla {@code UpdatePlayerAbilitiesC2SPacket}, which the
 * server only honours while {@code allowFlying} is set. So the toggle is read client-side while
 * eligibility, XP drain and cut-off stay fully server-authoritative, and <i>no client mod or
 * custom packet is needed</i> (works for vanilla clients on a dedicated server).
 */
public final class FlightManager {

	/** Per-player state we own. */
	private static final class State {
		/** True when <i>we</i> granted allowFlying (vs. creative mode or another mod). */
		boolean granted;
		/** Fractional XP-point accumulator, so drain is continuous rather than whole points. */
		double xpDrainAcc;
	}

	private final Map<UUID, State> states = new HashMap<>();

	public void onServerTick(MinecraftServer server) {
		BeaconFlightConfig cfg = BeaconFlightConfig.get();
		for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
			tickPlayer(player, cfg);
		}
	}

	public void onPlayerDisconnect(UUID playerId) {
		states.remove(playerId);
	}

	private void tickPlayer(ServerPlayerEntity player, BeaconFlightConfig cfg) {
		// Creative and spectator already fly natively — never touch their abilities.
		if (player.isCreative() || player.isSpectator()) {
			State existing = states.get(player.getUuid());
			if (existing != null) {
				existing.granted = false;
			}
			return;
		}

		ServerWorld world = (ServerWorld) player.getWorld();
		long now = world.getTime();

		boolean beaconInRange = BeaconTracker.hasBeaconInRange(
				world, player.getPos(), cfg.radius, cfg.minBeaconTier, now);
		boolean eligible = beaconInRange && hasXp(player);

		State state = states.computeIfAbsent(player.getUuid(), k -> new State());
		PlayerAbilities abilities = player.getAbilities();

		if (eligible) {
			if (!abilities.allowFlying) {
				// Grant vanilla creative-style flight; the double-tap toggle now works.
				abilities.allowFlying = true;
				state.granted = true;
				state.xpDrainAcc = 0.0;
				syncAbilities(player);
			}
			// Drain XP only while the player is actually flying.
			if (state.granted && abilities.flying) {
				drainXp(player, state, cfg);
				if (!hasXp(player)) {
					endFlight(player, state, /* slowFall = */ true);
				}
			}
		} else if (state.granted) {
			// No longer eligible: left the radius, beacon deactivated/under-tier, or out of XP.
			boolean wasFlying = abilities.flying;
			endFlight(player, state, /* slowFall = */ wasFlying);
		}
	}

	private static boolean hasXp(ServerPlayerEntity player) {
		return player.experienceLevel > 0 || player.experienceProgress > 0.0f;
	}

	private static void drainXp(ServerPlayerEntity player, State state, BeaconFlightConfig cfg) {
		state.xpDrainAcc += cfg.xpPerTick();
		if (state.xpDrainAcc >= 1.0) {
			int wholePoints = (int) state.xpDrainAcc;
			state.xpDrainAcc -= wholePoints;
			// addExperience removes XP points (not whole levels) and clamps the total at zero.
			player.addExperience(-wholePoints);
		}
	}

	/**
	 * Ends flight: clears the flying/allowFlying abilities, syncs to the client, and (optionally)
	 * applies Slow Falling so the player lands safely. "No fall damage" is part of vanilla flight
	 * and ends here with it; Slow Falling negates fall damage during the configured descent.
	 */
	private void endFlight(ServerPlayerEntity player, State state, boolean slowFall) {
		PlayerAbilities abilities = player.getAbilities();
		abilities.flying = false;
		abilities.allowFlying = false;
		syncAbilities(player);

		state.granted = false;
		state.xpDrainAcc = 0.0;

		int ticks = BeaconFlightConfig.get().slowFallTicks();
		if (slowFall && ticks > 0 && !player.isOnGround()) {
			player.addStatusEffect(new StatusEffectInstance(
					StatusEffects.SLOW_FALLING, ticks, 0,
					/* ambient = */ false, /* showParticles = */ false, /* showIcon = */ true));
		}
	}

	private static void syncAbilities(ServerPlayerEntity player) {
		player.networkHandler.sendPacket(new PlayerAbilitiesS2CPacket(player.getAbilities()));
	}
}
