package com.lithiumoxide.mixin.entity;

import com.lithiumoxide.entity.VoxelShapeBoxCacheAccess;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.Arrays;

@Mixin(VoxelShape.class)
public abstract class VoxelShapeBoxCacheMixin implements VoxelShapeBoxCacheAccess {
	@Unique
	private static final int MAX_CACHED_MULTI_BOXES = 8;

	@Shadow
	public abstract boolean isEmpty();

	@Shadow
	public abstract void forAllBoxes(net.minecraft.world.phys.shapes.Shapes.DoubleLineConsumer consumer);

	@Unique
	private volatile byte lithiumoxide$boxState = STATE_UNKNOWN;
	@Unique
	private double lithiumoxide$minX;
	@Unique
	private double lithiumoxide$minY;
	@Unique
	private double lithiumoxide$minZ;
	@Unique
	private double lithiumoxide$maxX;
	@Unique
	private double lithiumoxide$maxY;
	@Unique
	private double lithiumoxide$maxZ;
	@Unique
	private double[] lithiumoxide$multiBoxes;

	@Override
	public byte lithiumoxide$ensureBoxCache() {
		final byte state = this.lithiumoxide$boxState;
		if (state != STATE_UNKNOWN) {
			return state;
		}
		return this.lithiumoxide$computeBoxCache();
	}

	@Unique
	private byte lithiumoxide$computeBoxCache() {
		if (this.isEmpty()) {
			this.lithiumoxide$boxState = STATE_EMPTY;
			return STATE_EMPTY;
		}
		final int[] count = new int[1];
		final double[] buf = new double[MAX_CACHED_MULTI_BOXES * 6];
		this.forAllBoxes((x0, y0, z0, x1, y1, z1) -> {
			final int c = count[0];
			if (c < MAX_CACHED_MULTI_BOXES) {
				final int off = c * 6;
				buf[off] = x0;
				buf[off + 1] = y0;
				buf[off + 2] = z0;
				buf[off + 3] = x1;
				buf[off + 4] = y1;
				buf[off + 5] = z1;
			}
			count[0] = c + 1;
		});
		final int n = count[0];
		if (n == 1) {
			this.lithiumoxide$minX = buf[0];
			this.lithiumoxide$minY = buf[1];
			this.lithiumoxide$minZ = buf[2];
			this.lithiumoxide$maxX = buf[3];
			this.lithiumoxide$maxY = buf[4];
			this.lithiumoxide$maxZ = buf[5];
			// Volatile write publishes the 6 doubles before state becomes STATE_SINGLE_BOX
			this.lithiumoxide$boxState = STATE_SINGLE_BOX;
			return STATE_SINGLE_BOX;
		}
		if (n == 0) {
			this.lithiumoxide$boxState = STATE_EMPTY;
			return STATE_EMPTY;
		}
		if (n <= MAX_CACHED_MULTI_BOXES) {
			this.lithiumoxide$multiBoxes = Arrays.copyOf(buf, n * 6);
			// Volatile write publishes the array before state becomes STATE_SMALL_MULTI_BOX
			this.lithiumoxide$boxState = STATE_SMALL_MULTI_BOX;
			return STATE_SMALL_MULTI_BOX;
		}
		this.lithiumoxide$boxState = STATE_LARGE_MULTI_BOX;
		return STATE_LARGE_MULTI_BOX;
	}

	@Override
	public double lithiumoxide$getSingleMinX() {
		return this.lithiumoxide$minX;
	}

	@Override
	public double lithiumoxide$getSingleMinY() {
		return this.lithiumoxide$minY;
	}

	@Override
	public double lithiumoxide$getSingleMinZ() {
		return this.lithiumoxide$minZ;
	}

	@Override
	public double lithiumoxide$getSingleMaxX() {
		return this.lithiumoxide$maxX;
	}

	@Override
	public double lithiumoxide$getSingleMaxY() {
		return this.lithiumoxide$maxY;
	}

	@Override
	public double lithiumoxide$getSingleMaxZ() {
		return this.lithiumoxide$maxZ;
	}

	@Override
	public double[] lithiumoxide$getMultiBoxes() {
		return this.lithiumoxide$multiBoxes;
	}
}
