package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.AiConfig;
import com.lithiumoxide.ai.LazySortedLivingEntityList;
import com.lithiumoxide.ai.NearestVisibleLivingEntitiesAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities;
import net.minecraft.world.entity.ai.sensing.PiglinSpecificSensor;
import net.minecraft.world.entity.ai.sensing.Sensor;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Mixin(PiglinSpecificSensor.class)
public abstract class PiglinSpecificSensorMixin {
	@Unique
	private ArrayList<AbstractPiglin> lithiumoxide$reusableVisibleAdults;
	@Unique
	private ArrayList<AbstractPiglin> lithiumoxide$reusableNearbyAdults;
	@Unique
	private int lithiumoxide$visiblePeak;
	@Unique
	private int lithiumoxide$visibleSmallStreak;
	@Unique
	private int lithiumoxide$nearbyPeak;
	@Unique
	private int lithiumoxide$nearbySmallStreak;

	/**
	 * Runs right after {@code NEAREST_REPELLENT} is set so Lithium's {@code @WrapOperation}
	 * on {@code findNearestRepellent} inside {@code doTick} remains intact.
	 */
	@Inject(
			method = "doTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;)V",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/world/entity/ai/Brain;setMemory(Lnet/minecraft/world/entity/ai/memory/MemoryModuleType;Ljava/util/Optional;)V",
					ordinal = 0,
					shift = At.Shift.AFTER
			),
			cancellable = true
	)
	private void lithiumoxide$fastDoTick(ServerLevel level, LivingEntity body, CallbackInfo ci) {
		if (!AiConfig.isFastPiglinSensorEnabled()) {
			return;
		}
		final Brain<?> brain = body.getBrain();
		final Optional<NearestVisibleLivingEntities> visibleOpt =
				brain.getMemoryInternal(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES);
		final Optional<List<LivingEntity>> nearbyOpt =
				brain.getMemoryInternal(MemoryModuleType.NEAREST_LIVING_ENTITIES);
		final NearestVisibleLivingEntities visible =
				(visibleOpt != null && visibleOpt.isPresent()) ? visibleOpt.get() : NearestVisibleLivingEntities.empty();
		final List<LivingEntity> nearby =
				(nearbyOpt != null && nearbyOpt.isPresent()) ? nearbyOpt.get() : List.of();

		if ((visible == NearestVisibleLivingEntities.empty() && !nearby.isEmpty())
				|| (visible != NearestVisibleLivingEntities.empty() && visible.nearbyEntities() != nearby)) {
			return;
		}

		final List<LivingEntity> raw;
		if (nearby instanceof LazySortedLivingEntityList lazy) {
			lazy.ensureSorted();
			raw = lazy.rawBacking();
		} else {
			raw = nearby;
		}

		ArrayList<AbstractPiglin> visibleAdults = this.lithiumoxide$reusableVisibleAdults;
		if (visibleAdults == null) {
			visibleAdults = new ArrayList<>(16);
			this.lithiumoxide$reusableVisibleAdults = visibleAdults;
		} else {
			visibleAdults.clear();
		}

		ArrayList<AbstractPiglin> nearbyAdults = this.lithiumoxide$reusableNearbyAdults;
		if (nearbyAdults == null) {
			nearbyAdults = new ArrayList<>(16);
			this.lithiumoxide$reusableNearbyAdults = nearbyAdults;
		} else {
			nearbyAdults.clear();
		}

		Mob nemesis = null;
		Hoglin huntableHoglin = null;
		Hoglin babyHoglin = null;
		LivingEntity zombified = null;
		Player playerNotWearingGold = null;
		Player playerHoldingWantedItem = null;
		int visibleAdultHoglinCount = 0;

		final NearestVisibleLivingEntitiesAccess visibleAccess =
				visible instanceof NearestVisibleLivingEntitiesAccess acc ? acc : null;

		for (int i = 0, n = raw.size(); i < n; i++) {
			final LivingEntity entity = raw.get(i);
			if (entity instanceof Piglin piglin) {
				if (!piglin.isBaby()) {
					nearbyAdults.add(piglin);
					if (isVisible(level, body, visibleAccess, visible, entity)) {
						visibleAdults.add(piglin);
					}
				}
			} else if (entity instanceof PiglinBrute brute) {
				nearbyAdults.add(brute);
				if (isVisible(level, body, visibleAccess, visible, entity)) {
					visibleAdults.add(brute);
				}
			} else if (entity instanceof Hoglin hoglin) {
				final boolean baby = hoglin.isBaby();
				if (baby) {
					if (babyHoglin == null && isVisible(level, body, visibleAccess, visible, entity)) {
						babyHoglin = hoglin;
					}
				} else if (hoglin.isAdult() && isVisible(level, body, visibleAccess, visible, entity)) {
					visibleAdultHoglinCount++;
					if (huntableHoglin == null && hoglin.canBeHunted()) {
						huntableHoglin = hoglin;
					}
				}
			} else if (entity instanceof Player player) {
				if ((playerNotWearingGold == null || playerHoldingWantedItem == null)
						&& isVisible(level, body, visibleAccess, visible, entity)) {
					if (playerNotWearingGold == null
							&& !PiglinAi.isWearingSafeArmor(player)
							&& body.canAttack(player)) {
						playerNotWearingGold = player;
					}
					if (playerHoldingWantedItem == null
							&& !player.isSpectator()
							&& PiglinAi.isPlayerHoldingLovedItem(player)) {
						playerHoldingWantedItem = player;
					}
				}
			} else {
				if (entity instanceof AbstractPiglin other && other.isAdult()) {
					nearbyAdults.add(other);
				}
				if (nemesis == null && (entity instanceof WitherSkeleton || entity instanceof WitherBoss)) {
					if (isVisible(level, body, visibleAccess, visible, entity)) {
						nemesis = (Mob) entity;
					}
				} else if (zombified == null && PiglinAi.isZombified(entity)) {
					if (isVisible(level, body, visibleAccess, visible, entity)) {
						zombified = entity;
					}
				}
			}
		}

		visibleAdults = maybeShrinkVisible(visibleAdults);
		nearbyAdults = maybeShrinkNearby(nearbyAdults);

		brain.setMemory(MemoryModuleType.NEAREST_VISIBLE_NEMESIS, nemesis);
		brain.setMemory(MemoryModuleType.NEAREST_VISIBLE_HUNTABLE_HOGLIN, huntableHoglin);
		brain.setMemory(MemoryModuleType.NEAREST_VISIBLE_BABY_HOGLIN, babyHoglin);
		brain.setMemory(MemoryModuleType.NEAREST_VISIBLE_ZOMBIFIED, zombified);
		brain.setMemory(MemoryModuleType.NEAREST_TARGETABLE_PLAYER_NOT_WEARING_GOLD, playerNotWearingGold);
		brain.setMemory(MemoryModuleType.NEAREST_PLAYER_HOLDING_WANTED_ITEM, playerHoldingWantedItem);
		brain.setMemory(MemoryModuleType.NEARBY_ADULT_PIGLINS, nearbyAdults);
		brain.setMemory(MemoryModuleType.NEAREST_VISIBLE_ADULT_PIGLINS, visibleAdults);
		brain.setMemory(MemoryModuleType.VISIBLE_ADULT_PIGLIN_COUNT, visibleAdults.size());
		brain.setMemory(MemoryModuleType.VISIBLE_ADULT_HOGLIN_COUNT, visibleAdultHoglinCount);
		ci.cancel();
	}

	@Unique
	private static boolean isVisible(
			ServerLevel level,
			LivingEntity body,
			NearestVisibleLivingEntitiesAccess visibleAccess,
			NearestVisibleLivingEntities visible,
			LivingEntity target
	) {
		if (visibleAccess != null) {
			return visibleAccess.lithiumoxide$testLineOfSightReadOnly(target);
		}
		return Sensor.isEntityTargetable(level, body, target);
	}

	@Unique
	private ArrayList<AbstractPiglin> maybeShrinkVisible(ArrayList<AbstractPiglin> list) {
		final int size = list.size();
		if (size <= 16 && this.lithiumoxide$visiblePeak > 64) {
			if (++this.lithiumoxide$visibleSmallStreak >= 8) {
				final ArrayList<AbstractPiglin> shrunk = new ArrayList<>(16);
				if (size > 0) {
					shrunk.addAll(list);
				}
				this.lithiumoxide$reusableVisibleAdults = shrunk;
				this.lithiumoxide$visiblePeak = size;
				this.lithiumoxide$visibleSmallStreak = 0;
				return shrunk;
			}
		} else {
			this.lithiumoxide$visibleSmallStreak = 0;
			if (size > this.lithiumoxide$visiblePeak) {
				this.lithiumoxide$visiblePeak = size;
			}
		}
		return list;
	}

	@Unique
	private ArrayList<AbstractPiglin> maybeShrinkNearby(ArrayList<AbstractPiglin> list) {
		final int size = list.size();
		if (size <= 16 && this.lithiumoxide$nearbyPeak > 64) {
			if (++this.lithiumoxide$nearbySmallStreak >= 8) {
				final ArrayList<AbstractPiglin> shrunk = new ArrayList<>(16);
				if (size > 0) {
					shrunk.addAll(list);
				}
				this.lithiumoxide$reusableNearbyAdults = shrunk;
				this.lithiumoxide$nearbyPeak = size;
				this.lithiumoxide$nearbySmallStreak = 0;
				return shrunk;
			}
		} else {
			this.lithiumoxide$nearbySmallStreak = 0;
			if (size > this.lithiumoxide$nearbyPeak) {
				this.lithiumoxide$nearbyPeak = size;
			}
		}
		return list;
	}
}
