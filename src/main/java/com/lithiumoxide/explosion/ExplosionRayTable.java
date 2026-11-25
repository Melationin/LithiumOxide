package com.lithiumoxide.explosion;

/**
 * Precomputed 1352 ray step vectors (dx * 0.3, dy * 0.3, dz * 0.3) matching
 * MC 26.3 ServerExplosion.calculateExplodedPositions() loop order and double arithmetic.
 */
public final class ExplosionRayTable {
	public static final int RAY_COUNT = 1352;
	public static final double[] RAY_STEPS = new double[RAY_COUNT * 3];

	static {
		int idx = 0;
		for (int j = 0; j < 16; j++) {
			for (int k = 0; k < 16; k++) {
				for (int l = 0; l < 16; l++) {
					if (j == 0 || j == 15 || k == 0 || k == 15 || l == 0 || l == 15) {
						double dx = (double) ((float) j / 15.0F * 2.0F - 1.0F);
						double dy = (double) ((float) k / 15.0F * 2.0F - 1.0F);
						double dz = (double) ((float) l / 15.0F * 2.0F - 1.0F);
						double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
						dx /= len;
						dy /= len;
						dz /= len;
						RAY_STEPS[idx] = dx * (double) 0.3F;
						RAY_STEPS[idx + 1] = dy * (double) 0.3F;
						RAY_STEPS[idx + 2] = dz * (double) 0.3F;
						idx += 3;
					}
				}
			}
		}
		if (idx != RAY_COUNT * 3) {
			throw new IllegalStateException("Expected 1352 explosion rays, computed " + (idx / 3));
		}
	}

	private ExplosionRayTable() {
	}
}
