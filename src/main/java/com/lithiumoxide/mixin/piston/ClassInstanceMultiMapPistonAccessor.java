package com.lithiumoxide.mixin.piston;

import com.lithiumoxide.piston.PistonMultiMapAccess;
import net.minecraft.util.ClassInstanceMultiMap;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(ClassInstanceMultiMap.class)
public interface ClassInstanceMultiMapPistonAccessor extends PistonMultiMapAccess {
	@Override
	@Accessor("allInstances")
	List<Entity> lithiumoxide$getAllInstancesRaw();
}
