package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.PoiBitmaskSearch;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

@Mixin(value = PoiManager.class, priority = 1500)
public abstract class PoiManagerBitmaskMixin {
	@Unique
	private PoiBitmaskSearch lithiumoxide$query(Predicate<Holder<PoiType>> type, PoiManager.Occupancy occupancy) {
		return new PoiBitmaskSearch((PoiManager) (Object) this, type, occupancy);
	}

	@WrapMethod(method = "getInChunk")
	private Stream<PoiRecord> lithiumoxide$inChunk(Predicate<Holder<PoiType>> type, ChunkPos chunk,
			PoiManager.Occupancy occupancy, Operation<Stream<PoiRecord>> original) {
		return lithiumoxide$query(type, occupancy).inChunk(chunk);
	}

	@WrapMethod(method = "getInSquare")
	private Stream<PoiRecord> lithiumoxide$inSquare(Predicate<Holder<PoiType>> type, BlockPos center,
			int radius, PoiManager.Occupancy occupancy, Operation<Stream<PoiRecord>> original) {
		return lithiumoxide$query(type, occupancy).inSquare(center, radius);
	}

	// Lithium replaces getInRange and bypasses getInSquare. Route it through the same lazy scan.
	@WrapMethod(method = "getInRange")
	private Stream<PoiRecord> lithiumoxide$inRange(Predicate<Holder<PoiType>> type, BlockPos center,
			int radius, PoiManager.Occupancy occupancy, Operation<Stream<PoiRecord>> original) {
		long radiusSq = (long) radius * radius;
		return lithiumoxide$query(type, occupancy).inSquare(center, radius)
				.filter(record -> record.getPos().distSqr(center) <= radiusSq);
	}

	@WrapMethod(method = "find")
	private Optional<BlockPos> lithiumoxide$wrapFind(
			Predicate<Holder<PoiType>> typePred,
			Predicate<BlockPos> posPred,
			BlockPos center,
			int radius,
			PoiManager.Occupancy occupancy,
			Operation<Optional<BlockPos>> original
	) {
		return lithiumoxide$query(typePred, occupancy).find(posPred, center, radius);
	}

	@WrapMethod(
			method = "findClosest(Ljava/util/function/Predicate;Lnet/minecraft/core/BlockPos;ILnet/minecraft/world/entity/ai/village/poi/PoiManager$Occupancy;)Ljava/util/Optional;"
	)
	private Optional<BlockPos> lithiumoxide$wrapFindClosest4(
			Predicate<Holder<PoiType>> typePred,
			BlockPos center,
			int radius,
			PoiManager.Occupancy occupancy,
			Operation<Optional<BlockPos>> original
	) {
		return lithiumoxide$query(typePred, occupancy).closest(null, center, radius).map(PoiRecord::getPos);
	}

	@WrapMethod(
			method = "findClosest(Ljava/util/function/Predicate;Ljava/util/function/Predicate;Lnet/minecraft/core/BlockPos;ILnet/minecraft/world/entity/ai/village/poi/PoiManager$Occupancy;)Ljava/util/Optional;"
	)
	private Optional<BlockPos> lithiumoxide$wrapFindClosest5(
			Predicate<Holder<PoiType>> typePred,
			Predicate<BlockPos> posPred,
			BlockPos center,
			int radius,
			PoiManager.Occupancy occupancy,
			Operation<Optional<BlockPos>> original
	) {
		return lithiumoxide$query(typePred, occupancy).closest(posPred, center, radius).map(PoiRecord::getPos);
	}

	@WrapMethod(method = "findClosestWithType")
	private Optional<Pair<Holder<PoiType>, BlockPos>> lithiumoxide$wrapFindClosestWithType(
			Predicate<Holder<PoiType>> typePred,
			BlockPos center,
			int radius,
			PoiManager.Occupancy occupancy,
			Operation<Optional<Pair<Holder<PoiType>, BlockPos>>> original
	) {
		return lithiumoxide$query(typePred, occupancy).closest(null, center, radius)
				.map(record -> Pair.of(record.getPoiType(), record.getPos()));
	}

	@WrapMethod(method = "findAllClosestFirstWithType")
	private Stream<Pair<Holder<PoiType>, BlockPos>> lithiumoxide$wrapFindAllClosestFirstWithType(
			Predicate<Holder<PoiType>> typePred,
			Predicate<BlockPos> posPred,
			BlockPos center,
			int radius,
			PoiManager.Occupancy occupancy,
			Operation<Stream<Pair<Holder<PoiType>, BlockPos>>> original
	) {
		return lithiumoxide$query(typePred, occupancy).closestFirst(posPred, center, radius, Integer.MAX_VALUE).stream();
	}

	@WrapMethod(method = "getCountInRange")
	private long lithiumoxide$wrapGetCountInRange(
			Predicate<Holder<PoiType>> typePred,
			BlockPos center,
			int radius,
			PoiManager.Occupancy occupancy,
			Operation<Long> original
	) {
		return lithiumoxide$query(typePred, occupancy).count(center, radius);
	}

	@WrapMethod(method = "getRandom")
	private Optional<BlockPos> lithiumoxide$wrapGetRandom(
			Predicate<Holder<PoiType>> typePred,
			Predicate<BlockPos> posPred,
			PoiManager.Occupancy occupancy,
			BlockPos center,
			int radius,
			RandomSource random,
			Operation<Optional<BlockPos>> original
	) {
		return lithiumoxide$query(typePred, occupancy).random(posPred, center, radius, random);
	}
}
