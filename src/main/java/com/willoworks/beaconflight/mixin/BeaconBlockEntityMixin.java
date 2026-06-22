package com.willoworks.beaconflight.mixin;

import com.willoworks.beaconflight.BeaconTracker;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BeaconBlockEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps {@link BeaconTracker} in sync from the beacon's own server-side tick.
 *
 * <p>Cost is O(1) per beacon per tick (two field reads plus one map put/remove); the number
 * of beacons in a world is tiny, so this is effectively free and avoids any block scanning.
 * Beam-obstruction and break are reflected within a tick or two; a tier change is reflected on
 * the beacon's next tier recompute (vanilla does that every 80 ticks).
 */
@Mixin(BeaconBlockEntity.class)
public abstract class BeaconBlockEntityMixin {

	@Inject(method = "tick", at = @At("TAIL"))
	private static void beaconflight$trackBeacon(World world, BlockPos pos, BlockState state,
												 BeaconBlockEntity blockEntity, CallbackInfo ci) {
		if (!(world instanceof ServerWorld serverWorld)) {
			return; // server-authoritative only
		}

		BeaconBlockEntityAccessor accessor = (BeaconBlockEntityAccessor) blockEntity;
		int tier = accessor.beaconflight$getLevel();
		boolean active = tier > 0 && !accessor.beaconflight$getBeamSegments().isEmpty();

		if (active) {
			BeaconTracker.update(serverWorld, pos, tier, serverWorld.getTime());
		} else {
			BeaconTracker.remove(serverWorld, pos);
		}
	}
}
