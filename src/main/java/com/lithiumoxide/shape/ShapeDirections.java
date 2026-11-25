package com.lithiumoxide.shape;

import net.minecraft.core.Direction;

/**
 * Flat primitive lookup tables matching {@code BlockBehaviour.UPDATE_SHAPE_ORDER}
 * ({@code WEST, EAST, DOWN, UP, NORTH, SOUTH}).
 */
public final class ShapeDirections {
	public static final Direction[] ORDER = {
			Direction.WEST,
			Direction.EAST,
			Direction.DOWN,
			Direction.UP,
			Direction.NORTH,
			Direction.SOUTH
	};
	public static final Direction[] OPPOSITE = {
			Direction.EAST,
			Direction.WEST,
			Direction.UP,
			Direction.DOWN,
			Direction.SOUTH,
			Direction.NORTH
	};
	public static final int[] DX = {-1, 1, 0, 0, 0, 0};
	public static final int[] DY = {0, 0, -1, 1, 0, 0};
	public static final int[] DZ = {0, 0, 0, 0, -1, 1};

	private ShapeDirections() {
	}
}
