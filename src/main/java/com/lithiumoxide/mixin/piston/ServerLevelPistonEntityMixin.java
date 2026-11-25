package com.lithiumoxide.mixin.piston;

import com.lithiumoxide.piston.PistonServerLevelAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ServerLevel.class)
public abstract class ServerLevelPistonEntityMixin implements PistonServerLevelAccess {
	@Shadow
	@Final
	private PersistentEntitySectionManager<Entity> entityManager;

	@Override
	@SuppressWarnings("unchecked")
	public EntitySectionStorage<Entity> lithiumoxide$getPistonEntitySectionStorage() {
		return ((PersistentEntitySectionManagerPistonAccessor<Entity>) (Object) this.entityManager)
				.lithiumoxide$getSectionStorage();
	}
}
