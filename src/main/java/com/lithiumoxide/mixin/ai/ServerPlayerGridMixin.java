package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.PlayerSpatialGrid;
import com.lithiumoxide.ai.ServerPlayerGridAccess;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerGridMixin implements ServerPlayerGridAccess {
	@Unique
	private long lithiumoxide$playerGridCellKey = PlayerSpatialGrid.UNSET_CELL_KEY;

	@Override
	public long lithiumoxide$getPlayerGridCellKey() {
		return this.lithiumoxide$playerGridCellKey;
	}

	@Override
	public void lithiumoxide$setPlayerGridCellKey(long key) {
		this.lithiumoxide$playerGridCellKey = key;
	}
}
