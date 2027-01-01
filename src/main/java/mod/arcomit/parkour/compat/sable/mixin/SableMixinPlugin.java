package mod.arcomit.parkour.compat.sable.mixin;

import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.fml.loading.moddiscovery.ModFileInfo;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LocalVariableNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/** Avoid loading Sable compatibility mixins when the optional mod is absent or its step layout differs. */
public final class SableMixinPlugin implements IMixinConfigPlugin {
	private static final String SUB_LEVEL_ENTITY_COLLISION =
			"dev.ryanhcode.sable.sublevel.entity_collision.SubLevelEntityCollision";
	private static final String SUB_LEVEL_ENTITY_COLLISION_INTERNAL =
			"dev/ryanhcode/sable/sublevel/entity_collision/SubLevelEntityCollision";
	private static final String COLLIDE_DESC =
			"(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Ldev/ryanhcode/sable/api/math/LevelReusedVectors;)Ldev/ryanhcode/sable/sublevel/entity_collision/SubLevelEntityCollision$CollisionInfo;";
	private static final String LEGACY_TRY_STEP_UP_DESC =
			"(Lnet/minecraft/world/entity/Entity;Ldev/ryanhcode/sable/util/LevelAccelerator;Ldev/ryanhcode/sable/api/math/LevelReusedVectors;Ldev/ryanhcode/sable/companion/math/Pose3dc;Ljava/lang/Iterable;Lorg/joml/Vector3dc;Lnet/minecraft/world/phys/AABB;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Lorg/joml/Vector3dc;Lorg/joml/Vector3dc;Lorg/joml/Vector3d;)Z";
	private static final String LEGACY_HAS_COLLISION_DESC =
			"(Ldev/ryanhcode/sable/util/LevelAccelerator;Ldev/ryanhcode/sable/api/math/LevelReusedVectors;Ldev/ryanhcode/sable/companion/math/Pose3dc;Ljava/lang/Iterable;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Lorg/joml/Vector3d;)Z";
	private static final String SWEEP_TRY_STEP_UP_DESC =
			"(Lnet/minecraft/world/entity/Entity;Ldev/ryanhcode/sable/util/LevelAccelerator;Ldev/ryanhcode/sable/api/math/LevelReusedVectors;Ldev/ryanhcode/sable/companion/math/Pose3dc;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Lorg/joml/Vector3dc;Lorg/joml/Vector3d;)Z";
	private static final String SWEEP_SHOULD_STOP_STEP_UP_DESC =
			"(Ldev/ryanhcode/sable/util/LevelAccelerator;Ldev/ryanhcode/sable/api/math/LevelReusedVectors;Ldev/ryanhcode/sable/companion/math/Pose3dc;Ljava/lang/Iterable;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;)Z";

	private static final String COMMON_COLLISION_MIXIN =
			"mod.arcomit.parkour.compat.sable.mixin.SubLevelEntityCollisionMixin";
	private static final String LEGACY_STEP_MIXIN =
			"mod.arcomit.parkour.compat.sable.mixin.SubLevelEntityCollisionLegacyStepMixin";
	private static final String SWEEP_STEP_MIXIN =
			"mod.arcomit.parkour.compat.sable.mixin.SubLevelEntityCollisionSweepStepMixin";

	private boolean resolvedCollisionNode;
	@Nullable
	private ClassNode cachedCollisionNode;

