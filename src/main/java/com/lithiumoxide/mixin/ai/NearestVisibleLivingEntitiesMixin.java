package com.lithiumoxide.mixin.ai;

import com.google.common.collect.Iterables;
import com.lithiumoxide.ai.AiConfig;
import com.lithiumoxide.ai.LazySortedLivingEntityList;
import com.lithiumoxide.ai.NearestVisibleLivingEntitiesAccess;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.objects.Object2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ByteOpenHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities;
import net.minecraft.world.entity.ai.sensing.Sensor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

@Mixin(NearestVisibleLivingEntities.class)
public abstract class NearestVisibleLivingEntitiesMixin implements NearestVisibleLivingEntitiesAccess {
	@Shadow
	@Final
	private List<LivingEntity> nearbyEntities;

	@Shadow
	@Final
	@Mutable
	private Predicate<LivingEntity> lineOfSightTest;

	@Unique
	private static final int LITHIUMOXIDE$BULK_MATCH_THRESHOLD = 32;

	@Unique
	private ServerLevel lithiumoxide$level;
	@Unique
	private LivingEntity lithiumoxide$body;
	@Unique
	private Reference2ByteOpenHashMap<LivingEntity> lithiumoxide$losCache;

	@WrapOperation(
			method = "<init>(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/List;)V",
			at = @At(
					value = "NEW",
					target = "(I)Lit/unimi/dsi/fastutil/objects/Object2BooleanOpenHashMap;"
			)
	)
	private Object2BooleanOpenHashMap<LivingEntity> lithiumoxide$skipEagerLosMap(
			int expected,
			Operation<Object2BooleanOpenHashMap<LivingEntity>> original
	) {
		if (AiConfig.isLazyNearestEntitiesEnabled()) {
			return null;
		}
		return original.call(expected);
	}

	@Inject(
			method = "<init>(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/List;)V",
			at = @At("RETURN")
	)
	private void lithiumoxide$onInit(
			ServerLevel level,
			LivingEntity body,
			List<LivingEntity> nearbyEntities,
			CallbackInfo ci
	) {
		if (AiConfig.isLazyNearestEntitiesEnabled() && level != null && body != null) {
			this.lithiumoxide$level = level;
			this.lithiumoxide$body = body;
			this.lineOfSightTest = this::lithiumoxide$testLineOfSight;
		}
	}

	@Override
	public boolean lithiumoxide$testLineOfSight(LivingEntity target) {
		final ServerLevel level = this.lithiumoxide$level;
		if (level == null) {
			return this.lineOfSightTest.test(target);
		}
		Reference2ByteOpenHashMap<LivingEntity> cache = this.lithiumoxide$losCache;
		if (cache == null) {
			cache = new Reference2ByteOpenHashMap<>(Math.max(4, this.nearbyEntities.size()));
			this.lithiumoxide$losCache = cache;
		} else {
			final byte cached = cache.getByte(target);
			if (cached != 0) {
				return cached == 2;
			}
		}
		final boolean visible = Sensor.isEntityTargetable(level, this.lithiumoxide$body, target);
		cache.put(target, visible ? (byte) 2 : (byte) 1);
		return visible;
	}

	@Override
	public boolean lithiumoxide$testLineOfSightReadOnly(LivingEntity target) {
		final ServerLevel level = this.lithiumoxide$level;
		if (level == null) {
			return this.lineOfSightTest.test(target);
		}
		final Reference2ByteOpenHashMap<LivingEntity> cache = this.lithiumoxide$losCache;
		if (cache != null) {
			final byte cached = cache.getByte(target);
			if (cached != 0) {
				return cached == 2;
			}
		}
		return Sensor.isEntityTargetable(level, this.lithiumoxide$body, target);
	}

	@Inject(
			method = "contains(Ljava/util/function/Predicate;)Z",
			at = @At("HEAD"),
			cancellable = true
	)
	private void lithiumoxide$fastContains(Predicate<LivingEntity> filter, CallbackInfoReturnable<Boolean> cir) {
		if (!AiConfig.isLazyNearestEntitiesEnabled()) {
			return;
		}
		if (this.nearbyEntities instanceof LazySortedLivingEntityList lazy) {
			final List<LivingEntity> raw = lazy.rawBacking();
			for (int i = 0, n = raw.size(); i < n; i++) {
				final LivingEntity e = raw.get(i);
				if (filter.test(e) && this.lithiumoxide$testLineOfSight(e)) {
					cir.setReturnValue(true);
					return;
				}
			}
			cir.setReturnValue(false);
		}
	}

