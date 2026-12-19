package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.BehaviorEntryConditionAccess;
import com.lithiumoxide.ai.BrainMemoryTrackerAccess;
import com.lithiumoxide.ai.GateBehaviorFastAccess;
import com.lithiumoxide.ai.MemoryRequirementMask;
import com.lithiumoxide.ai.ShufflingListEntryMaskAccess;
import com.lithiumoxide.ai.ShufflingListFastAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.GateBehavior;
import net.minecraft.world.entity.ai.behavior.ShufflingList;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Map;
import java.util.Set;

@Mixin(value = GateBehavior.class, priority = 1500)
public abstract class GateBehaviorEntryConditionMixin<E extends LivingEntity>
		implements BehaviorEntryConditionAccess, GateBehaviorFastAccess<E> {
	@Shadow
	@Final
	private Map<MemoryModuleType<?>, MemoryStatus> entryCondition;

	@Shadow
	@Final
	private Set<MemoryModuleType<?>> exitErasedMemories;

	@Shadow
	@Final
	private GateBehavior.OrderPolicy orderPolicy;

	@Shadow
	@Final
	private GateBehavior.RunningPolicy runningPolicy;

	@Shadow
	@Final
	private ShufflingList<BehaviorControl<? super E>> behaviors;

	@Shadow
	private Behavior.Status status;

	@Shadow
	private boolean hasRequiredMemories(E body) {
		throw new AssertionError();
	}

	// Only TRY_ALL with multiple running children needs a list.
	@Unique
	private BehaviorControl<? super E> lithiumoxide$runningSingle;

	@Unique
	private ArrayList<BehaviorControl<? super E>> lithiumoxide$runningExtra;

	@Unique
	private boolean lithiumoxide$fallbackScan;

	@Unique
	private MemoryModuleType<?>[] lithiumoxide$exitErasedArray;

	@Unique
	private static final boolean LITHIUMOXIDE$VERIFY_REQUIREMENTS =
			Boolean.getBoolean("lithiumoxide.verifyRequirements");

	@Unique
	private static final org.slf4j.Logger LITHIUMOXIDE$LOGGER =
			org.slf4j.LoggerFactory.getLogger("lithiumoxide");

	@Unique
	private MemoryRequirementMask lithiumoxide$mask;

	@Unique
	private boolean lithiumoxide$maskBuilt;

	@Override
	public Map<MemoryModuleType<?>, MemoryStatus> lithiumoxide$getEntryCondition() {
		return this.entryCondition;
	}

	@WrapMethod(method = "hasRequiredMemories(Lnet/minecraft/world/entity/LivingEntity;)Z")
	private boolean lithiumoxide$wrapHasRequiredMemories(E body, Operation<Boolean> original) {
		if (!this.lithiumoxide$maskBuilt) {
			this.lithiumoxide$mask = MemoryRequirementMask.build(this.entryCondition);
			this.lithiumoxide$maskBuilt = true;
		}
		final var mask = this.lithiumoxide$mask;
		if (mask == null || !(body.getBrain() instanceof BrainMemoryTrackerAccess tracker)) {
			return original.call(body);
		}
		final boolean fast = lithiumoxide$matches(mask, tracker);
		if (LITHIUMOXIDE$VERIFY_REQUIREMENTS) {
			final boolean vanilla = original.call(body);
			if (fast != vanilla) {
				LITHIUMOXIDE$LOGGER.error(
						"LithiumOxide memory requirement mask mismatch (mask={}, vanilla={}) on {}",
						fast, vanilla, body.getClass().getSimpleName());
			}
			return vanilla;
		}
		return fast;
	}

	@Unique
	private static boolean lithiumoxide$matches(MemoryRequirementMask mask, BrainMemoryTrackerAccess tracker) {
		return mask.matches(
				tracker.lithiumoxide$getPresentLo(), tracker.lithiumoxide$getPresentHi(),
				tracker.lithiumoxide$getRegisteredLo(), tracker.lithiumoxide$getRegisteredHi());
	}

	@Inject(
			method = "tryStart(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;J)Z",
			at = @At("HEAD"),
			cancellable = true
	)
	private void lithiumoxide$fastTryStart(
			ServerLevel level,
			E body,
			long timestamp,
			CallbackInfoReturnable<Boolean> cir
	) {
		if (!this.entryCondition.isEmpty() && !this.hasRequiredMemories(body)) {
			cir.setReturnValue(false);
			return;
		}
		this.status = Behavior.Status.RUNNING;
		if (this.orderPolicy == GateBehavior.OrderPolicy.SHUFFLED) {
			((ShufflingListFastAccess) this.behaviors).lithiumoxide$shuffleDirect();
		}

		this.lithiumoxide$resetRunning();
		final var entries = this.behaviors.entries;
		final boolean runOne = this.runningPolicy == GateBehavior.RunningPolicy.RUN_ONE;
		final BrainMemoryTrackerAccess tracker = (BrainMemoryTrackerAccess) body.getBrain();
		for (int i = 0, n = entries.size(); i < n; i++) {
			final var entry = entries.get(i);
			final var mask = ((ShufflingListEntryMaskAccess) entry).lithiumoxide$requirements();
			// A previous tryStart can change memories even when it returns false.
			if (mask != null && !lithiumoxide$matches(mask, tracker)) {
				continue;
			}
			final var sub = entry.getData();
			if (sub.getStatus() != Behavior.Status.STOPPED) {
				this.lithiumoxide$fallbackScan = true;
				continue;
			}

			if (!sub.tryStart(level, body, timestamp)) {
				continue;
			}
			if (this.status == Behavior.Status.RUNNING && sub.getStatus() == Behavior.Status.RUNNING) {
				this.lithiumoxide$recordRunning(sub);
			}
			if (runOne) {
				break;
			}
		}
		cir.setReturnValue(true);
	}

	@Inject(
			method = "tickOrStop(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;J)V",
			at = @At("HEAD"),
			cancellable = true
	)
	private void lithiumoxide$fastTickOrStop(
			ServerLevel level,
			E body,
			long timestamp,
			CallbackInfo ci
	) {
		ci.cancel();
		this.lithiumoxide$tickOrStopFast(level, body, timestamp);
	}

	@Override
	public void lithiumoxide$tickOrStopFast(ServerLevel level, E body, long timestamp) {
		if (this.lithiumoxide$fallbackScan) {
			lithiumoxide$tickOrStopFallback(level, body, timestamp);
			return;
		}

		final var single = this.lithiumoxide$runningSingle;
		if (single == null) {
			this.lithiumoxide$doStopFast(level, body, timestamp);
			return;
		}
		final boolean alive = lithiumoxide$tickChild(single, level, body, timestamp);
		if (this.status != Behavior.Status.RUNNING) {
			return;
		}
		if (!alive) {
			this.lithiumoxide$runningSingle = null;
		}

		final var extra = this.lithiumoxide$runningExtra;
		if (extra != null && !extra.isEmpty()) {
			this.lithiumoxide$tickExtra(extra, level, body, timestamp);
		}
		if (this.status == Behavior.Status.RUNNING && this.lithiumoxide$runningSingle == null) {
			this.lithiumoxide$doStopFast(level, body, timestamp);
		}
	}

	// Promote the first survivor and compact the rest in start order.
	@Unique
	private void lithiumoxide$tickExtra(
			ArrayList<BehaviorControl<? super E>> extra, ServerLevel level, E body, long timestamp
	) {
		int kept = 0;
		for (int i = 0, n = extra.size(); i < n; i++) {
			final var task = extra.get(i);
			final boolean running = lithiumoxide$tickChild(task, level, body, timestamp);
			if (this.status != Behavior.Status.RUNNING) {
				return;
			}
			if (!running) {
				continue;
			}
			if (this.lithiumoxide$runningSingle == null) {
				this.lithiumoxide$runningSingle = task;
			} else {
				if (kept != i) {
					extra.set(kept, task);
				}
				kept++;
			}
		}
		while (extra.size() > kept) {
			extra.removeLast();
		}
	}

	@Inject(
			method = "doStop(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;J)V",
			at = @At("HEAD"),
			cancellable = true
	)
	private void lithiumoxide$fastDoStop(
			ServerLevel level,
			E body,
			long timestamp,
			CallbackInfo ci
	) {
		ci.cancel();
		this.lithiumoxide$doStopFast(level, body, timestamp);
	}

	@Override
	public void lithiumoxide$doStopFast(ServerLevel level, E body, long timestamp) {
		this.status = Behavior.Status.STOPPED;
		if (this.lithiumoxide$fallbackScan) {
			this.lithiumoxide$resetRunning();
			final var entries = this.behaviors.entries;
			for (int i = 0, n = entries.size(); i < n; i++) {
				final var task = entries.get(i).getData();
				if (task.getStatus() == Behavior.Status.RUNNING) {
					task.doStop(level, body, timestamp);
				}
			}
		} else {
			final var single = this.lithiumoxide$runningSingle;
			this.lithiumoxide$runningSingle = null;
			if (single != null) {
				lithiumoxide$stopChild(single, level, body, timestamp);
			}
			final var extra = this.lithiumoxide$runningExtra;
			if (extra != null) {
				for (int i = 0, n = extra.size(); i < n; i++) {
					lithiumoxide$stopChild(extra.get(i), level, body, timestamp);
				}
				extra.clear();
			}
		}

		if (!this.exitErasedMemories.isEmpty()) {
			final Brain<?> brain = body.getBrain();
			MemoryModuleType<?>[] erased = this.lithiumoxide$exitErasedArray;
			if (erased == null || erased.length != this.exitErasedMemories.size()) {
				erased = this.exitErasedMemories.toArray(new MemoryModuleType<?>[0]);
				this.lithiumoxide$exitErasedArray = erased;
			}
			for (var memory : erased) {
				brain.eraseMemory(memory);
			}
		}
	}

	@Unique
	private void lithiumoxide$tickOrStopFallback(ServerLevel level, E body, long timestamp) {
		boolean anyRunning = false;
		final var entries = this.behaviors.entries;
		for (int i = 0, n = entries.size(); i < n; i++) {
			final var task = entries.get(i).getData();
			if (task.getStatus() == Behavior.Status.RUNNING) {
				task.tickOrStop(level, body, timestamp);
				if (this.status != Behavior.Status.RUNNING) {
					return;
				}
				anyRunning |= task.getStatus() == Behavior.Status.RUNNING;
			}
		}
		if (!anyRunning) {
			this.lithiumoxide$doStopFast(level, body, timestamp);
		}
	}

	@Unique
	private void lithiumoxide$resetRunning() {
		this.lithiumoxide$fallbackScan = false;
		this.lithiumoxide$runningSingle = null;
		if (this.lithiumoxide$runningExtra != null) {
			this.lithiumoxide$runningExtra.clear();
		}
	}

	@Unique
	private void lithiumoxide$recordRunning(BehaviorControl<? super E> task) {
		if (this.lithiumoxide$runningSingle == null) {
			this.lithiumoxide$runningSingle = task;
			return;
		}
		if (this.lithiumoxide$runningExtra == null) {
			this.lithiumoxide$runningExtra = new ArrayList<>(4);
		}
		this.lithiumoxide$runningExtra.add(task);
	}

	@Unique
	@SuppressWarnings("unchecked")
	private static <E extends LivingEntity> boolean lithiumoxide$tickChild(
			BehaviorControl<? super E> task, ServerLevel level, E body, long timestamp
	) {
		if (task instanceof GateBehavior<?>) {
			((GateBehaviorFastAccess<E>) task).lithiumoxide$tickOrStopFast(level, body, timestamp);
		} else {
			task.tickOrStop(level, body, timestamp);
		}
		return task.getStatus() == Behavior.Status.RUNNING;
	}

	@Unique
	@SuppressWarnings("unchecked")
	private static <E extends LivingEntity> void lithiumoxide$stopChild(
			BehaviorControl<? super E> task, ServerLevel level, E body, long timestamp
	) {
		if (task.getStatus() != Behavior.Status.RUNNING) {
			return;
		}
		if (task instanceof GateBehavior<?>) {
			((GateBehaviorFastAccess<E>) task).lithiumoxide$doStopFast(level, body, timestamp);
		} else {
			task.doStop(level, body, timestamp);
		}
	}
}
