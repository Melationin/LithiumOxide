package com.lithiumoxide.push;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntitySectionStorage;

public interface ServerLevelPushAccess {
	EntitySectionStorage<Entity> lithiumoxide$getEntitySectionStorage();

	boolean lithiumoxide$isChunkEntityTicking(int chunkX, int chunkZ);

	void lithiumoxide$markDirtyPushSection(PushSectionSoA soa);

	void lithiumoxide$flushDirtyPushSections();
}
