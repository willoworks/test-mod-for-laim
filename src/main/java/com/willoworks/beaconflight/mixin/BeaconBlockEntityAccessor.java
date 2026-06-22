package com.willoworks.beaconflight.mixin;

import net.minecraft.block.entity.BeaconBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/**
 * Exposes the two pieces of beacon state we need to decide "active and which tier":
 * <ul>
 *   <li>{@code level} — the pyramid tier (0 = no valid pyramid, 1-4 otherwise).</li>
 *   <li>{@code beamSegments} — non-empty iff the beam reaches the sky unobstructed. Vanilla
 *       only applies beacon effects when {@code level > 0 && !beamSegments.isEmpty()}, so the
 *       same pair is exactly "the beacon is functioning".</li>
 * </ul>
 */
@Mixin(BeaconBlockEntity.class)
public interface BeaconBlockEntityAccessor {

	@Accessor("level")
	int beaconflight$getLevel();

	@Accessor("beamSegments")
	List<BeaconBlockEntity.BeamSegment> beaconflight$getBeamSegments();
}
