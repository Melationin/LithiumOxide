package com.lithiumoxide.shape;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.lang.reflect.Method;

/**
 * Classifies whether a {@link Block} has any custom {@code updateShape} (including Lithium's
 * {@code lithium$handleShapeUpdate}) or {@code neighborChanged} behavior, packing both flags
 * into a single cached byte on the {@code BlockBehaviour} instance.
 */
public final class BlockShapeClassifier {
	private static final byte BIT_COMPUTED = 1;
	private static final byte BIT_HAS_SHAPE = 2;
	private static final byte BIT_HAS_NEIGHBOR = 4;
	private static final int ALL_FOUND = BIT_HAS_SHAPE | BIT_HAS_NEIGHBOR;

	private BlockShapeClassifier() {
	}

	public static boolean needsShapeUpdate(Block block) {
		return (getFlags(block) & BIT_HAS_SHAPE) != 0;
	}

	public static boolean needsNeighborChanged(Block block) {
		return (getFlags(block) & BIT_HAS_NEIGHBOR) != 0;
	}

	private static byte getFlags(Block block) {
		final BlockShapeFlagAccess access = (BlockShapeFlagAccess) block;
		byte flags = access.lithiumoxide$getShapeUpdateFlag();
		if (flags == 0) {
			flags = computeFlags(block);
			access.lithiumoxide$setShapeUpdateFlag(flags);
		}
		return flags;
	}

	private static byte computeFlags(Block block) {
		int flags = 0;
		Class<?> cls = block.getClass();
		while (cls != null && cls != BlockBehaviour.class) {
			final Method[] methods = cls.getDeclaredMethods();
			for (int i = 0; i < methods.length; i++) {
				final Method m = methods[i];
				final String name = m.getName();
				final int paramCount = m.getParameterCount();
				if (paramCount == 8 && "updateShape".equals(name)) {
					flags |= BIT_HAS_SHAPE;
				} else if (paramCount == 5 && "lithium$handleShapeUpdate".equals(name)) {
					flags |= BIT_HAS_SHAPE;
				} else if (paramCount == 6 && "neighborChanged".equals(name)) {
					flags |= BIT_HAS_NEIGHBOR;
				}
			}
			if ((flags & ALL_FOUND) == ALL_FOUND) {
				break;
			}
			cls = cls.getSuperclass();
		}
		return (byte) (flags | BIT_COMPUTED);
	}
}
