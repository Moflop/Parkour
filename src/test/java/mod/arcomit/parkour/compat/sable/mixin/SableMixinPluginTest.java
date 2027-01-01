package mod.arcomit.parkour.compat.sable.mixin;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LocalVariableNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.IOException;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SableMixinPluginTest {
	private static final String OWNER =
			"dev/ryanhcode/sable/sublevel/entity_collision/SubLevelEntityCollision";
	private static final String COLLIDE_DESC =
			"(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Ldev/ryanhcode/sable/api/math/LevelReusedVectors;)Ldev/ryanhcode/sable/sublevel/entity_collision/SubLevelEntityCollision$CollisionInfo;";
	private static final String LEGACY_TRY_STEP_UP_DESC =
			"(Lnet/minecraft/world/entity/Entity;Ldev/ryanhcode/sable/util/LevelAccelerator;Ldev/ryanhcode/sable/api/math/LevelReusedVectors;Ldev/ryanhcode/sable/companion/math/Pose3dc;Ljava/lang/Iterable;Lorg/joml/Vector3dc;Lnet/minecraft/world/phys/AABB;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Lorg/joml/Vector3dc;Lorg/joml/Vector3dc;Lorg/joml/Vector3d;)Z";
	private static final String LEGACY_HAS_COLLISION_DESC =
			"(Ldev/ryanhcode/sable/util/LevelAccelerator;Ldev/ryanhcode/sable/api/math/LevelReusedVectors;Ldev/ryanhcode/sable/companion/math/Pose3dc;Ljava/lang/Iterable;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Lorg/joml/Vector3d;)Z";
	private static final String SWEEP_TRY_STEP_UP_DESC =
			"(Lnet/minecraft/world/entity/Entity;Ldev/ryanhcode/sable/util/LevelAccelerator;Ldev/ryanhcode/sable/api/math/LevelReusedVectors;Ldev/ryanhcode/sable/companion/math/Pose3dc;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Lorg/joml/Vector3dc;Lorg/joml/Vector3d;)Z";
	private static final String SWEEP_SHOULD_STOP_DESC =
			"(Ldev/ryanhcode/sable/util/LevelAccelerator;Ldev/ryanhcode/sable/api/math/LevelReusedVectors;Ldev/ryanhcode/sable/companion/math/Pose3dc;Ljava/lang/Iterable;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;)Z";

	private static final String COMMON_MIXIN =
			"mod.arcomit.parkour.compat.sable.mixin.SubLevelEntityCollisionMixin";
	private static final String LEGACY_MIXIN =
			"mod.arcomit.parkour.compat.sable.mixin.SubLevelEntityCollisionLegacyStepMixin";
	private static final String SWEEP_MIXIN =
			"mod.arcomit.parkour.compat.sable.mixin.SubLevelEntityCollisionSweepStepMixin";

	@Test
	void detectsBundledSableClassLayoutAndSelectsExactlyOneStepMixin() throws IOException {
		ClassNode node = loadClasspathNode(OWNER + ".class");
		SableMixinPlugin.StepUpLayout layout = SableMixinPlugin.detectStepUpLayout(node);
		assertTrue(layout == SableMixinPlugin.StepUpLayout.LEGACY
						|| layout == SableMixinPlugin.StepUpLayout.SWEEP,
				"Expected bundled Sable class to match a supported layout, got " + layout);
		assertTrue(SableMixinPlugin.shouldApplySubLevelCollisionMixin(COMMON_MIXIN, node));
		assertEquals(layout == SableMixinPlugin.StepUpLayout.LEGACY,
				SableMixinPlugin.shouldApplySubLevelCollisionMixin(LEGACY_MIXIN, node));
		assertEquals(layout == SableMixinPlugin.StepUpLayout.SWEEP,
				SableMixinPlugin.shouldApplySubLevelCollisionMixin(SWEEP_MIXIN, node));
	}

	@Test
	void detectsLegacyLayoutForSable206() {
		ClassNode node = buildLegacyNode(true);
		assertEquals(SableMixinPlugin.StepUpLayout.LEGACY, SableMixinPlugin.detectStepUpLayout(node));
		assertTrue(SableMixinPlugin.shouldApplySubLevelCollisionMixin(COMMON_MIXIN, node));
		assertTrue(SableMixinPlugin.shouldApplySubLevelCollisionMixin(LEGACY_MIXIN, node));
		assertFalse(SableMixinPlugin.shouldApplySubLevelCollisionMixin(SWEEP_MIXIN, node));
	}

	@Test
	void detectsSweepLayoutForSable207() {
		ClassNode node = buildSweepNode(true);
		assertEquals(SableMixinPlugin.StepUpLayout.SWEEP, SableMixinPlugin.detectStepUpLayout(node));
		assertTrue(SableMixinPlugin.shouldApplySubLevelCollisionMixin(COMMON_MIXIN, node));
		assertFalse(SableMixinPlugin.shouldApplySubLevelCollisionMixin(LEGACY_MIXIN, node));
		assertTrue(SableMixinPlugin.shouldApplySubLevelCollisionMixin(SWEEP_MIXIN, node));
	}

	@Test
	void skipsSweepStepMixinWhenRequiredLocalsAreAbsent() {
		ClassNode node = buildSweepNode(false);
		assertEquals(SableMixinPlugin.StepUpLayout.UNKNOWN, SableMixinPlugin.detectStepUpLayout(node));
		assertTrue(SableMixinPlugin.shouldApplySubLevelCollisionMixin(COMMON_MIXIN, node));
		assertFalse(SableMixinPlugin.shouldApplySubLevelCollisionMixin(LEGACY_MIXIN, node));
		assertFalse(SableMixinPlugin.shouldApplySubLevelCollisionMixin(SWEEP_MIXIN, node));
	}

	@Test
	void skipsLegacyStepMixinWhenStepLoopConstantChanges() {
		ClassNode node = buildLegacyNode(false);
		assertEquals(SableMixinPlugin.StepUpLayout.UNKNOWN, SableMixinPlugin.detectStepUpLayout(node));
		assertTrue(SableMixinPlugin.shouldApplySubLevelCollisionMixin(COMMON_MIXIN, node));
		assertFalse(SableMixinPlugin.shouldApplySubLevelCollisionMixin(LEGACY_MIXIN, node));
		assertFalse(SableMixinPlugin.shouldApplySubLevelCollisionMixin(SWEEP_MIXIN, node));
	}

	@Test
	void nullTargetClassSafelyDisablesSubLevelCollisionMixins() {
		assertEquals(SableMixinPlugin.StepUpLayout.UNKNOWN, SableMixinPlugin.detectStepUpLayout(null));
		assertFalse(SableMixinPlugin.shouldApplySubLevelCollisionMixin(COMMON_MIXIN, null));
		assertFalse(SableMixinPlugin.shouldApplySubLevelCollisionMixin(LEGACY_MIXIN, null));
		assertFalse(SableMixinPlugin.shouldApplySubLevelCollisionMixin(SWEEP_MIXIN, null));
	}

	private static ClassNode loadClasspathNode(String resource) throws IOException {
		try (InputStream in = SableMixinPluginTest.class.getClassLoader().getResourceAsStream(resource)) {
			assertNotNull(in, "Expected resource on test classpath: " + resource);
			ClassNode node = new ClassNode();
			new ClassReader(in.readAllBytes()).accept(node, 0);
			return node;
		}
	}

	private static ClassNode buildSweepNode(boolean withLocals) {
		ClassNode node = new ClassNode();
		node.name = OWNER;

		MethodNode collide = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
				"collide", COLLIDE_DESC, null, null);
		LabelNode start = new LabelNode();
		LabelNode end = new LabelNode();
		collide.instructions.add(start);
		collide.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, OWNER,
				"tryStepUp", SWEEP_TRY_STEP_UP_DESC, false));
		collide.instructions.add(end);
		if (withLocals) {
			collide.localVariables.add(new LocalVariableNode(
					"subLevel", "Ldev/ryanhcode/sable/sublevel/SubLevel;", null, start, end, 48));
			collide.localVariables.add(new LocalVariableNode(
					"entityBoundsCenter", "Lorg/joml/Vector3d;", null, start, end, 21));
			collide.localVariables.add(new LocalVariableNode(
					"entityBounds", "Lnet/minecraft/world/phys/AABB;", null, start, end, 7));
			collide.localVariables.add(new LocalVariableNode(
					"maxMTV", "Lorg/joml/Vector3d;", null, start, end, 32));
		}

		MethodNode tryStepUp = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC,
				"tryStepUp", SWEEP_TRY_STEP_UP_DESC, null, null);
		tryStepUp.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL,
				"net/minecraft/world/entity/Entity", "maxUpStep", "()F", false));
		tryStepUp.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, OWNER,
				"shouldStopStepUp", SWEEP_SHOULD_STOP_DESC, false));

		MethodNode shouldStopStepUp = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC,
				"shouldStopStepUp", SWEEP_SHOULD_STOP_DESC, null, null);

		node.methods.add(collide);
		node.methods.add(tryStepUp);
		node.methods.add(shouldStopStepUp);
		return node;
	}

	private static ClassNode buildLegacyNode(boolean withStepConstants) {
		ClassNode node = new ClassNode();
		node.name = OWNER;

		MethodNode collide = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
				"collide", COLLIDE_DESC, null, null);
		LabelNode start = new LabelNode();
		LabelNode end = new LabelNode();
		collide.instructions.add(start);
		collide.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, OWNER,
				"tryStepUp", LEGACY_TRY_STEP_UP_DESC, false));
		collide.instructions.add(end);
		collide.localVariables.add(new LocalVariableNode(
				"subLevel", "Ldev/ryanhcode/sable/sublevel/SubLevel;", null, start, end, 48));

		MethodNode tryStepUp = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC,
				"tryStepUp", LEGACY_TRY_STEP_UP_DESC, null, null);
		tryStepUp.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL,
				"net/minecraft/world/entity/Entity", "maxUpStep", "()F", false));
		tryStepUp.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL,
				"org/joml/Vector3d", "add", "(DDD)Lorg/joml/Vector3d;", false));
		tryStepUp.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, OWNER,
				"hasCollision", LEGACY_HAS_COLLISION_DESC, false));
		if (withStepConstants) {
			tryStepUp.instructions.add(new LdcInsnNode(0.0625D));
			tryStepUp.instructions.add(new LdcInsnNode(0.0625D));
		}

		MethodNode hasCollision = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC,
				"hasCollision", LEGACY_HAS_COLLISION_DESC, null, null);

		node.methods.add(collide);
		node.methods.add(tryStepUp);
		node.methods.add(hasCollision);
		return node;
	}
}
