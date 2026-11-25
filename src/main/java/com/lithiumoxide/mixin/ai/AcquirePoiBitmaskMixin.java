package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.AiConfig;
import com.lithiumoxide.ai.PoiBitmaskSearch;
import com.lithiumoxide.ai.PoiRetryEntry;
import com.lithiumoxide.config.LithiumOxideConfig;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.datafixers.util.Pair;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.AcquirePoi;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.level.pathfinder.Path;
import org.apache.commons.lang3.mutable.MutableLong;
import org.spongepowered.asm.mixin.Mixin;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

@Mixin(AcquirePoi.class)
public abstract class AcquirePoiBitmaskMixin {
	@WrapMethod(
			method = "create(Ljava/util/function/Predicate;Lnet/minecraft/world/entity/ai/memory/MemoryModuleType;Lnet/minecraft/world/entity/ai/memory/MemoryModuleType;ZLjava/util/Optional;Ljava/util/function/BiPredicate;)Lnet/minecraft/world/entity/ai/behavior/BehaviorControl;"
	)
	private static BehaviorControl<PathfinderMob> lithiumoxide$wrapCreate(
			Predicate<Holder<PoiType>> poiType,
			MemoryModuleType<GlobalPos> acquiringMemory,
			MemoryModuleType<GlobalPos> existingMemory,
			boolean onlyIfAdult,
			Optional<Byte> entityEvent,
			BiPredicate<net.minecraft.server.level.ServerLevel, BlockPos> validPoi,
			Operation<BehaviorControl<PathfinderMob>> original
	) {
		final BehaviorControl<PathfinderMob> fallback = LithiumOxideConfig.DEBUG_MODE
				? original.call(poiType, acquiringMemory, existingMemory, onlyIfAdult, entityEvent, validPoi)
				: null;
		final MutableLong nextScheduledStart = new MutableLong(0L);
		final Long2ObjectMap<PoiRetryEntry> batchCache = new Long2ObjectOpenHashMap<>();

		final OneShot<PathfinderMob> acquirePoi = BehaviorBuilder.create(instance -> instance
				.group(instance.absent(existingMemory))
				.apply(instance, accessor -> (level, body, timestamp) -> {
					if (!AiConfig.isPoiBitmaskIndexEnabled() && fallback != null) {
						final boolean started = fallback.tryStart(level, body, timestamp);
						if (started) {
							fallback.doStop(level, body, timestamp);
						}
						return started;
					}
					if (onlyIfAdult && body.isBaby()) {
						return false;
					}
					final RandomSource random = level.getRandom();
					if (nextScheduledStart.longValue() == 0L) {
						nextScheduledStart.setValue(level.getGameTime() + random.nextInt(20));
						return false;
					}
					if (level.getGameTime() < nextScheduledStart.longValue()) {
						return false;
					}
					nextScheduledStart.setValue(timestamp + 20L + random.nextInt(20));

					final PoiManager poiManager = level.getPoiManager();
					if (!batchCache.isEmpty()) {
						final ObjectIterator<Long2ObjectMap.Entry<PoiRetryEntry>> it = batchCache.long2ObjectEntrySet().iterator();
						while (it.hasNext()) {
							if (!it.next().getValue().isStillValid(timestamp)) {
								it.remove();
							}
						}
					}

					final Predicate<BlockPos> retryPredicate = candidatePos -> {
						final PoiRetryEntry retry = batchCache.get(candidatePos.asLong());
						if (retry == null) {
							return true;
						}
						if (!retry.shouldRetry(timestamp)) {
							return false;
						}
						retry.markAttempt(timestamp);
						return true;
					};

					final List<Pair<Holder<PoiType>, BlockPos>> closest = PoiBitmaskSearch.findNClosestFirstWithType(
							poiManager,
							poiType,
							retryPredicate,
							body.blockPosition(),
							48,
							PoiManager.Occupancy.HAS_SPACE,
							5
					);

					final Set<Pair<Holder<PoiType>, BlockPos>> pois;
					if (closest.isEmpty()) {
						pois = java.util.Collections.emptySet();
					} else {
						pois = new HashSet<>(closest.size() * 2);
						for (int i = 0, len = closest.size(); i < len; i++) {
							final Pair<Holder<PoiType>, BlockPos> pair = closest.get(i);
							if (validPoi.test(level, pair.getSecond())) {
								pois.add(pair);
							}
						}
					}

					final Path path = AcquirePoi.findPathToPois(body, pois);
					if (path != null && path.canReach()) {
						final BlockPos target = path.getTarget();
						if (PoiBitmaskSearch.takeAtIfPresent(poiManager, poiType, target)) {
							accessor.set(GlobalPos.of(level.dimension(), target));
							if (entityEvent.isPresent()) {
								level.broadcastEntityEvent(body, entityEvent.get());
							}
							batchCache.clear();
							level.debugSynchronizers().updatePoi(target);
						}
					} else {
						for (Pair<Holder<PoiType>, BlockPos> pair : pois) {
							final long posKey = pair.getSecond().asLong();
							if (!batchCache.containsKey(posKey)) {
								batchCache.put(posKey, new PoiRetryEntry(random, timestamp));
							}
						}
					}
					return true;
				}));

		if (existingMemory == acquiringMemory) {
			return acquirePoi;
		}
		return BehaviorBuilder.create(instance -> instance
				.group(instance.absent(acquiringMemory))
				.apply(instance, accessor -> acquirePoi));
	}
}
