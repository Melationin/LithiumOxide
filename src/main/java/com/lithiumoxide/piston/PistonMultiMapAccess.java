package com.lithiumoxide.piston;

import net.minecraft.world.entity.Entity;

import java.util.List;

/**
 * Exposes {@code ClassInstanceMultiMap#allInstances} without creating an unmodifiable wrapper.
 */
public interface PistonMultiMapAccess {
	List<Entity> lithiumoxide$getAllInstancesRaw();
}
