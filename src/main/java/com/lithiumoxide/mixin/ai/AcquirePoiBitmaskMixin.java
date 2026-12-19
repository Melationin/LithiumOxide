package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.PoiBitmaskSearch;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Cancellable;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.behavior.AcquirePoi;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.stream.Stream;

@Mixin(AcquirePoi.class)
public abstract class AcquirePoiBitmaskMixin {
	// Vanilla immediately limits this stream to five candidates.
	@WrapOperation(method = "lambda$create$3", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/ai/village/poi/PoiManager;findAllClosestFirstWithType(Ljava/util/function/Predicate;Ljava/util/function/Predicate;Lnet/minecraft/core/BlockPos;ILnet/minecraft/world/entity/ai/village/poi/PoiManager$Occupancy;)Ljava/util/stream/Stream;"))
	private static Stream<Pair<Holder<PoiType>, BlockPos>> lithiumoxide$nearest(PoiManager manager,
			Predicate<Holder<PoiType>> type, Predicate<BlockPos> retry, BlockPos pos, int radius, PoiManager.Occupancy occupancy,
			Operation<Stream<Pair<Holder<PoiType>, BlockPos>>> original) {
		return new PoiBitmaskSearch(manager, type, occupancy).closestFirst(retry, pos, radius, 5).stream();
	}

	// Lithium moves the query into Stream.limit. The stream above is already limited.
	@WrapOperation(method = "lambda$create$3", at = @At(value = "INVOKE", target = "Ljava/util/stream/Stream;limit(J)Ljava/util/stream/Stream;"))
	private static Stream<?> lithiumoxide$limit(Stream<?> candidates, long limit, Operation<Stream<?>> original) {
		return candidates;
	}

	// Cancel the success callback before it writes JOB_SITE or HOME if the ticket is gone.
	@WrapOperation(method = "lambda$create$7", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/ai/village/poi/PoiManager;take(Ljava/util/function/Predicate;Ljava/util/function/BiPredicate;Lnet/minecraft/core/BlockPos;I)Ljava/util/Optional;"))
	private static Optional<BlockPos> lithiumoxide$take(PoiManager manager, Predicate<Holder<PoiType>> type,
			BiPredicate<Holder<PoiType>, BlockPos> filter, BlockPos target, int radius,
			Operation<Optional<BlockPos>> original, @Cancellable CallbackInfo ci) {
		if (PoiBitmaskSearch.takeAtIfPresent(manager, type, target)) return Optional.of(target);
		ci.cancel();
		return Optional.empty();
	}
}
