package com.lithiumoxide.shape;

/**
 * Caches on {@code BlockBehaviour} whether a block (or its mixins) overrides {@code updateShape}.
 */
public interface BlockShapeFlagAccess {
	byte lithiumoxide$getShapeUpdateFlag();

	void lithiumoxide$setShapeUpdateFlag(byte flag);
}
