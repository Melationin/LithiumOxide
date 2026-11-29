package com.lithiumoxide.explosion;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EntityBasedExplosionDamageCalculator;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Thread-local block lookup & resistance cache for ServerExplosion.calculateExplodedPositions(),
 * driven by the precomputed 1352-ray step table in {@link ExplosionRayTable}.
 */
public final class ExplosionRayCache {
	private static final int CACHE_BITS = 11;
	private static final int CACHE_SIZE = 1 << CACHE_BITS; // 2048 slots
	private static final int CACHE_MASK = CACHE_SIZE - 1;
	private static final float STEP_DECAY = 0.22500001F;
	private static final BlockState AIR_STATE = Blocks.AIR.defaultBlockState();

	private static final ThreadLocal<ExplosionRayCache> CACHE_TL = ThreadLocal.withInitial(ExplosionRayCache::new);

	private final long[] tags = new long[CACHE_SIZE];
	private final BlockState[] states = new BlockState[CACHE_SIZE];
	private final float[] resistanceDrops = new float[CACHE_SIZE];
	private final LongOpenHashSet toBlow = new LongOpenHashSet(512);
	private final BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();

	private int prevChunkX = Integer.MIN_VALUE;
	private int prevChunkZ = Integer.MIN_VALUE;
	private LevelChunk prevChunk;
	private long prevSectionKey = Long.MIN_VALUE;
	private LevelChunkSection prevSection;

	private ExplosionRayCache() {
		Arrays.fill(this.tags, Long.MIN_VALUE);
	}

	public static List<BlockPos> calculateExplodedPositions(
			ServerExplosion explosion,
			ServerLevel level,
			Vec3 center,
			float radius,
			boolean fire,
			ExplosionDamageCalculator damageCalculator
	) {
		return CACHE_TL.get().compute(explosion, level, center, radius, fire, damageCalculator);
	}

