package com.lithiumoxide.mixin.push;

import com.lithiumoxide.push.ServerLevelPushAccess;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ServerLevel.class)
public abstract class ServerLevelPushMixin implements ServerLevelPushAccess {
	@Shadow
	@Final
	private PersistentEntitySectionManager<Entity> entityManager;

	@Shadow
	@Final
	private ServerChunkCache chunkSource;

	@Override
	public EntitySectionStorage<Entity> lithiumoxide$getEntitySectionStorage() {
		return this.entityManager.sectionStorage;
	}

	@Override
	public boolean lithiumoxide$isChunkEntityTicking(int chunkX, int chunkZ) {
		final long chunkKey = ChunkPos.pack(chunkX, chunkZ);
		if (!this.entityManager.chunkVisibility.get(chunkKey).isTicking()) {
			return false;
		}
		return this.chunkSource.chunkMap.getDistanceManager().inEntityTickingRange(chunkKey);
	}
}