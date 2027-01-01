package mod.arcomit.parkour.compat.sable.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ryanhcode.sable.api.math.LevelReusedVectors;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.entity_collision.SubLevelEntityCollision;
import mod.arcomit.parkour.compat.sable.SableMovementCompat;
import mod.arcomit.parkour.compat.sable.SableWallSeamCompat;
import mod.arcomit.parkour.content.context.ParkourContext;
import mod.arcomit.parkour.utils.ParkourChecks;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Keep the same wall sprint and movement behavior when Sable performs collision resolution. */
@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.sublevel.entity_collision.SubLevelEntityCollision", remap = false)
public abstract class SubLevelEntityCollisionMixin {
	@WrapMethod(method = "collide", remap = false)
	private static SubLevelEntityCollision.CollisionInfo parkour$slideAcrossStaticWallSeam(
			Entity entity, Vec3 requested, Vec3 velocity, LevelReusedVectors sink,
			Operation<SubLevelEntityCollision.CollisionInfo> original) {
		Vec3 beforeVelocity = entity.getDeltaMovement();
		SubLevel beforeTracking = ((EntityMovementExtension) entity).sable$getTrackingSubLevel();
		SubLevelEntityCollision.CollisionInfo result = original.call(entity, requested, velocity, sink);
		Vec3 intended = beforeTracking == null ? requested.add(velocity) : requested;
		Vec3 repaired = SableWallSeamCompat.slideDynamic(entity, intended, result.motion);
		if (!repaired.equals(result.motion)) {
			Vec3 afterVelocity = entity.getDeltaMovement();
			// Sable also removes velocity along the rejected seam normal. Restore
			// only the tangent whose movement the clearance check actually recovered.
			entity.setDeltaMovement(
					Math.abs(repaired.x) > Math.abs(result.motion.x) + .002 ? beforeVelocity.x : afterVelocity.x,
					afterVelocity.y,
					Math.abs(repaired.z) > Math.abs(result.motion.z) + .002 ? beforeVelocity.z : afterVelocity.z);
			if (Math.abs(repaired.y - result.motion.y) > 1.0E-7
					&& Math.abs(repaired.y - intended.y) <= 1.0E-7) {
				// The checked outward route removed this lip contact. Leaving its
				// grounded flag set would zero jump velocity after movement, even
				// though the full requested vertical path was recovered.
				result.verticalCollision = false;
				result.verticalCollisionBelow = false;
				result.trackingSubLevel = beforeTracking;
				entity.setOnGround(false);
				entity.setDeltaMovement(entity.getDeltaMovement().x, beforeVelocity.y,
						entity.getDeltaMovement().z);
			}
			result.motion = repaired;
		}
		return result;
	}

	@WrapOperation(
			method = "collide",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;setSprinting(Z)V", remap = false),
			remap = false
	)
	private static void parkour$preserveWallSprint(Entity entity, boolean sprinting,
			Operation<Void> original) {
		if (!sprinting && entity instanceof Player player && player.isSprinting()
				&& !ParkourChecks.isVanillaState(ParkourContext.get(player))
				&& ParkourChecks.canPerformBehavior(player)) {
			return;
		}
		original.call(entity, sprinting);
	}

	/** Corrective moves resolve collisions at the player's current position. */
	@WrapOperation(
			method = "collide",
			at = @At(value = "INVOKE",
					target = "Ldev/ryanhcode/sable/companion/math/Pose3d;transformPosition(Lorg/joml/Vector3d;)Lorg/joml/Vector3d;",
					ordinal = 0, remap = false),
			remap = false
	)
	private static Vector3d parkour$avoidRepeatedTrackingTransport(Pose3d currentPose,
			Vector3d localPosition, Operation<Vector3d> original,
			@Local(argsOnly = true) Entity entity, @Local(ordinal = 1) Pose3d previousPose) {
		if (SableMovementCompat.isCorrectionMove(entity)) {
			// The preceding inverse used this same previous substep pose. Reapply it
			// to restore the world point while keeping native tracking and SAT intact.
			return previousPose.transformPosition(localPosition);
		}
		return original.call(currentPose, localPosition);
	}
}
