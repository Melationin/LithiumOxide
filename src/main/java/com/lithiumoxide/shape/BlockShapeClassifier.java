package com.lithiumoxide.shape;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.lang.reflect.Method;

/**
 * Classifies whether a {@link Block} has any custom {@code updateShape} or Lithium
 * {@code lithium$handleShapeUpdate} behavior, caching a compact byte flag directly on
 * the {@code BlockBehaviour} instance.
 */
public final class BlockShapeClassifier {
	private static final byte UNKNOWN = 0;
	private static final byte NO_OP = 1;
	private static final byte HAS_UPDATE = 2;

	private BlockShapeClassifier() {
	}

	public static boolean needsShapeUpdate(Block block) {
		final BlockShapeFlagAccess access = (BlockShapeFlagAccess) block;
		byte flag = access.lithiumoxide$getShapeUpdateFlag();
		if (flag == UNKNOWN) {
			flag = computeFlag(block);
			access.lithiumoxide$setShapeUpdateFlag(flag);
		}
		return flag == HAS_UPDATE;
	}

	private static byte computeFlag(Block block) {
		Class<?> cls = block.getClass();
		while (cls != null && cls != BlockBehaviour.class) {
			final Method[] methods = cls.getDeclaredMethods();
			for (int i = 0; i < methods.length; i++) {
				final Method m = methods[i];
				final String name = m.getName();
				final int paramCount = m.getParameterCount();
				if ("updateShape".equals(name) && paramCount == 8) {
					return HAS_UPDATE;
				}
				if ("lithium$handleShapeUpdate".equals(name) && paramCount == 5) {
					return HAS_UPDATE;
				}
			}
			cls = cls.getSuperclass();
		}
		return NO_OP;
	}
}
