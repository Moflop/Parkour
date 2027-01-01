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

/** Step-up hooks for Sable 2.0.7+ sweep-based step resolution. */
@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.sublevel.entity_collision.SubLevelEntityCollision", remap = false)
public abstract class SubLevelEntityCollisionSweepStepMixin {
	private static final String TRY_STEP_UP =
			"tryStepUp(Lnet/minecraft/world/entity/Entity;Ldev/ryanhcode/sable/util/LevelAccelerator;Ldev/ryanhcode/sable/api/math/LevelReusedVectors;Ldev/ryanhcode/sable/companion/math/Pose3dc;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Lorg/joml/Vector3dc;Lorg/joml/Vector3d;)Z";

	/** Include blocks reached by the raised candidate body, including oversized shapes. */
	@WrapOperation(
			method = TRY_STEP_UP,
			at = @At(value = "INVOKE",
					target = "Ldev/ryanhcode/sable/sublevel/entity_collision/SubLevelEntityCollision;shouldStopStepUp(Ldev/ryanhcode/sable/util/LevelAccelerator;Ldev/ryanhcode/sable/api/math/LevelReusedVectors;Ldev/ryanhcode/sable/companion/math/Pose3dc;Ljava/lang/Iterable;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;)Z",
					remap = false),
			remap = false
	)
	private static boolean parkour$includeRaisedBodyBlocks(LevelAccelerator accel, LevelReusedVectors sink,
			Pose3dc pose, Iterable<BlockPos> blocks, OrientedBoundingBox3d body,
			OrientedBoundingBox3d cube, Operation<Boolean> original,
			@Local(argsOnly = true) Entity entity) {
		Iterable<BlockPos> candidates = SableStepHeightCompat.isEnabled(entity)
				? SableStepClearance.candidateBlocks(pose, body, body.getPosition()) : blocks;
		return original.call(accel, sink, pose, candidates, body, cube);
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
			LevelReusedVectors sink, Pose3dc pose, OrientedBoundingBox3d body,
			OrientedBoundingBox3d cube, OrientedBoundingBox3d maxCube, Vector3dc normal,
			Vector3d motion, Operation<Boolean> original,
			@Local(name = "subLevel") SubLevel subLevel,
			@Local(name = "entityBoundsCenter") Vector3d center,
			@Local(name = "entityBounds") AABB bounds,
			@Local(name = "maxMTV") Vector3d mtv) {
		if (!SableStepHeightCompat.isEnabled(entity)) {
			return original.call(entity, accel, sink, pose, body, cube, maxCube, normal, motion);
		}
		Vector3d before = new Vector3d(motion);
		Quaterniond orientation = new Quaterniond(body.getOrientation());
		Vector3d up = new Vector3d(sink.entityUpDirection);
		boolean stepped = original.call(entity, accel, sink, pose, body, cube, maxCube, normal, motion);
		return stepped && SableStepClearance.validateProposedStep(entity, bounds, orientation, center,
				before, mtv, normal, up, motion, accel, subLevel, pose);
	}

	@WrapOperation(
			method = TRY_STEP_UP,
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;maxUpStep()F",
					remap = false),
			remap = false
	)
	private static float parkour$refreshSprintStepHeight(Entity entity, Operation<Float> original) {
		SableStepHeightCompat.refreshStepHeight(entity);
		return SableStepHeightCompat.sweepStepLimit(entity, original.call(entity));
	}
}
