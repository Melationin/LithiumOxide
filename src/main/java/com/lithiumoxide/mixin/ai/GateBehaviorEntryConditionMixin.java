package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.BehaviorEntryConditionAccess;
import com.lithiumoxide.ai.BrainMemoryTrackerAccess;
import com.lithiumoxide.ai.BrainTaskCompiler;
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
import java.util.Arrays;
import java.util.List;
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

	@Shadow
	public abstract void doStop(ServerLevel level, E body, long timestamp);

	@Unique
	private BehaviorControl<? super E> lithiumoxide$runningSingle;

	@Unique
	private byte lithiumoxide$runningSingleKind;

	@Unique
	private ArrayList<BehaviorControl<? super E>> lithiumoxide$runningExtra;

	@Unique
	private byte[] lithiumoxide$runningExtraKinds;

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
		final MemoryRequirementMask mask = lithiumoxide$requirementMask();
		if (mask == null) {
			return original.call(body);
		}
		final Brain<?> brain = body.getBrain();
		if (!(brain instanceof BrainMemoryTrackerAccess tracker)) {
			return original.call(body);
		}
		final boolean fast = mask.matches(
				tracker.lithiumoxide$getPresentLo(),
				tracker.lithiumoxide$getPresentHi(),
				tracker.lithiumoxide$getRegisteredLo(),
				tracker.lithiumoxide$getRegisteredHi()
		);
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
	private MemoryRequirementMask lithiumoxide$requirementMask() {
		if (!this.lithiumoxide$maskBuilt) {
			this.lithiumoxide$maskBuilt = true;
			this.lithiumoxide$mask = MemoryRequirementMask.build(this.entryCondition);
		}
		return this.lithiumoxide$mask;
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
		cir.setReturnValue(this.lithiumoxide$startBody(level, body, timestamp));
	}

	@Unique
	@SuppressWarnings("unchecked")
	private boolean lithiumoxide$startBody(ServerLevel level, E body, long timestamp) {
		this.status = Behavior.Status.RUNNING;
		if (this.orderPolicy == GateBehavior.OrderPolicy.SHUFFLED) {
			((ShufflingListFastAccess) this.behaviors).lithiumoxide$shuffleDirect();
		}

		this.lithiumoxide$runningSingle = null;
		if (this.lithiumoxide$runningExtra != null) {
			this.lithiumoxide$runningExtra.clear();
		}
		this.lithiumoxide$fallbackScan = false;

		final List<ShufflingList.WeightedEntry<BehaviorControl<? super E>>> entries = this.behaviors.entries;
		final int n = entries.size();
		if (n == 0) {
			return true;
		}

		final boolean runOne = this.runningPolicy == GateBehavior.RunningPolicy.RUN_ONE;
		final BrainMemoryTrackerAccess tracker = (BrainMemoryTrackerAccess) body.getBrain();
		long presLo = tracker.lithiumoxide$getPresentLo();
		long presHi = tracker.lithiumoxide$getPresentHi();
		long regLo = tracker.lithiumoxide$getRegisteredLo();
		long regHi = tracker.lithiumoxide$getRegisteredHi();

		for (int i = 0; i < n; i++) {
			final ShufflingList.WeightedEntry<BehaviorControl<? super E>> entry = entries.get(i);
			final MemoryRequirementMask mask =
					((ShufflingListEntryMaskAccess) entry).lithiumoxide$requirements();
			if (mask != null && !mask.matches(presLo, presHi, regLo, regHi)) {
				continue;
			}
			final BehaviorControl<? super E> sub = entry.getData();
			if (sub.getStatus() != Behavior.Status.STOPPED) {
				this.lithiumoxide$fallbackScan = true;
				continue;
			}

			if (sub.tryStart(level, body, timestamp)) {
				if (this.status == Behavior.Status.RUNNING && sub.getStatus() == Behavior.Status.RUNNING) {
					lithiumoxide$recordRunning(
							sub,
							sub instanceof GateBehavior<?> ? BrainTaskCompiler.KIND_GATE : BrainTaskCompiler.KIND_OTHER
					);
				}
				if (runOne) {
					break;
				}
			}
			presLo = tracker.lithiumoxide$getPresentLo();
			presHi = tracker.lithiumoxide$getPresentHi();
			regLo = tracker.lithiumoxide$getRegisteredLo();
			regHi = tracker.lithiumoxide$getRegisteredHi();
		}
		return true;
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

		final BehaviorControl<? super E> single = this.lithiumoxide$runningSingle;
		if (single == null) {
			this.lithiumoxide$doStopFast(level, body, timestamp);
			return;
		}

		final ArrayList<BehaviorControl<? super E>> extra = this.lithiumoxide$runningExtra;
		if (extra == null || extra.isEmpty()) {
			final byte singleKind = this.lithiumoxide$runningSingleKind;
			final boolean stillRunning = lithiumoxide$tickConcrete(single, singleKind, level, body, timestamp);
			if (this.status != Behavior.Status.RUNNING) {
				return;
			}
			if (!stillRunning) {
				this.lithiumoxide$runningSingle = null;
				this.lithiumoxide$doStopFast(level, body, timestamp);
			}
			return;
		}

		// Multi-running TRY_ALL path in exact start order: [single, extra[0..m-1]]
		final boolean singleAlive = lithiumoxide$tickConcrete(single, this.lithiumoxide$runningSingleKind, level, body, timestamp);
		if (this.status != Behavior.Status.RUNNING) {
			return;
		}

		final byte[] extraKinds = this.lithiumoxide$runningExtraKinds;
		int writeIdx = 0;
		final int m = extra.size();
		for (int i = 0; i < m; i++) {
			final BehaviorControl<? super E> task = extra.get(i);
			final byte kind = extraKinds[i];
			final boolean alive = lithiumoxide$tickConcrete(task, kind, level, body, timestamp);
			if (this.status != Behavior.Status.RUNNING) {
				return;
			}
			if (alive) {
				if (writeIdx != i) {
					extra.set(writeIdx, task);
					extraKinds[writeIdx] = kind;
				}
				writeIdx++;
			}
		}
		for (int i = m - 1; i >= writeIdx; i--) {
			extra.remove(i);
		}

		if (!singleAlive) {
			if (writeIdx == 0) {
				this.lithiumoxide$runningSingle = null;
				this.lithiumoxide$doStopFast(level, body, timestamp);
			} else {
				this.lithiumoxide$runningSingle = extra.remove(0);
				this.lithiumoxide$runningSingleKind = extraKinds[0];
				if (writeIdx > 1) {
					System.arraycopy(extraKinds, 1, extraKinds, 0, writeIdx - 1);
				}
			}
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
			this.lithiumoxide$fallbackScan = false;
			this.lithiumoxide$runningSingle = null;
			if (this.lithiumoxide$runningExtra != null) {
				this.lithiumoxide$runningExtra.clear();
			}
			final List<ShufflingList.WeightedEntry<BehaviorControl<? super E>>> entries = this.behaviors.entries;
			for (int i = 0, n = entries.size(); i < n; i++) {
				final BehaviorControl<? super E> task = entries.get(i).getData();
				if (task.getStatus() == Behavior.Status.RUNNING) {
					task.doStop(level, body, timestamp);
				}
			}
		} else {
			final BehaviorControl<? super E> single = this.lithiumoxide$runningSingle;
			final byte singleKind = this.lithiumoxide$runningSingleKind;
			this.lithiumoxide$runningSingle = null;
			if (single != null && single.getStatus() == Behavior.Status.RUNNING) {
				lithiumoxide$stopConcrete(single, singleKind, level, body, timestamp);
			}
			final ArrayList<BehaviorControl<? super E>> extra = this.lithiumoxide$runningExtra;
			if (extra != null && !extra.isEmpty()) {
				final byte[] extraKinds = this.lithiumoxide$runningExtraKinds;
				final int m = extra.size();
				for (int i = 0; i < m; i++) {
					final BehaviorControl<? super E> task = extra.get(i);
					final byte kind = extraKinds[i];
					if (task.getStatus() == Behavior.Status.RUNNING) {
						lithiumoxide$stopConcrete(task, kind, level, body, timestamp);
					}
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
			for (int i = 0; i < erased.length; i++) {
				brain.eraseMemory(erased[i]);
			}
		}
	}

	@Unique
	private void lithiumoxide$tickOrStopFallback(ServerLevel level, E body, long timestamp) {
		boolean anyRunning = false;
		final List<ShufflingList.WeightedEntry<BehaviorControl<? super E>>> entries = this.behaviors.entries;
		for (int i = 0, n = entries.size(); i < n; i++) {
			final BehaviorControl<? super E> task = entries.get(i).getData();
			if (task.getStatus() == Behavior.Status.RUNNING) {
				task.tickOrStop(level, body, timestamp);
				if (this.status != Behavior.Status.RUNNING) {
					return;
				}
				if (task.getStatus() == Behavior.Status.RUNNING) {
					anyRunning = true;
				}
			}
		}
		if (!anyRunning) {
			this.lithiumoxide$doStopFast(level, body, timestamp);
		}
	}

	@Unique
	private void lithiumoxide$recordRunning(BehaviorControl<? super E> sub, byte subKind) {
		if (this.lithiumoxide$runningSingle == null) {
			this.lithiumoxide$runningSingle = sub;
			this.lithiumoxide$runningSingleKind = subKind;
			return;
		}
		ArrayList<BehaviorControl<? super E>> extra = this.lithiumoxide$runningExtra;
		if (extra == null) {
			extra = new ArrayList<>(4);
			this.lithiumoxide$runningExtra = extra;
			this.lithiumoxide$runningExtraKinds = new byte[4];
		}
		final int idx = extra.size();
		if (idx == this.lithiumoxide$runningExtraKinds.length) {
			this.lithiumoxide$runningExtraKinds = Arrays.copyOf(this.lithiumoxide$runningExtraKinds, idx * 2);
		}
		extra.add(sub);
		this.lithiumoxide$runningExtraKinds[idx] = subKind;
	}

	@Unique
	@SuppressWarnings("unchecked")
	private static <E extends LivingEntity> boolean lithiumoxide$tickConcrete(
			BehaviorControl<? super E> task,
			byte kind,
			ServerLevel level,
			E body,
			long timestamp
	) {
		if (kind == BrainTaskCompiler.KIND_GATE) {
			final GateBehavior<? super E> g = (GateBehavior<? super E>) task;
			((GateBehaviorFastAccess<E>) g).lithiumoxide$tickOrStopFast(level, body, timestamp);
			return g.getStatus() == Behavior.Status.RUNNING;
		}
		task.tickOrStop(level, body, timestamp);
		return task.getStatus() == Behavior.Status.RUNNING;
	}

	@Unique
	@SuppressWarnings("unchecked")
	private static <E extends LivingEntity> void lithiumoxide$stopConcrete(
			BehaviorControl<? super E> task,
			byte kind,
			ServerLevel level,
			E body,
			long timestamp
	) {
		if (kind == BrainTaskCompiler.KIND_GATE) {
			((GateBehaviorFastAccess<E>) task).lithiumoxide$doStopFast(level, body, timestamp);
		} else {
			task.doStop(level, body, timestamp);
		}
	}
}
