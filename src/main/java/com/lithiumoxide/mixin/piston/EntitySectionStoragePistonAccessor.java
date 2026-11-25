package com.lithiumoxide.mixin.piston;

import com.lithiumoxide.piston.PistonSectionStorageAccess;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongSortedSet;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntitySectionStorage.class)
public interface EntitySectionStoragePistonAccessor extends PistonSectionStorageAccess {
	@Override
	@Accessor("sections")
	Long2ObjectMap<EntitySection<Entity>> lithiumoxide$getSections();

	@Override
	@Accessor("sectionIds")
	LongSortedSet lithiumoxide$getSectionIds();
}
