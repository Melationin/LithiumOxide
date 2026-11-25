package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.PlayerSpatialGrid;
import com.lithiumoxide.ai.ServerLevelPlayerGridAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
public abstract class ServerLevelPlayerGridMixin implements ServerLevelPlayerGridAccess {
	@Unique
	private PlayerSpatialGrid lithiumoxide$playerGrid;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void lithiumoxide$onInitPlayerGrid(CallbackInfo ci) {
		this.lithiumoxide$playerGrid = new PlayerSpatialGrid();
	}

	@Override
	public PlayerSpatialGrid lithiumoxide$getPlayerGrid() {
		return this.lithiumoxide$playerGrid;
	}

	@Inject(method = "addPlayer(Lnet/minecraft/server/level/ServerPlayer;)V", at = @At("RETURN"))
	private void lithiumoxide$onAddPlayer(ServerPlayer player, CallbackInfo ci) {
		if (this.lithiumoxide$playerGrid != null) {
			this.lithiumoxide$playerGrid.markDirty();
		}
	}

	@Inject(
			method = "removePlayerImmediately(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/entity/Entity$RemovalReason;)V",
			at = @At("RETURN")
	)
	private void lithiumoxide$onRemovePlayer(ServerPlayer player, Entity.RemovalReason reason, CallbackInfo ci) {
		if (this.lithiumoxide$playerGrid != null) {
			this.lithiumoxide$playerGrid.markDirty();
		}
	}

	@Inject(method = "close()V", at = @At("HEAD"))
	private void lithiumoxide$onClosePlayerGrid(CallbackInfo ci) {
		if (this.lithiumoxide$playerGrid != null) {
			this.lithiumoxide$playerGrid.clear();
		}
	}
}
