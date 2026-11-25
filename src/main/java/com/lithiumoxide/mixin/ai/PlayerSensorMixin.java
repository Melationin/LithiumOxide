package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.AiConfig;
import com.lithiumoxide.ai.PlayerSpatialGrid;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.sensing.PlayerSensor;
import net.minecraft.world.entity.ai.sensing.Sensor;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

@Mixin(PlayerSensor.class)
public abstract class PlayerSensorMixin {
	@Shadow
	protected abstract double getFollowDistance(LivingEntity body);

	@Inject(
			method = "doTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;)V",
			at = @At("HEAD"),
			cancellable = true
	)
	private void lithiumoxide$fastDoTick(ServerLevel level, LivingEntity body, CallbackInfo ci) {
		if (!AiConfig.isPlayerSpatialLookupEnabled()) {
			return;
		}
		final Brain<?> brain = body.getBrain();
		if (level.players().isEmpty()) {
			brain.eraseMemory(MemoryModuleType.NEAREST_PLAYERS);
			brain.eraseMemory(MemoryModuleType.NEAREST_VISIBLE_PLAYER);
			brain.eraseMemory(MemoryModuleType.NEAREST_VISIBLE_ATTACKABLE_PLAYERS);
			brain.eraseMemory(MemoryModuleType.NEAREST_VISIBLE_ATTACKABLE_PLAYER);
			ci.cancel();
			return;
		}
		final List<Player> players = PlayerSpatialGrid.findNearbyPlayersForSensor(
				level,
				body,
				this.getFollowDistance(body)
		);
		brain.setMemory(MemoryModuleType.NEAREST_PLAYERS, players);
		if (players.isEmpty()) {
			brain.eraseMemory(MemoryModuleType.NEAREST_VISIBLE_PLAYER);
			brain.eraseMemory(MemoryModuleType.NEAREST_VISIBLE_ATTACKABLE_PLAYERS);
			brain.eraseMemory(MemoryModuleType.NEAREST_VISIBLE_ATTACKABLE_PLAYER);
			ci.cancel();
			return;
		}
		final int n = players.size();
		Player firstVisible = null;
		ArrayList<Player> visibleAttackable = null;
		for (int i = 0; i < n; i++) {
			final Player p = players.get(i);
			if (Sensor.isEntityTargetable(level, body, p)) {
				if (firstVisible == null) {
					firstVisible = p;
				}
				if (Sensor.isEntityAttackable(level, body, p)) {
					if (visibleAttackable == null) {
						visibleAttackable = new ArrayList<>(Math.min(4, n));
					}
					visibleAttackable.add(p);
				}
			}
		}
		brain.setMemory(MemoryModuleType.NEAREST_VISIBLE_PLAYER, firstVisible);
		if (visibleAttackable == null) {
			brain.eraseMemory(MemoryModuleType.NEAREST_VISIBLE_ATTACKABLE_PLAYERS);
			brain.eraseMemory(MemoryModuleType.NEAREST_VISIBLE_ATTACKABLE_PLAYER);
		} else {
			final List<Player> immutableAttackable = List.copyOf(visibleAttackable);
			brain.setMemory(MemoryModuleType.NEAREST_VISIBLE_ATTACKABLE_PLAYERS, immutableAttackable);
			brain.setMemory(MemoryModuleType.NEAREST_VISIBLE_ATTACKABLE_PLAYER, immutableAttackable.get(0));
		}
		ci.cancel();
	}
}
