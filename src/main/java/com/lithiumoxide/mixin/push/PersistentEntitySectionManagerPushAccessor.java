package com.lithiumoxide.mixin.push;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.entity.Visibility;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PersistentEntitySectionManager.class)
public interface PersistentEntitySectionManagerPushAccessor<T extends EntityAccess> {
	@Accessor("sectionStorage")
	EntitySectionStorage<T> lithiumoxide$getSectionStorage();

	@Accessor("chunkVisibility")
	Long2ObjectMap<Visibility> lithiumoxide$getChunkVisibility();
}
