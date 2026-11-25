package com.lithiumoxide.piston;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongSortedSet;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntitySection;

/**
 * Exposes {@code EntitySectionStorage}'s internal maps for allocation-free bounds queries.
 */
public interface PistonSectionStorageAccess {
	Long2ObjectMap<EntitySection<Entity>> lithiumoxide$getSections();

	LongSortedSet lithiumoxide$getSectionIds();
}
