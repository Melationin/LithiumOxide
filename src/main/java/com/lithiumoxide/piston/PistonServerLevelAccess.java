package com.lithiumoxide.piston;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntitySectionStorage;

/**
 * Exposes {@code ServerLevel}'s entity section storage cleanly for zero-allocation
 * piston entity queries without coupling to other optional mixins.
 */
public interface PistonServerLevelAccess {
	EntitySectionStorage<Entity> lithiumoxide$getPistonEntitySectionStorage();
}
