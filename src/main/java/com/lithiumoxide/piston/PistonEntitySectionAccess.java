package com.lithiumoxide.piston;

import net.minecraft.util.ClassInstanceMultiMap;
import net.minecraft.world.entity.Entity;

/**
 * Exposes {@code EntitySection}'s backing storage for indexed entity iteration.
 */
public interface PistonEntitySectionAccess {
	ClassInstanceMultiMap<Entity> lithiumoxide$getStorage();
}
