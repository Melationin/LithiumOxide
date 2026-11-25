package com.lithiumoxide.ai;

import com.lithiumoxide.push.PushSectionSoA;
import com.lithiumoxide.push.PushableSectionAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.util.Continuation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;

/**
 * Zero-allocation reusable section collector for {@code NearestLivingEntitySensor} that reads
 * {@link PushSectionSoA#livingBits} and contiguous SoA AABB arrays in exact vanilla
 * {@code EntitySectionStorage} and insertion order, falling back to {@code section.getEntities}
 * only when {@code unpushableLivingCount > 0} (e.g. Bat / ArmorStand).
 */
public final class SoaLivingEntityCollector implements AbortableIterationConsumer<EntitySection<Entity>> {
	public static final EntityTypeTest<Entity, LivingEntity> LIVING_ENTITY_TEST =
			EntityTypeTest.forClass(LivingEntity.class);

	private ServerLevel level;
	private AABB bb;
	private double bbMinX;
	private double bbMinY;
	private double bbMinZ;
	private double bbMaxX;
	private double bbMaxY;
	private double bbMaxZ;
	private LivingEntity excluded;
	private ArrayList<LivingEntity> out;
	private boolean collectSummary;
	public byte summary;

	private final AbortableIterationConsumer<LivingEntity> fallbackConsumer = mob -> {
		if (mob != this.excluded && mob.isAlive()) {
			this.out.add(mob);
			if (this.collectSummary) {
				this.summary |= VillagerSensorFlags.summaryFlagForEntity(mob);
			}
		}
		return Continuation.CONTINUE;
	};

	public void prepare(
			ServerLevel level,
			AABB bb,
			LivingEntity excluded,
			ArrayList<LivingEntity> out,
			boolean collectSummary
	) {
		this.level = level;
		this.bb = bb;
		this.bbMinX = bb.minX;
		this.bbMinY = bb.minY;
		this.bbMinZ = bb.minZ;
		this.bbMaxX = bb.maxX;
		this.bbMaxY = bb.maxY;
		this.bbMaxZ = bb.maxZ;
		this.excluded = excluded;
		this.out = out;
		this.collectSummary = collectSummary;
		this.summary = 0;
	}

	public void resetRefs() {
		this.level = null;
		this.bb = null;
		this.excluded = null;
		this.out = null;
	}

	@Override
	public Continuation accept(EntitySection<Entity> section) {
		if (section instanceof PushableSectionAccess pushSec) {
			final PushSectionSoA soa = pushSec.lithiumoxide$getOrCreatePushSoA(this.level);
			if (soa != null && soa.unpushableLivingCount == 0) {
				final int livingCount = soa.livingCount;
				if (livingCount == 0) {
					return Continuation.CONTINUE;
				}

				final int size = soa.size;
				final double[] minXs = soa.minX;
				final double[] minYs = soa.minY;
				final double[] minZs = soa.minZ;
				final double[] maxXs = soa.maxX;
				final double[] maxYs = soa.maxY;
				final double[] maxZs = soa.maxZ;
				final Entity[] entities = soa.entities;

				final double bMinX = this.bbMinX;
				final double bMinY = this.bbMinY;
				final double bMinZ = this.bbMinZ;
				final double bMaxX = this.bbMaxX;
				final double bMaxY = this.bbMaxY;
				final double bMaxZ = this.bbMaxZ;
				final LivingEntity self = this.excluded;
				final ArrayList<LivingEntity> outList = this.out;
				final boolean sumEnabled = this.collectSummary;

				if (livingCount == size) {
					if (sumEnabled) {
						byte sum = this.summary;
						for (int j = 0; j < size; j++) {
							if (minXs[j] < bMaxX && maxXs[j] > bMinX
									&& minYs[j] < bMaxY && maxYs[j] > bMinY
									&& minZs[j] < bMaxZ && maxZs[j] > bMinZ) {
								final LivingEntity mob = (LivingEntity) entities[j];
								if (mob != self && mob.isAlive()) {
									outList.add(mob);
									sum |= VillagerSensorFlags.summaryFlagForEntity(mob);
								}
							}
						}
						this.summary = sum;
					} else {
						for (int j = 0; j < size; j++) {
							if (minXs[j] < bMaxX && maxXs[j] > bMinX
									&& minYs[j] < bMaxY && maxYs[j] > bMinY
									&& minZs[j] < bMaxZ && maxZs[j] > bMinZ) {
								final LivingEntity mob = (LivingEntity) entities[j];
								if (mob != self && mob.isAlive()) {
									outList.add(mob);
								}
							}
						}
					}
				} else {
					final long[] words = soa.livingBits;
					final int wordCount = (size + 63) >>> 6;
					if (sumEnabled) {
						byte sum = this.summary;
						for (int w = 0; w < wordCount; w++) {
							long word = words[w];
							while (word != 0L) {
								final int j = (w << 6) + Long.numberOfTrailingZeros(word);
								word &= word - 1L;
								if (minXs[j] < bMaxX && maxXs[j] > bMinX
										&& minYs[j] < bMaxY && maxYs[j] > bMinY
										&& minZs[j] < bMaxZ && maxZs[j] > bMinZ) {
									final LivingEntity mob = (LivingEntity) entities[j];
									if (mob != self && mob.isAlive()) {
										outList.add(mob);
										sum |= VillagerSensorFlags.summaryFlagForEntity(mob);
									}
								}
							}
						}
						this.summary = sum;
					} else {
						for (int w = 0; w < wordCount; w++) {
							long word = words[w];
							while (word != 0L) {
								final int j = (w << 6) + Long.numberOfTrailingZeros(word);
								word &= word - 1L;
								if (minXs[j] < bMaxX && maxXs[j] > bMinX
										&& minYs[j] < bMaxY && maxYs[j] > bMinY
										&& minZs[j] < bMaxZ && maxZs[j] > bMinZ) {
									final LivingEntity mob = (LivingEntity) entities[j];
									if (mob != self && mob.isAlive()) {
										outList.add(mob);
									}
								}
							}
						}
					}
				}
				return Continuation.CONTINUE;
			}
		}

		section.getEntities(LIVING_ENTITY_TEST, this.bb, this.fallbackConsumer);
		return Continuation.CONTINUE;
	}
}