	@Inject(
			method = "findClosest(Ljava/util/function/Predicate;)Ljava/util/Optional;",
			at = @At("HEAD"),
			cancellable = true
	)
	private void lithiumoxide$fastFindClosest(
			Predicate<LivingEntity> filter,
			CallbackInfoReturnable<Optional<LivingEntity>> cir
	) {
		if (!AiConfig.isLazyNearestEntitiesEnabled()) {
			return;
		}
		if (this.nearbyEntities instanceof LazySortedLivingEntityList lazy) {
			cir.setReturnValue(this.lithiumoxide$findClosestLazy(lazy, filter));
		}
	}

	@Unique
	private Optional<LivingEntity> lithiumoxide$findClosestLazy(
			LazySortedLivingEntityList lazy,
			Predicate<LivingEntity> filter
	) {
		final List<LivingEntity> raw = lazy.rawBacking();
		final int n = raw.size();
		if (lazy.isSorted()) {
			return this.lithiumoxide$findClosestSorted(raw, n, filter);
		}
		LivingEntity first = null;
		ArrayList<LivingEntity> matches = null;
		for (int i = 0; i < n; i++) {
			final LivingEntity e = raw.get(i);
			if (filter.test(e)) {
				if (first == null) {
					first = e;
				} else {
					matches = lithiumoxide$appendMatch(matches, first, e);
				}
			}
		}
		if (first == null) {
			return Optional.empty();
		}
		if (matches == null) {
			return this.lithiumoxide$testLineOfSight(first) ? Optional.of(first) : Optional.empty();
		}
		return this.lithiumoxide$pickClosestMatch(matches, lazy.origin());
	}

	@Unique
	private Optional<LivingEntity> lithiumoxide$findClosestSorted(
			List<LivingEntity> raw,
			int n,
			Predicate<LivingEntity> filter
	) {
		for (int i = 0; i < n; i++) {
			final LivingEntity e = raw.get(i);
			if (filter.test(e) && this.lithiumoxide$testLineOfSight(e)) {
				return Optional.of(e);
			}
		}
		return Optional.empty();
	}

	@Unique
	private static ArrayList<LivingEntity> lithiumoxide$appendMatch(
			ArrayList<LivingEntity> matches,
			LivingEntity first,
			LivingEntity next
	) {
		if (matches == null) {
			matches = new ArrayList<>(8);
			matches.add(first);
		}
		matches.add(next);
		return matches;
	}

	@Unique
	private Optional<LivingEntity> lithiumoxide$pickClosestMatch(
			ArrayList<LivingEntity> matches,
			LivingEntity origin
	) {
		if (matches.size() == 2) {
			final LivingEntity a = matches.get(0);
			final LivingEntity b = matches.get(1);
			final LivingEntity closer;
			final LivingEntity farther;
			if (Double.compare(
					LazySortedLivingEntityList.distSq(origin, a),
					LazySortedLivingEntityList.distSq(origin, b)
			) <= 0) {
				closer = a;
				farther = b;
			} else {
				closer = b;
				farther = a;
			}
			if (this.lithiumoxide$testLineOfSight(closer)) {
				return Optional.of(closer);
			}
			if (this.lithiumoxide$testLineOfSight(farther)) {
				return Optional.of(farther);
			}
			return Optional.empty();
		}
		LazySortedLivingEntityList.sortByDistance(matches, origin);
		for (int i = 0, m = matches.size(); i < m; i++) {
			final LivingEntity e = matches.get(i);
			if (this.lithiumoxide$testLineOfSight(e)) {
				return Optional.of(e);
			}
		}
		return Optional.empty();
	}

	@Inject(
			method = "findAll(Ljava/util/function/Predicate;)Ljava/lang/Iterable;",
			at = @At("HEAD"),
			cancellable = true
	)
	private void lithiumoxide$fastFindAll(
			Predicate<LivingEntity> filter,
			CallbackInfoReturnable<Iterable<LivingEntity>> cir
	) {
		if (!AiConfig.isLazyNearestEntitiesEnabled()) {
			return;
		}
		if (this.nearbyEntities instanceof LazySortedLivingEntityList lazy) {
			if (!lazy.isSorted()) {
				cir.setReturnValue(this.lithiumoxide$findAllUnsorted(lazy, filter));
			} else {
				cir.setReturnValue(Iterables.filter(
						lazy.rawBacking(),
						entity -> filter.test(entity) && this.lithiumoxide$testLineOfSight(entity)
				));
			}
		}
	}

