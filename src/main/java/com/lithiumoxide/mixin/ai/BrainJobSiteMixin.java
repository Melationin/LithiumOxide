package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.BrainOwnerAccess;
import com.lithiumoxide.ai.JobSiteIndexHelper;
import com.lithiumoxide.ai.VillagerJobSiteAccess;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemorySlot;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

@Mixin(Brain.class)
public abstract class BrainJobSiteMixin implements BrainOwnerAccess {
	@Shadow
	private Map<MemoryModuleType<?>, MemorySlot<?>> memories;

	@Unique
	private Villager lithiumoxide$ownerVillager;

	@Unique
	private MemorySlot<?> lithiumoxide$jobSiteSlot;

	@Override
	public void lithiumoxide$setOwnerVillager(Villager villager) {
		this.lithiumoxide$ownerVillager = villager;
	}

	@Override
	public GlobalPos lithiumoxide$getJobSiteMemory() {
		final MemorySlot<?> slot = this.lithiumoxide$getJobSiteSlot();
		if (slot == null) {
			return null;
		}
		final Object val = slot.value();
		return val instanceof GlobalPos pos ? pos : null;
	}

	@Unique
	private MemorySlot<?> lithiumoxide$getJobSiteSlot() {
		MemorySlot<?> slot = this.lithiumoxide$jobSiteSlot;
		if (slot == null) {
			slot = this.memories.get(MemoryModuleType.JOB_SITE);
			if (slot != null) {
				this.lithiumoxide$jobSiteSlot = slot;
			}
		}
		return slot;
	}

	@Inject(
			method = "setMemoryInternal(Lnet/minecraft/world/entity/ai/memory/MemoryModuleType;Ljava/lang/Object;J)V",
			at = @At("RETURN")
	)
	private <U> void lithiumoxide$onSetMemoryInternalWithExpiry(
			MemoryModuleType<U> type,
			U value,
			long timeToLive,
			CallbackInfo ci
	) {
		if (type == MemoryModuleType.JOB_SITE && this.lithiumoxide$ownerVillager != null) {
			JobSiteIndexHelper.syncVillagerJobSite(this.lithiumoxide$ownerVillager, this.lithiumoxide$getJobSiteMemory());
		}
	}

	@Inject(
			method = "setMemoryInternal(Lnet/minecraft/world/entity/ai/memory/MemoryModuleType;Ljava/lang/Object;)V",
			at = @At("RETURN")
	)
	private <U> void lithiumoxide$onSetMemoryInternal(MemoryModuleType<U> type, U value, CallbackInfo ci) {
		if (type == MemoryModuleType.JOB_SITE && this.lithiumoxide$ownerVillager != null) {
			JobSiteIndexHelper.syncVillagerJobSite(this.lithiumoxide$ownerVillager, this.lithiumoxide$getJobSiteMemory());
		}
	}

	@Inject(
			method = "eraseMemory(Lnet/minecraft/world/entity/ai/memory/MemoryModuleType;)V",
			at = @At("RETURN")
	)
	private <U> void lithiumoxide$onEraseMemory(MemoryModuleType<U> type, CallbackInfo ci) {
		if (type == MemoryModuleType.JOB_SITE && this.lithiumoxide$ownerVillager != null) {
			JobSiteIndexHelper.clearVillagerJobSite(this.lithiumoxide$ownerVillager);
		}
	}

	@Inject(method = "clearMemories()V", at = @At("RETURN"))
	private void lithiumoxide$onClearMemories(CallbackInfo ci) {
		if (this.lithiumoxide$ownerVillager != null) {
			JobSiteIndexHelper.clearVillagerJobSite(this.lithiumoxide$ownerVillager);
		}
	}

	@Inject(method = "forgetOutdatedMemories()V", at = @At("RETURN"))
	private void lithiumoxide$onForgetOutdatedMemories(CallbackInfo ci) {
		final Villager owner = this.lithiumoxide$ownerVillager;
		if (owner != null) {
			final GlobalPos indexed = ((VillagerJobSiteAccess) owner).lithiumoxide$getIndexedJobSite();
			if (indexed != null) {
				final GlobalPos current = this.lithiumoxide$getJobSiteMemory();
				if (current != indexed) {
					JobSiteIndexHelper.syncVillagerJobSite(owner, current);
				}
			}
		}
	}
}
