package com.lithiumoxide.mixin.piston;

import com.lithiumoxide.piston.PistonEntitySectionAccess;
import net.minecraft.util.ClassInstanceMultiMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntitySection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntitySection.class)
public interface EntitySectionPistonAccessor extends PistonEntitySectionAccess {
	@Override
	@Accessor("storage")
	ClassInstanceMultiMap<Entity> lithiumoxide$getStorage();
}