	private List<BlockPos> compute(
			ServerExplosion explosion,
			ServerLevel level,
			Vec3 center,
			float radius,
			boolean fire,
			ExplosionDamageCalculator damageCalculator
	) {
		Arrays.fill(this.tags, Long.MIN_VALUE);
		this.toBlow.clear();
		this.prevChunkX = Integer.MIN_VALUE;
		this.prevChunkZ = Integer.MIN_VALUE;
		this.prevChunk = null;
		this.prevSectionKey = Long.MIN_VALUE;
		this.prevSection = null;

		final int minY = level.getMinY();
		final int maxY = level.getMaxY();
		final boolean isDebug = level.isDebug();
		final RandomSource random = level.getRandom();
		final double centerX = center.x;
		final double centerY = center.y;
		final double centerZ = center.z;

		final Class<?> calcClass = damageCalculator.getClass();
		final boolean isBaseCalc = calcClass == ExplosionDamageCalculator.class;
		final boolean isStandardCalc = isBaseCalc || calcClass == EntityBasedExplosionDamageCalculator.class;
		final boolean skipAir = !fire;

		final BlockPos.MutableBlockPos mpos = this.mutablePos;

		// If the block at the explosion center absorbs even the strongest ray
		// (radius * (0.7F + 1.0F * 0.6F)), every ray dies inside that first cell and the
		// result set is always empty, so the 1352-ray surface loop can be skipped entirely.
		final float maxIntensity = radius * 1.3F;
		final int centerBx = Mth.floor(centerX);
		final int centerBy = Mth.floor(centerY);
		final int centerBz = Mth.floor(centerZ);
		final BlockState centerState = this.getBlockStateFast(level, isDebug, centerBx, centerBy, centerBz);
		final float centerDrop;
		if (isStandardCalc && centerState.isAir()) {
			centerDrop = 0.0F;
		} else {
			mpos.set(centerBx, centerBy, centerBz);
			final Optional<Float> centerResistance = damageCalculator.getBlockExplosionResistance(
					explosion, level, mpos, centerState, centerState.getFluidState());
			centerDrop = centerResistance.isPresent() ? (centerResistance.get() + 0.3F) * 0.3F : 0.0F;
		}
		if (centerDrop >= maxIntensity) {
			return new ObjectArrayList<>();
		}

		final double[] raySteps = ExplosionRayTable.RAY_STEPS;
		final int rayLen = ExplosionRayTable.RAY_COUNT * 3;

		for (int r = 0; r < rayLen; r += 3) {
			final double stepX = raySteps[r];
			final double stepY = raySteps[r + 1];
			final double stepZ = raySteps[r + 2];

			float intensity = radius * (0.7F + random.nextFloat() * 0.6F);
			double x = centerX;
			double y = centerY;
			double z = centerZ;

			int prevBx = Integer.MIN_VALUE;
			int prevBy = Integer.MIN_VALUE;
			int prevBz = Integer.MIN_VALUE;
			long prevPosLong = 0L;
			BlockState prevState = AIR_STATE;
			float prevDrop = 0.0F;

			while (intensity > 0.0F) {
				final int bx = Mth.floor(x);
				final int by = Mth.floor(y);
				final int bz = Mth.floor(z);

				final long posLong;
				final BlockState state;
				final float drop;

				if (bx == prevBx && by == prevBy && bz == prevBz) {
					posLong = prevPosLong;
					state = prevState;
					drop = prevDrop;
				} else {
					if (by < minY || by > maxY || bx < -30000000 || bz < -30000000 || bx >= 30000000 || bz >= 30000000) {
						break;
					}

					posLong = BlockPos.asLong(bx, by, bz);
					final int slot = (int) HashCommon.mix(posLong) & CACHE_MASK;
					if (this.tags[slot] == posLong) {
						state = this.states[slot];
						drop = this.resistanceDrops[slot];
					} else {
						state = this.getBlockStateFast(level, isDebug, bx, by, bz);
						if (isStandardCalc && state.isAir()) {
							drop = 0.0F;
						} else {
							mpos.set(bx, by, bz);
							final FluidState fluid = state.getFluidState();
							final Optional<Float> res = damageCalculator.getBlockExplosionResistance(explosion, level, mpos, state, fluid);
							drop = res.isPresent() ? (res.get() + 0.3F) * 0.3F : 0.0F;
						}
						this.tags[slot] = posLong;
						this.states[slot] = state;
						this.resistanceDrops[slot] = drop;
					}

					prevBx = bx;
					prevBy = by;
					prevBz = bz;
					prevPosLong = posLong;
					prevState = state;
					prevDrop = drop;
				}

				intensity -= drop;

				if (intensity > 0.0F && !(skipAir && state.isAir())) {
					if (isBaseCalc || damageCalculator.shouldBlockExplode(explosion, level, mpos.set(bx, by, bz), state, intensity)) {
						this.toBlow.add(posLong);
					}
				}

				x += stepX;
				y += stepY;
				z += stepZ;
				intensity -= STEP_DECAY;
			}
		}

		final int count = this.toBlow.size();
		final ObjectArrayList<BlockPos> result = new ObjectArrayList<>(count);
		final LongIterator it = this.toBlow.iterator();
		while (it.hasNext()) {
			result.add(BlockPos.of(it.nextLong()));
		}

		if (count > 8192) {
			this.toBlow.trim(1024);
		} else {
			this.toBlow.clear();
		}
		this.prevChunk = null;
		this.prevSection = null;
		return result;
	}

	private BlockState getBlockStateFast(ServerLevel level, boolean isDebug, int x, int y, int z) {
		if (isDebug) {
			return level.getBlockState(this.mutablePos.set(x, y, z));
		}
		final int cx = x >> 4;
		final int cz = z >> 4;
		if (!ChunkPos.isValid(cx, cz)) {
			return Blocks.VOID_AIR.defaultBlockState();
		}
		final long sectionKey = SectionPos.asLong(cx, y >> 4, cz);
		if (sectionKey == this.prevSectionKey) {
			final LevelChunkSection sec = this.prevSection;
			if (sec != null) {
				return sec.hasOnlyAir() ? AIR_STATE : sec.getBlockState(x & 15, y & 15, z & 15);
			}
		}

		LevelChunk chunk = this.prevChunk;
		if (chunk == null || cx != this.prevChunkX || cz != this.prevChunkZ) {
			chunk = level.getChunk(cx, cz);
			this.prevChunk = chunk;
			this.prevChunkX = cx;
			this.prevChunkZ = cz;
		}
		if (chunk.isEmpty()) {
			return Blocks.VOID_AIR.defaultBlockState();
		}
		final LevelChunkSection[] sections = chunk.getSections();
		final int sectionIndex = level.getSectionIndex(y);
		if (sectionIndex < 0 || sectionIndex >= sections.length) {
			return Blocks.VOID_AIR.defaultBlockState();
		}
		final LevelChunkSection section = sections[sectionIndex];
		if (section == null) {
			return AIR_STATE;
		}
		this.prevSectionKey = sectionKey;
		this.prevSection = section;
		return section.hasOnlyAir() ? AIR_STATE : section.getBlockState(x & 15, y & 15, z & 15);
	}
}
