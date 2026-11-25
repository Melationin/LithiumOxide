package com.lithiumoxide.mixin.push;

import com.lithiumoxide.push.PushSectionSoA;
import com.lithiumoxide.push.ServerLevelPushAccess;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;

@Mixin(ServerLevel.class)
public abstract class ServerLevelPushMixin implements ServerLevelPushAccess {
	@Shadow
	@Final
	private PersistentEntitySectionManager<Entity> entityManager;

	@Shadow
	@Final
	private ServerChunkCache chunkSource;

	@Unique
	private final ArrayList<PushSectionSoA> lithiumoxide$dirtyPushSections = new ArrayList<>();

	@Override
	public EntitySectionStorage<Entity> lithiumoxide$getEntitySectionStorage() {
		@SuppressWarnings("unchecked")
		final PersistentEntitySectionManagerPushAccessor<Entity> accessor =
				(PersistentEntitySectionManagerPushAccessor<Entity>) (Object) this.entityManager;
		return accessor.lithiumoxide$getSectionStorage();
	}

	@Override
	public boolean lithiumoxide$isChunkEntityTicking(int chunkX, int chunkZ) {
		final long chunkKey = ChunkPos.pack(chunkX, chunkZ);
		@SuppressWarnings("unchecked")
		final PersistentEntitySectionManagerPushAccessor<Entity> accessor =
				(PersistentEntitySectionManagerPushAccessor<Entity>) (Object) this.entityManager;
		if (!accessor.lithiumoxide$getChunkVisibility().get(chunkKey).isTicking()) {
			return false;
		}
		return this.chunkSource.chunkMap.getDistanceManager().inEntityTickingRange(chunkKey);
	}

	@Override
	public void lithiumoxide$markDirtyPushSection(PushSectionSoA soa) {
		this.lithiumoxide$dirtyPushSections.add(soa);
	}

	@Override
	public void lithiumoxide$flushDirtyPushSections() {
		final ArrayList<PushSectionSoA> dirty = this.lithiumoxide$dirtyPushSections;
		final int count = dirty.size();
		if (count == 0) {
			return;
		}
		for (int i = 0; i < count; i++) {
			dirty.get(i).flushAllPending();
		}
		dirty.clear();
	}

	@Inject(
			method = "tick(Ljava/util/function/BooleanSupplier;)V",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/world/level/entity/EntityTickList;forEach(Ljava/util/function/Consumer;)V",
					shift = At.Shift.AFTER
			)
	)
	private void lithiumoxide$onAfterEntityTick(CallbackInfo ci) {
		this.lithiumoxide$flushDirtyPushSections();
	}

	@Inject(method = "close()V", at = @At("HEAD"))
	private void lithiumoxide$onClosePush(CallbackInfo ci) {
		this.lithiumoxide$flushDirtyPushSections();
	}
}