	@Override
	public void onLoad(String mixinPackage) {}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		LoadingModList modList = LoadingModList.get();
		if (modList == null) {
			return false;
		}
		ModFileInfo sableMod = modList.getModFileById("sable");
		if (sableMod == null) {
			return false;
		}
		if (!SUB_LEVEL_ENTITY_COLLISION.equals(targetClassName)) {
			return true;
		}
		return shouldApplySubLevelCollisionMixin(mixinClassName, getSubLevelCollisionNode(sableMod));
	}

	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String targetClassName, ClassNode targetClass,
			String mixinClassName, IMixinInfo mixinInfo) {}

	@Override
	public void postApply(String targetClassName, ClassNode targetClass,
			String mixinClassName, IMixinInfo mixinInfo) {}

	enum StepUpLayout {
		LEGACY,
		SWEEP,
		UNKNOWN
	}

	static boolean shouldApplySubLevelCollisionMixin(String mixinClassName,
			@Nullable ClassNode targetClass) {
		if (targetClass == null) {
			return false;
		}
		if (COMMON_COLLISION_MIXIN.equals(mixinClassName)) {
			return findMethod(targetClass, "collide", COLLIDE_DESC) != null;
		}
		if (LEGACY_STEP_MIXIN.equals(mixinClassName)) {
			return detectStepUpLayout(targetClass) == StepUpLayout.LEGACY;
		}
		if (SWEEP_STEP_MIXIN.equals(mixinClassName)) {
			return detectStepUpLayout(targetClass) == StepUpLayout.SWEEP;
		}
		return true;
	}

	static StepUpLayout detectStepUpLayout(@Nullable ClassNode targetClass) {
		if (targetClass == null) {
			return StepUpLayout.UNKNOWN;
		}
		MethodNode collide = findMethod(targetClass, "collide", COLLIDE_DESC);
		if (collide == null) {
			return StepUpLayout.UNKNOWN;
		}

		MethodNode sweepTryStepUp = findMethod(targetClass, "tryStepUp", SWEEP_TRY_STEP_UP_DESC);
		if (sweepTryStepUp != null
				&& findMethod(targetClass, "shouldStopStepUp", SWEEP_SHOULD_STOP_STEP_UP_DESC) != null
				&& invokes(collide, SUB_LEVEL_ENTITY_COLLISION_INTERNAL, "tryStepUp", SWEEP_TRY_STEP_UP_DESC)
				&& invokes(sweepTryStepUp, SUB_LEVEL_ENTITY_COLLISION_INTERNAL,
						"shouldStopStepUp", SWEEP_SHOULD_STOP_STEP_UP_DESC)
				&& invokes(sweepTryStepUp, "net/minecraft/world/entity/Entity", "maxUpStep", "()F")
				&& hasLocal(collide, "subLevel", "Ldev/ryanhcode/sable/sublevel/SubLevel;")
				&& hasLocal(collide, "entityBoundsCenter", "Lorg/joml/Vector3d;")
				&& hasLocal(collide, "entityBounds", "Lnet/minecraft/world/phys/AABB;")
				&& hasLocal(collide, "maxMTV", "Lorg/joml/Vector3d;")) {
			return StepUpLayout.SWEEP;
		}

		MethodNode legacyTryStepUp = findMethod(targetClass, "tryStepUp", LEGACY_TRY_STEP_UP_DESC);
		if (legacyTryStepUp != null
				&& findMethod(targetClass, "hasCollision", LEGACY_HAS_COLLISION_DESC) != null
				&& invokes(collide, SUB_LEVEL_ENTITY_COLLISION_INTERNAL, "tryStepUp", LEGACY_TRY_STEP_UP_DESC)
				&& invokes(legacyTryStepUp, SUB_LEVEL_ENTITY_COLLISION_INTERNAL,
						"hasCollision", LEGACY_HAS_COLLISION_DESC)
				&& invokes(legacyTryStepUp, "org/joml/Vector3d", "add", "(DDD)Lorg/joml/Vector3d;")
				&& invokes(legacyTryStepUp, "net/minecraft/world/entity/Entity", "maxUpStep", "()F")
				&& countDoubleConstant(legacyTryStepUp, 0.0625D) >= 2
				&& hasLocal(collide, "subLevel", "Ldev/ryanhcode/sable/sublevel/SubLevel;")) {
			return StepUpLayout.LEGACY;
		}

		return StepUpLayout.UNKNOWN;
	}

	@Nullable
	private ClassNode getSubLevelCollisionNode(ModFileInfo sableMod) {
		if (!resolvedCollisionNode) {
			cachedCollisionNode = readTargetClassNode(sableMod, SUB_LEVEL_ENTITY_COLLISION);
			resolvedCollisionNode = true;
		}
		return cachedCollisionNode;
	}

	@Nullable
	private static ClassNode readTargetClassNode(ModFileInfo sableMod, String targetClassName) {
		String resource = targetClassName.replace('.', '/') + ".class";
		if (sableMod.getFile() != null) {
			Path classFile = sableMod.getFile().findResource(resource.split("/"));
			if (classFile != null && Files.isRegularFile(classFile)) {
				try {
					return parseClassNode(Files.readAllBytes(classFile));
				} catch (IOException ignored) {
					// Fall through to resource stream lookup below.
				}
			}
		}
		try (InputStream stream = MixinService.getService().getResourceAsStream(resource)) {
			if (stream != null) {
				return parseClassNode(stream.readAllBytes());
			}
		} catch (IOException ignored) {
			// Fall through to bytecode provider below.
		}
		try {
			return MixinService.getService().getBytecodeProvider().getClassNode(targetClassName, true);
		} catch (ClassNotFoundException | IOException ignored) {
			return null;
		}
	}

	private static ClassNode parseClassNode(byte[] bytes) {
		ClassNode node = new ClassNode();
		new ClassReader(bytes).accept(node, 0);
		return node;
	}

	@Nullable
	private static MethodNode findMethod(ClassNode owner, String name, String desc) {
		if (owner.methods == null) {
			return null;
		}
		for (MethodNode method : owner.methods) {
			if (name.equals(method.name) && desc.equals(method.desc)) {
				return method;
			}
		}
		return null;
	}

	private static boolean invokes(MethodNode method, String owner, String name, String desc) {
		if (method.instructions == null) {
			return false;
		}
		for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
			if (insn instanceof MethodInsnNode call
					&& owner.equals(call.owner)
					&& name.equals(call.name)
					&& desc.equals(call.desc)) {
				return true;
			}
		}
		return false;
	}

	private static int countDoubleConstant(MethodNode method, double value) {
		if (method.instructions == null) {
			return 0;
		}
		int count = 0;
		for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
			if (insn instanceof LdcInsnNode ldc
					&& ldc.cst instanceof Double constant
					&& Double.compare(constant, value) == 0) {
				count++;
			}
		}
		return count;
	}

	private static boolean hasLocal(MethodNode method, String name, String desc) {
		if (method.localVariables == null) {
			return false;
		}
		for (LocalVariableNode local : method.localVariables) {
			if (name.equals(local.name) && desc.equals(local.desc)) {
				return true;
			}
		}
		return false;
	}
}
