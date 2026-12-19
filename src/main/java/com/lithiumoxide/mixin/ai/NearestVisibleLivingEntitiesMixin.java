package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.LazySortedLivingEntityList;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.objects.Object2BooleanOpenHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities;
import net.minecraft.world.entity.ai.sensing.Sensor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Optional;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

@Mixin(NearestVisibleLivingEntities.class)
public abstract class NearestVisibleLivingEntitiesMixin {
	@Shadow @Final private List<LivingEntity> nearbyEntities;
	@Shadow @Final @Mutable private Predicate<LivingEntity> lineOfSightTest;

	// Skip the game's map. Replace its capturing predicate before the constructor returns.
	@WrapOperation(
			method = "<init>(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/List;)V",
			at = @At(value = "NEW", target = "(I)Lit/unimi/dsi/fastutil/objects/Object2BooleanOpenHashMap;")
	)
	private Object2BooleanOpenHashMap<LivingEntity> lithiumoxide$skipEagerLosMap(
			int expected, Operation<Object2BooleanOpenHashMap<LivingEntity>> original
	) {
		return null;
	}

	@Inject(
			method = "<init>(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/List;)V",
			at = @At("RETURN")
	)
	private void lithiumoxide$onInit(
			ServerLevel level, LivingEntity body, List<LivingEntity> nearby, CallbackInfo ci
	) {
		lineOfSightTest = target -> Sensor.isEntityTargetable(level, body, target);
	}

	@Inject(method = "contains(Ljava/util/function/Predicate;)Z", at = @At("HEAD"), cancellable = true)
	private void lithiumoxide$contains(Predicate<LivingEntity> filter, CallbackInfoReturnable<Boolean> cir) {
		if (nearbyEntities instanceof LazySortedLivingEntityList lazy) {
			cir.setReturnValue(lazy.firstVisible(filter, lineOfSightTest, false) != null);
		}
	}

	@Inject(method = "findClosest", at = @At("HEAD"), cancellable = true)
	private void lithiumoxide$findClosest(
			Predicate<LivingEntity> filter, CallbackInfoReturnable<Optional<LivingEntity>> cir
	) {
		if (nearbyEntities instanceof LazySortedLivingEntityList lazy) {
			cir.setReturnValue(Optional.ofNullable(lazy.firstVisible(filter, lineOfSightTest, true)));
		}
	}

	@Inject(method = "findAll", at = @At("HEAD"), cancellable = true)
	private void lithiumoxide$findAll(
			Predicate<LivingEntity> filter, CallbackInfoReturnable<Iterable<LivingEntity>> cir
	) {
		if (nearbyEntities instanceof LazySortedLivingEntityList lazy) {
			cir.setReturnValue(() -> lazy.visibleIterator(filter, lineOfSightTest));
		}
	}

	@Inject(method = "find", at = @At("HEAD"), cancellable = true)
	private void lithiumoxide$find(
			Predicate<LivingEntity> filter, CallbackInfoReturnable<Stream<LivingEntity>> cir
	) {
		if (nearbyEntities instanceof LazySortedLivingEntityList lazy) {
			var it = lazy.visibleIterator(filter, lineOfSightTest);
			cir.setReturnValue(StreamSupport.stream(Spliterators.spliteratorUnknownSize(it, Spliterator.ORDERED), false));
		}
	}
}