	@Unique
	private Iterable<LivingEntity> lithiumoxide$findAllUnsorted(
			LazySortedLivingEntityList lazy,
			Predicate<LivingEntity> filter
	) {
		final List<LivingEntity> raw = lazy.rawBacking();
		LivingEntity first = null;
		ArrayList<LivingEntity> matches = null;
		for (int i = 0, n = raw.size(); i < n; i++) {
			final LivingEntity e = raw.get(i);
			if (filter.test(e)) {
				if (first == null) {
					first = e;
				} else {
					matches = lithiumoxide$appendMatch(matches, first, e);
					if (matches.size() > LITHIUMOXIDE$BULK_MATCH_THRESHOLD) {
						lazy.ensureSorted();
						return Iterables.filter(
								raw,
								entity -> filter.test(entity) && this.lithiumoxide$testLineOfSight(entity)
						);
					}
				}
			}
		}
		if (first == null) {
			return Collections.emptyList();
		}
		if (matches == null) {
			return Iterables.filter(Collections.singletonList(first), this::lithiumoxide$testLineOfSight);
		}
		LazySortedLivingEntityList.sortByDistance(matches, lazy.origin());
		return Iterables.filter(matches, this::lithiumoxide$testLineOfSight);
	}

	@Inject(
			method = "find(Ljava/util/function/Predicate;)Ljava/util/stream/Stream;",
			at = @At("HEAD"),
			cancellable = true
	)
	private void lithiumoxide$fastFind(
			Predicate<LivingEntity> filter,
			CallbackInfoReturnable<Stream<LivingEntity>> cir
	) {
		if (!AiConfig.isLazyNearestEntitiesEnabled()) {
			return;
		}
		if (this.nearbyEntities instanceof LazySortedLivingEntityList lazy) {
			if (!lazy.isSorted()) {
				cir.setReturnValue(this.lithiumoxide$findStreamUnsorted(lazy, filter));
			} else {
				cir.setReturnValue(lazy.rawBacking().stream()
						.filter(entity -> filter.test(entity) && this.lithiumoxide$testLineOfSight(entity)));
			}
		}
	}

	@Unique
	private Stream<LivingEntity> lithiumoxide$findStreamUnsorted(
			LazySortedLivingEntityList lazy,
			Predicate<LivingEntity> filter
	) {
		final List<LivingEntity> raw = lazy.rawBacking();
		LivingEntity first = null;
		ArrayList<LivingEntity> matches = null;
		for (int i = 0, n = raw.size(); i < n; i++) {
			final LivingEntity e = raw.get(i);
			if (filter.test(e)) {
				if (first == null) {
					first = e;
				} else {
					matches = lithiumoxide$appendMatch(matches, first, e);
					if (matches.size() > LITHIUMOXIDE$BULK_MATCH_THRESHOLD) {
						lazy.ensureSorted();
						return raw.stream()
								.filter(entity -> filter.test(entity) && this.lithiumoxide$testLineOfSight(entity));
					}
				}
			}
		}
		if (first == null) {
			return Stream.empty();
		}
		if (matches == null) {
			return Stream.of(first).filter(this::lithiumoxide$testLineOfSight);
		}
		LazySortedLivingEntityList.sortByDistance(matches, lazy.origin());
		return matches.stream().filter(this::lithiumoxide$testLineOfSight);
	}

	@Override
	public boolean lithiumoxide$isEmpty() {
		return this.nearbyEntities.isEmpty();
	}

	@Override
	public boolean lithiumoxide$hasSensorSummary() {
		return this.nearbyEntities instanceof LazySortedLivingEntityList lazy && lazy.hasSensorSummary();
	}

	@Override
	public boolean lithiumoxide$hasBabyVillager() {
		return this.nearbyEntities instanceof LazySortedLivingEntityList lazy && lazy.hasBabyVillager();
	}

	@Override
	public boolean lithiumoxide$hasVillagerHostile() {
		return this.nearbyEntities instanceof LazySortedLivingEntityList lazy && lazy.hasVillagerHostile();
	}
}
