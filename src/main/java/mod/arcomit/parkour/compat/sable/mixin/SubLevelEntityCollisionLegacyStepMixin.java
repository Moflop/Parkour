package mod.arcomit.parkour.compat.sable.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ryanhcode.sable.api.math.LevelReusedVectors;
import dev.ryanhcode.sable.api.math.OrientedBoundingBox3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.util.LevelAccelerator;
import mod.arcomit.parkour.compat.sable.SableStepClearance;
import mod.arcomit.parkour.compat.sable.SableStepHeightCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Step-up hooks for Sable 2.0.6 and earlier discrete step loops. */
@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.sublevel.entity_collision.SubLevelEntityCollision", remap = false)
public abstract class SubLevelEntityCollisionLegacyStepMixin {
	private static final String TRY_STEP_UP =
			"tryStepUp(Lnet/minecraft/world/entity/Entity;Ldev/ryanhcode/sable/util/LevelAccelerator;Ldev/ryanhcode/sable/api/math/LevelReusedVectors;Ldev/ryanhcode/sable/companion/math/Pose3dc;Ljava/lang/Iterable;Lorg/joml/Vector3dc;Lnet/minecraft/world/phys/AABB;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Lorg/joml/Vector3dc;Lorg/joml/Vector3dc;Lorg/joml/Vector3d;)Z";

	/** Include ceiling blocks reached only by a raised candidate body. */
	@WrapOperation(
			method = TRY_STEP_UP,
			at = @At(value = "INVOKE",
					target = "Ldev/ryanhcode/sable/sublevel/entity_collision/SubLevelEntityCollision;hasCollision(Ldev/ryanhcode/sable/util/LevelAccelerator;Ldev/ryanhcode/sable/api/math/LevelReusedVectors;Ldev/ryanhcode/sable/companion/math/Pose3dc;Ljava/lang/Iterable;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Lorg/joml/Vector3d;)Z",
					remap = false),
			remap = false
	)
	private static boolean parkour$includeRaisedBodyBlocks(LevelAccelerator accel, LevelReusedVectors sink,
			Pose3dc pose, Iterable<BlockPos> blocks, OrientedBoundingBox3d body,
			OrientedBoundingBox3d cube, Vector3d center, Operation<Boolean> original,
			@Local(argsOnly = true) Entity entity) {
		Iterable<BlockPos> candidates = SableStepHeightCompat.isEnabled(entity)
				? SableStepClearance.candidateBlocks(pose, body, center) : blocks;
		return original.call(accel, sink, pose, candidates, body, cube, center);
	}

	/** Reject unsafe proposals before the solver commits any upward displacement. */
	@WrapOperation(
			method = "collide",
			at = @At(value = "INVOKE",
					target = "Ldev/ryanhcode/sable/sublevel/entity_collision/SubLevelEntityCollision;" + TRY_STEP_UP,
					remap = false),
			remap = false
	)
	private static boolean parkour$validateStepBeforeMovement(Entity entity, LevelAccelerator accel,
			LevelReusedVectors sink, Pose3dc pose, Iterable<BlockPos> blocks, Vector3dc center,
			AABB bounds, OrientedBoundingBox3d body, OrientedBoundingBox3d cube, Vector3dc mtv,
			Vector3dc normal, Vector3d motion, Operation<Boolean> original,
			@Local(name = "subLevel") SubLevel subLevel) {
		if (!SableStepHeightCompat.isEnabled(entity)) {
			return original.call(entity, accel, sink, pose, blocks, center, bounds, body, cube, mtv, normal, motion);
		}
		Vector3d before = new Vector3d(motion);
		Quaterniond orientation = new Quaterniond(body.getOrientation());
		Vector3d up = new Vector3d(sink.entityUpDirection);
		boolean stepped = original.call(entity, accel, sink, pose, blocks, center, bounds, body, cube, mtv, normal, motion);
		return stepped && SableStepClearance.validateProposedStep(entity, bounds, orientation, center,
				before, mtv, normal, up, motion, accel, subLevel, pose);
	}

	/** Native padding rejects narrow openings that fit the player's actual pose. */
	@WrapOperation(
			method = TRY_STEP_UP,
			at = @At(value = "INVOKE", target = "Lorg/joml/Vector3d;add(DDD)Lorg/joml/Vector3d;",
					remap = false),
			remap = false
	)
	private static Vector3d parkour$useActualStepHeight(Vector3d dimensions, double x, double y, double z,
			Operation<Vector3d> original, @Local(argsOnly = true) Entity entity) {
		// The full upward/horizontal sweep above validates the actual body against
		// this ship, other structures and vanilla blocks. Inflating the probe would
		// otherwise make a 0.6-wide slide require 0.7 blocks of horizontal space.
		return SableStepHeightCompat.isEnabled(entity)
				? original.call(dimensions, 0.0, 0.0, 0.0)
				: original.call(dimensions, x, y, z);
	}

	@WrapOperation(
			method = TRY_STEP_UP,
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;maxUpStep()F",
					remap = false),
			remap = false
	)
	private static float parkour$refreshSprintStepHeight(Entity entity, Operation<Float> original) {
		SableStepHeightCompat.refreshStepHeight(entity);
		return original.call(entity);
	}

	/** Include a non-grid maximum height without ever probing beyond that maximum. */
	@ModifyConstant(method = TRY_STEP_UP, constant = @Constant(doubleValue = 0.0625, ordinal = 1),
			remap = false)
	private static double parkour$includeMaximumStepHeight(double increment,
			@Local(argsOnly = true) Entity entity, @Local(ordinal = 1) double maximumHeight,
			@Local(ordinal = 2) double currentHeight) {
		return SableStepHeightCompat.isEnabled(entity)
				? SableStepHeightCompat.stepIncrement(currentHeight, maximumHeight, increment) : increment;
	}
}
