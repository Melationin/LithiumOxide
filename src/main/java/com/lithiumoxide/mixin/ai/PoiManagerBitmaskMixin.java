package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.AiConfig;
import com.lithiumoxide.ai.PoiBitmaskSearch;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import org.spongepowered.asm.mixin.Mixin;

import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

@Mixin(value = PoiManager.class, priority = 1500)
public abstract class PoiManagerBitmaskMixin {
	@WrapMethod(
			method = "find(Ljava/util/function/Predicate;Ljava/util/function/Predicate;Lnet/minecraft/core/BlockPos;ILnet/minecraft/world/entity/ai/village/poi/PoiManager$Occupancy;)Ljava/util/Optional;"
	)
	private Optional<BlockPos> lithiumoxide$wrapFind(
			Predicate<Holder<PoiType>> typePred,
			Predicate<BlockPos> posPred,
			BlockPos center,
			int radius,
			PoiManager.Occupancy occupancy,
			Operation<Optional<BlockPos>> original
	) {
		if (!AiConfig.isPoiBitmaskIndexEnabled()) {
			return original.call(typePred, posPred, center, radius, occupancy);
		}
		return PoiBitmaskSearch.find((PoiManager) (Object) this, typePred, posPred, center, radius, occupancy);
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
		if (!AiConfig.isPoiBitmaskIndexEnabled()) {
			return original.call(typePred, center, radius, occupancy);
		}
		return PoiBitmaskSearch.findClosest((PoiManager) (Object) this, typePred, null, center, radius, occupancy);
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
		if (!AiConfig.isPoiBitmaskIndexEnabled()) {
			return original.call(typePred, posPred, center, radius, occupancy);
		}
		return PoiBitmaskSearch.findClosest((PoiManager) (Object) this, typePred, posPred, center, radius, occupancy);
	}

	@WrapMethod(
			method = "findClosestWithType(Ljava/util/function/Predicate;Lnet/minecraft/core/BlockPos;ILnet/minecraft/world/entity/ai/village/poi/PoiManager$Occupancy;)Ljava/util/Optional;"
	)
	private Optional<Pair<Holder<PoiType>, BlockPos>> lithiumoxide$wrapFindClosestWithType(
			Predicate<Holder<PoiType>> typePred,
			BlockPos center,
			int radius,
			PoiManager.Occupancy occupancy,
			Operation<Optional<Pair<Holder<PoiType>, BlockPos>>> original
	) {
		if (!AiConfig.isPoiBitmaskIndexEnabled()) {
			return original.call(typePred, center, radius, occupancy);
		}
		return PoiBitmaskSearch.findClosestWithType((PoiManager) (Object) this, typePred, center, radius, occupancy);
	}

	@WrapMethod(
			method = "findAllClosestFirstWithType(Ljava/util/function/Predicate;Ljava/util/function/Predicate;Lnet/minecraft/core/BlockPos;ILnet/minecraft/world/entity/ai/village/poi/PoiManager$Occupancy;)Ljava/util/stream/Stream;"
	)
	private Stream<Pair<Holder<PoiType>, BlockPos>> lithiumoxide$wrapFindAllClosestFirstWithType(
			Predicate<Holder<PoiType>> typePred,
			Predicate<BlockPos> posPred,
			BlockPos center,
			int radius,
			PoiManager.Occupancy occupancy,
			Operation<Stream<Pair<Holder<PoiType>, BlockPos>>> original
	) {
		if (!AiConfig.isPoiBitmaskIndexEnabled()) {
			return original.call(typePred, posPred, center, radius, occupancy);
		}
		return PoiBitmaskSearch.findNClosestFirstWithType(
				(PoiManager) (Object) this,
				typePred,
				posPred,
				center,
				radius,
				occupancy,
				Integer.MAX_VALUE
		).stream();
	}

	@WrapMethod(
			method = "getCountInRange(Ljava/util/function/Predicate;Lnet/minecraft/core/BlockPos;ILnet/minecraft/world/entity/ai/village/poi/PoiManager$Occupancy;)J"
	)
	private long lithiumoxide$wrapGetCountInRange(
			Predicate<Holder<PoiType>> typePred,
			BlockPos center,
			int radius,
			PoiManager.Occupancy occupancy,
			Operation<Long> original
	) {
		if (!AiConfig.isPoiBitmaskIndexEnabled()) {
			return original.call(typePred, center, radius, occupancy);
		}
		return PoiBitmaskSearch.getCountInRange((PoiManager) (Object) this, typePred, center, radius, occupancy);
	}

	@WrapMethod(
			method = "getRandom(Ljava/util/function/Predicate;Ljava/util/function/Predicate;Lnet/minecraft/world/entity/ai/village/poi/PoiManager$Occupancy;Lnet/minecraft/core/BlockPos;ILnet/minecraft/util/RandomSource;)Ljava/util/Optional;"
	)
	private Optional<BlockPos> lithiumoxide$wrapGetRandom(
			Predicate<Holder<PoiType>> typePred,
			Predicate<BlockPos> posPred,
			PoiManager.Occupancy occupancy,
			BlockPos center,
			int radius,
			RandomSource random,
			Operation<Optional<BlockPos>> original
	) {
		if (!AiConfig.isPoiBitmaskIndexEnabled()) {
			return original.call(typePred, posPred, occupancy, center, radius, random);
		}
		return PoiBitmaskSearch.getRandom((PoiManager) (Object) this, typePred, posPred, occupancy, center, radius, random);
	}
}
