package com.lithiumoxide.mixin.ai;

import com.google.common.collect.ImmutableList;
import com.lithiumoxide.ai.BrainMemoryTrackerAccess;
import com.lithiumoxide.ai.BrainTaskCompiler;
import com.lithiumoxide.ai.GateBehaviorFastAccess;
import com.lithiumoxide.ai.MemoryModuleTypeBitAccess;
import com.lithiumoxide.ai.MemoryRequirementMask;
import com.lithiumoxide.ai.MemorySlotTrackerAccess;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.GateBehavior;
import net.minecraft.world.entity.ai.memory.MemoryMap;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemorySlot;
import net.minecraft.world.entity.schedule.Activity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Mixin(value = Brain.class, priority = 1500)
public abstract class BrainSchedulerMixin<E extends LivingEntity> implements BrainMemoryTrackerAccess {
	@Unique
	private static final Logger LITHIUMOXIDE$LOGGER = LoggerFactory.getLogger("lithiumoxide");

	@Unique
	private static final int LITHIUMOXIDE$COMPILED_CACHE_CAPACITY = 8;

	@Unique
	private static final Class<?> LITHIUM_MOD_COUNTER_CLASS;
	@Unique
	private static final MethodHandle LITHIUM_ON_MEMORY_MODIFIED;

	static {
		Class<?> cls = null;
		MethodHandle mh = null;
		try {
			cls = Class.forName("net.caffeinemc.mods.lithium.common.ai.brain.memories.MemoryModificationCounter");
			mh = MethodHandles.publicLookup().findVirtual(cls, "lithium$onMemoryModified", MethodType.methodType(void.class));
		} catch (Throwable ignored) {
			cls = null;
			mh = null;
		}
		LITHIUM_MOD_COUNTER_CLASS = cls;
		LITHIUM_ON_MEMORY_MODIFIED = mh;
	}

	@Shadow
	@Final
	private Map<MemoryModuleType<?>, MemorySlot<?>> memories;

	@Shadow
	@Final
	private Map<Integer, Map<Activity, Set<BehaviorControl<? super E>>>> availableBehaviorsByPriority;

	@Shadow
	@Final
	private Set<Activity> activeActivities;

	@Unique
	private final ArrayList<MemorySlot<?>> lithiumoxide$timedMemories = new ArrayList<>(4);

	@Unique
	private long lithiumoxide$presentLo;

	@Unique
	private long lithiumoxide$presentHi;

	@Unique
	private long lithiumoxide$registeredLo;

	@Unique
	private long lithiumoxide$registeredHi;

	@Unique
	private BrainTaskCompiler.CompiledBrainTasks<E> lithiumoxide$compiled;

	@Unique
	private BrainTaskCompiler.CompiledBrainTasks<E>[] lithiumoxide$compiledCache;

	@Unique
	private int lithiumoxide$compiledCacheCount;

	@Unique
	private int lithiumoxide$compiledCacheCursor;

	@Unique
	private BehaviorControl<? super E>[] lithiumoxide$sharedAllTasks;

	@Unique
	private byte[] lithiumoxide$sharedAllTaskKind;

	@Unique
	private long lithiumoxide$runningAllBits;

	@Unique
	private BitSet lithiumoxide$runningExtraBits;

	@Unique
	private boolean lithiumoxide$needsStatusSync;

	@Inject(method = "<init>()V", at = @At("RETURN"))
	private void lithiumoxide$onEmptyInit(CallbackInfo ci) {
		lithiumoxide$bindAndIndexAllMemories();
	}

	@Inject(
			method = "<init>(Ljava/util/Collection;Ljava/util/Collection;Ljava/util/List;Lnet/minecraft/world/entity/ai/memory/MemoryMap;Lnet/minecraft/util/RandomSource;)V",
			at = @At("RETURN")
	)
	private void lithiumoxide$onFullInit(
			Collection<?> memoryTypes,
			Collection<?> sensors,
			List<?> activities,
			MemoryMap memoryMap,
			RandomSource random,
			CallbackInfo ci
	) {
		lithiumoxide$bindAndIndexAllMemories();
	}

	@Inject(method = "registerMemory(Lnet/minecraft/world/entity/ai/memory/MemoryModuleType;)V", at = @At("RETURN"))
	private void lithiumoxide$onRegisterMemory(MemoryModuleType<?> type, CallbackInfo ci) {
		final MemorySlot<?> slot = this.memories.get(type);
		if (slot != null) {
			lithiumoxide$markRegistered(type);
			final int bitId = ((MemoryModuleTypeBitAccess) type).lithiumoxide$getMemBitId();
			((MemorySlotTrackerAccess) slot).lithiumoxide$bindToBrain(this, bitId);
			lithiumoxide$onMemoryPresenceChanged(bitId, slot.hasValue());
			if (slot.hasValue() && slot.canExpire()) {
				final MemorySlotTrackerAccess access = (MemorySlotTrackerAccess) slot;
				if (!access.lithiumoxide$isInTimedList()) {
					access.lithiumoxide$setInTimedList(true);
					this.lithiumoxide$timedMemories.add(slot);
				}
			}
		}
		lithiumoxide$invalidateStructuralCache();
		this.lithiumoxide$needsStatusSync = true;
	}

	@Inject(method = "clearMemories()V", at = @At("RETURN"))
	private void lithiumoxide$onClearMemories(CallbackInfo ci) {
		this.lithiumoxide$presentLo = 0L;
		this.lithiumoxide$presentHi = 0L;
		final ArrayList<MemorySlot<?>> timed = this.lithiumoxide$timedMemories;
		for (int i = 0, n = timed.size(); i < n; i++) {
			((MemorySlotTrackerAccess) timed.get(i)).lithiumoxide$setInTimedList(false);
		}
		timed.clear();
	}

	@Inject(
			method = "addActivity(Lnet/minecraft/world/entity/schedule/Activity;Lcom/google/common/collect/ImmutableList;Ljava/util/Set;Ljava/util/Set;)V",
			at = @At("RETURN")
	)
	private void lithiumoxide$onAddActivity(
			Activity activity,
			ImmutableList<?> tasks,
			Set<?> requiredMemories,
			Set<?> memoriesToEraseWhenStopped,
			CallbackInfo ci
	) {
		lithiumoxide$invalidateStructuralCache();
		this.lithiumoxide$needsStatusSync = true;
	}

	@Inject(method = "removeAllBehaviors()V", at = @At("RETURN"))
	private void lithiumoxide$onRemoveAllBehaviors(CallbackInfo ci) {
		lithiumoxide$invalidateStructuralCache();
		this.lithiumoxide$runningAllBits = 0L;
		if (this.lithiumoxide$runningExtraBits != null) {
			this.lithiumoxide$runningExtraBits.clear();
		}
		this.lithiumoxide$needsStatusSync = false;
	}

	@Inject(method = "setCoreActivities(Ljava/util/Set;)V", at = @At("RETURN"))
	private void lithiumoxide$onSetCoreActivities(Set<Activity> coreActivities, CallbackInfo ci) {
		lithiumoxide$invalidateStructuralCache();
		this.lithiumoxide$needsStatusSync = true;
	}

	@Inject(method = "setActiveActivity(Lnet/minecraft/world/entity/schedule/Activity;)V", at = @At("RETURN"))
	private void lithiumoxide$onSetActiveActivity(Activity activity, CallbackInfo ci) {
		final BrainTaskCompiler.CompiledBrainTasks<E> current = this.lithiumoxide$compiled;
		if (current != null && current.matchesActiveActivities(this.activeActivities)) {
			return;
		}
		final BrainTaskCompiler.CompiledBrainTasks<E> cached = lithiumoxide$findCachedCompiled();
		if (cached != null) {
			this.lithiumoxide$compiled = cached;
			this.lithiumoxide$needsStatusSync = true;
			return;
		}
		this.lithiumoxide$compiled = null;
		this.lithiumoxide$needsStatusSync = true;
	}

	@Unique
	private void lithiumoxide$invalidateStructuralCache() {
		this.lithiumoxide$compiled = null;
		this.lithiumoxide$sharedAllTasks = null;
		this.lithiumoxide$sharedAllTaskKind = null;
		final BrainTaskCompiler.CompiledBrainTasks<E>[] cache = this.lithiumoxide$compiledCache;
		if (cache != null) {
			for (int i = 0; i < this.lithiumoxide$compiledCacheCount; i++) {
				cache[i] = null;
			}
		}
		this.lithiumoxide$compiledCacheCount = 0;
		this.lithiumoxide$compiledCacheCursor = 0;
	}

	@Unique
	private BrainTaskCompiler.CompiledBrainTasks<E> lithiumoxide$findCachedCompiled() {
		final BrainTaskCompiler.CompiledBrainTasks<E>[] cache = this.lithiumoxide$compiledCache;
		if (cache == null) {
			return null;
		}
		final Set<Activity> active = this.activeActivities;
		for (int i = 0, n = this.lithiumoxide$compiledCacheCount; i < n; i++) {
			final BrainTaskCompiler.CompiledBrainTasks<E> entry = cache[i];
			if (entry != null && entry.matchesActiveActivities(active)) {
				return entry;
			}
		}
		return null;
	}

	@Unique
	@SuppressWarnings("unchecked")
	private void lithiumoxide$putCachedCompiled(BrainTaskCompiler.CompiledBrainTasks<E> compiled) {
		BrainTaskCompiler.CompiledBrainTasks<E>[] cache = this.lithiumoxide$compiledCache;
		if (cache == null) {
			cache = new BrainTaskCompiler.CompiledBrainTasks[LITHIUMOXIDE$COMPILED_CACHE_CAPACITY];
			this.lithiumoxide$compiledCache = cache;
		}
		if (this.lithiumoxide$compiledCacheCount < LITHIUMOXIDE$COMPILED_CACHE_CAPACITY) {
			cache[this.lithiumoxide$compiledCacheCount++] = compiled;
		} else {
			cache[this.lithiumoxide$compiledCacheCursor] = compiled;
			this.lithiumoxide$compiledCacheCursor =
					(this.lithiumoxide$compiledCacheCursor + 1) & (LITHIUMOXIDE$COMPILED_CACHE_CAPACITY - 1);
		}
	}

	@Unique
	private void lithiumoxide$bindAndIndexAllMemories() {
		this.lithiumoxide$presentLo = 0L;
		this.lithiumoxide$presentHi = 0L;
		this.lithiumoxide$registeredLo = 0L;
		this.lithiumoxide$registeredHi = 0L;
		final ArrayList<MemorySlot<?>> timed = this.lithiumoxide$timedMemories;
		for (int i = 0, n = timed.size(); i < n; i++) {
			((MemorySlotTrackerAccess) timed.get(i)).lithiumoxide$setInTimedList(false);
		}
		timed.clear();

		for (Map.Entry<MemoryModuleType<?>, MemorySlot<?>> entry : this.memories.entrySet()) {
			final MemorySlot<?> slot = entry.getValue();
			lithiumoxide$markRegistered(entry.getKey());
			final int bitId = ((MemoryModuleTypeBitAccess) entry.getKey()).lithiumoxide$getMemBitId();
			final MemorySlotTrackerAccess access = (MemorySlotTrackerAccess) slot;
			access.lithiumoxide$bindToBrain(this, bitId);
			if (slot.hasValue()) {
				lithiumoxide$onMemoryPresenceChanged(bitId, true);
				if (slot.canExpire()) {
					access.lithiumoxide$setInTimedList(true);
					timed.add(slot);
				}
			}
		}
		lithiumoxide$invalidateStructuralCache();
		this.lithiumoxide$needsStatusSync = true;
	}

	@Override
	public void lithiumoxide$onMemoryPresenceChanged(int memBitId, boolean present) {
		if (memBitId < 0) {
			return;
		}
		if (memBitId < 64) {
			final long bit = 1L << memBitId;
			if (present) {
				this.lithiumoxide$presentLo |= bit;
			} else {
				this.lithiumoxide$presentLo &= ~bit;
			}
		} else if (memBitId < 128) {
			final long bit = 1L << (memBitId - 64);
			if (present) {
				this.lithiumoxide$presentHi |= bit;
			} else {
				this.lithiumoxide$presentHi &= ~bit;
			}
		}
	}

	@Override
	public void lithiumoxide$addTimedSlot(MemorySlot<?> slot) {
		this.lithiumoxide$timedMemories.add(slot);
	}

	@Override
	public long lithiumoxide$getPresentLo() {
		return this.lithiumoxide$presentLo;
	}

	@Override
	public long lithiumoxide$getPresentHi() {
		return this.lithiumoxide$presentHi;
	}

	@Override
	public long lithiumoxide$getRegisteredLo() {
		return this.lithiumoxide$registeredLo;
	}

	@Override
	public long lithiumoxide$getRegisteredHi() {
		return this.lithiumoxide$registeredHi;
	}

	@Unique
	private void lithiumoxide$markRegistered(MemoryModuleType<?> type) {
		final int bitId = ((MemoryModuleTypeBitAccess) type).lithiumoxide$getMemBitId();
		if (bitId < 0 || bitId >= 128) {
			return;
		}
		if (bitId < 64) {
			this.lithiumoxide$registeredLo |= 1L << bitId;
		} else {
			this.lithiumoxide$registeredHi |= 1L << (bitId - 64);
		}
	}

	@WrapMethod(method = "forgetOutdatedMemories()V")
	private void lithiumoxide$wrapForgetOutdatedMemories(Operation<Void> original) {
		final ArrayList<MemorySlot<?>> timed = this.lithiumoxide$timedMemories;
		for (int i = timed.size() - 1; i >= 0; i--) {
			final MemorySlot<?> slot = timed.get(i);
			final boolean hadValue = slot.hasValue();
			slot.tick();
			if (hadValue && !slot.hasValue()) {
				lithiumoxide$notifyLithiumMemoryModified();
			}
			if (!slot.hasValue() || !slot.canExpire()) {
				((MemorySlotTrackerAccess) slot).lithiumoxide$setInTimedList(false);
				final int last = timed.size() - 1;
				if (i != last) {
					timed.set(i, timed.get(last));
				}
				timed.remove(last);
			}
		}
	}

	@Unique
	private void lithiumoxide$notifyLithiumMemoryModified() {
		if (LITHIUM_ON_MEMORY_MODIFIED != null && LITHIUM_MOD_COUNTER_CLASS.isInstance(this)) {
			try {
				LITHIUM_ON_MEMORY_MODIFIED.invoke(this);
			} catch (Throwable ignored) {
			}
		}
	}

	@WrapMethod(method = "startEachNonRunningBehavior(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;)V")
	@SuppressWarnings("unchecked")
	private void lithiumoxide$wrapStartEachNonRunningBehavior(
			ServerLevel level,
			E body,
			Operation<Void> original
	) {
		final BrainTaskCompiler.CompiledBrainTasks<E> compiled = lithiumoxide$ensureCompiled();
		final BehaviorControl<? super E>[] activeTasks = compiled.activeTasks;
		final int len = activeTasks.length;
		if (len == 0) {
			return;
		}

		final int[] activeToAllIdx = compiled.activeToAllIdx;
		final MemoryRequirementMask[] activeMasks = compiled.activeMasks;
		final long gameTime = level.getGameTime();

		for (int i = 0; i < len; i++) {
			final int allIdx = activeToAllIdx[i];
			if (lithiumoxide$isRunningBitSet(allIdx)) {
				continue;
			}
			final MemoryRequirementMask mask = activeMasks[i];
			if (mask != null && !mask.matches(
					this.lithiumoxide$presentLo, this.lithiumoxide$presentHi,
					this.lithiumoxide$registeredLo, this.lithiumoxide$registeredHi)) {
				continue;
			}
			final BehaviorControl<? super E> task = activeTasks[i];
			if (task.tryStart(level, body, gameTime)
					&& this.lithiumoxide$compiled == compiled
					&& task.getStatus() == Behavior.Status.RUNNING) {
				lithiumoxide$setRunningBit(allIdx);
			}
		}
	}

	@WrapMethod(method = "tickEachRunningBehavior(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;)V")
	@SuppressWarnings("unchecked")
	private void lithiumoxide$wrapTickEachRunningBehavior(
			ServerLevel level,
			E body,
			Operation<Void> original
	) {
		final BrainTaskCompiler.CompiledBrainTasks<E> compiled = lithiumoxide$ensureCompiled();
		if (!lithiumoxide$hasRunningBits()) {
			return;
		}
		final long gameTime = level.getGameTime();
		final BehaviorControl<? super E>[] allTasks = compiled.allTasks;
		final byte[] allTaskKind = compiled.allTaskKind;

		long bits = this.lithiumoxide$runningAllBits;
		while (bits != 0L) {
			final int idx = Long.numberOfTrailingZeros(bits);
			final long bit = 1L << idx;
			bits &= ~bit;
			if (idx >= allTasks.length) {
				this.lithiumoxide$runningAllBits &= ~bit;
				continue;
			}
			final BehaviorControl<? super E> task = allTasks[idx];
			final boolean stillRunning;
			if (allTaskKind[idx] == BrainTaskCompiler.KIND_GATE) {
				final GateBehavior<? super E> g = (GateBehavior<? super E>) task;
				((GateBehaviorFastAccess<E>) g).lithiumoxide$tickOrStopFast(level, body, gameTime);
				stillRunning = g.getStatus() == Behavior.Status.RUNNING;
			} else {
				task.tickOrStop(level, body, gameTime);
				stillRunning = task.getStatus() == Behavior.Status.RUNNING;
			}
			if (this.lithiumoxide$compiled != compiled) {
				final BrainTaskCompiler.CompiledBrainTasks<E> next = lithiumoxide$ensureCompiled();
				if (next.allTasks != allTasks) {
					return;
				}
				bits &= this.lithiumoxide$runningAllBits;
			}
			if (!stillRunning) {
				this.lithiumoxide$runningAllBits &= ~bit;
			}
		}

		final BitSet extra = this.lithiumoxide$runningExtraBits;
		if (extra != null && !extra.isEmpty()) {
			for (int idx = extra.nextSetBit(64); idx >= 0; idx = extra.nextSetBit(idx + 1)) {
				if (idx >= allTasks.length) {
					extra.clear(idx);
					continue;
				}
				final BehaviorControl<? super E> task = allTasks[idx];
				final boolean stillRunning;
				if (allTaskKind[idx] == BrainTaskCompiler.KIND_GATE) {
					final GateBehavior<? super E> g = (GateBehavior<? super E>) task;
					((GateBehaviorFastAccess<E>) g).lithiumoxide$tickOrStopFast(level, body, gameTime);
					stillRunning = g.getStatus() == Behavior.Status.RUNNING;
				} else {
					task.tickOrStop(level, body, gameTime);
					stillRunning = task.getStatus() == Behavior.Status.RUNNING;
				}
				if (this.lithiumoxide$compiled != compiled) {
					final BrainTaskCompiler.CompiledBrainTasks<E> next = lithiumoxide$ensureCompiled();
					if (next.allTasks != allTasks) {
						return;
					}
				}
				if (!stillRunning) {
					extra.clear(idx);
				}
			}
		}
	}

	@WrapMethod(method = "stopAll(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;)V")
	@SuppressWarnings("unchecked")
	private void lithiumoxide$wrapStopAll(ServerLevel level, E body, Operation<Void> original) {
		final BrainTaskCompiler.CompiledBrainTasks<E> compiled = lithiumoxide$ensureCompiled();
		if (!lithiumoxide$hasRunningBits()) {
			return;
		}
		final long gameTime = body.level().getGameTime();
		final BehaviorControl<? super E>[] allTasks = compiled.allTasks;
		final byte[] allTaskKind = compiled.allTaskKind;

		long bits = this.lithiumoxide$runningAllBits;
		this.lithiumoxide$runningAllBits = 0L;
		while (bits != 0L) {
			final int idx = Long.numberOfTrailingZeros(bits);
			bits &= ~(1L << idx);
			if (idx < allTasks.length) {
				lithiumoxide$stopConcrete(allTasks[idx], allTaskKind[idx], level, body, gameTime);
			}
		}

		final BitSet extra = this.lithiumoxide$runningExtraBits;
		if (extra != null && !extra.isEmpty()) {
			for (int idx = extra.nextSetBit(64); idx >= 0; idx = extra.nextSetBit(idx + 1)) {
				if (idx < allTasks.length) {
					lithiumoxide$stopConcrete(allTasks[idx], allTaskKind[idx], level, body, gameTime);
				}
			}
			extra.clear();
		}
	}

	@Unique
	@SuppressWarnings("unchecked")
	private static <E extends LivingEntity> void lithiumoxide$stopConcrete(
			BehaviorControl<? super E> task,
			byte kind,
			ServerLevel level,
			E body,
			long gameTime
	) {
		if (kind == BrainTaskCompiler.KIND_GATE) {
			((GateBehaviorFastAccess<E>) task).lithiumoxide$doStopFast(level, body, gameTime);
		} else {
			task.doStop(level, body, gameTime);
		}
	}

	@WrapMethod(method = "getRunningBehaviors()Ljava/util/List;")
	private List<BehaviorControl<? super E>> lithiumoxide$wrapGetRunningBehaviors(
			Operation<List<BehaviorControl<? super E>>> original
	) {
		final BrainTaskCompiler.CompiledBrainTasks<E> compiled = lithiumoxide$ensureCompiled();
		if (!lithiumoxide$hasRunningBits()) {
			return new ObjectArrayList<>(0);
		}
		final BehaviorControl<? super E>[] allTasks = compiled.allTasks;
		final ObjectArrayList<BehaviorControl<? super E>> out = new ObjectArrayList<>();
		long bits = this.lithiumoxide$runningAllBits;
		while (bits != 0L) {
			final int idx = Long.numberOfTrailingZeros(bits);
			bits &= ~(1L << idx);
			if (idx < allTasks.length) {
				out.add(allTasks[idx]);
			}
		}
		final BitSet extra = this.lithiumoxide$runningExtraBits;
		if (extra != null && !extra.isEmpty()) {
			for (int idx = extra.nextSetBit(64); idx >= 0; idx = extra.nextSetBit(idx + 1)) {
				if (idx < allTasks.length) {
					out.add(allTasks[idx]);
				}
			}
		}
		return out;
	}

	@Unique
	private BrainTaskCompiler.CompiledBrainTasks<E> lithiumoxide$ensureCompiled() {
		BrainTaskCompiler.CompiledBrainTasks<E> compiled = this.lithiumoxide$compiled;
		if (compiled == null) {
			compiled = lithiumoxide$findCachedCompiled();
			if (compiled == null) {
				compiled = BrainTaskCompiler.compile(
						this.availableBehaviorsByPriority,
						this.activeActivities,
						this.lithiumoxide$sharedAllTasks,
						this.lithiumoxide$sharedAllTaskKind
				);
				this.lithiumoxide$sharedAllTasks = compiled.allTasks;
				this.lithiumoxide$sharedAllTaskKind = compiled.allTaskKind;
				lithiumoxide$putCachedCompiled(compiled);
			}
			this.lithiumoxide$compiled = compiled;
			this.lithiumoxide$needsStatusSync = true;
		}
		if (this.lithiumoxide$needsStatusSync) {
			this.lithiumoxide$needsStatusSync = false;
			lithiumoxide$syncRunningBits(compiled.allTasks, compiled.allTaskKind);
		}
		return compiled;
	}

	@Unique
	private void lithiumoxide$syncRunningBits(BehaviorControl<? super E>[] allTasks, byte[] allTaskKind) {
		this.lithiumoxide$runningAllBits = 0L;
		if (this.lithiumoxide$runningExtraBits != null) {
			this.lithiumoxide$runningExtraBits.clear();
		}
		for (int i = 0; i < allTasks.length; i++) {
			final BehaviorControl<? super E> task = allTasks[i];
			final boolean running = task.getStatus() == Behavior.Status.RUNNING;
			if (running) {
				lithiumoxide$setRunningBit(i);
			}
		}
	}

	@Unique
	private boolean lithiumoxide$hasRunningBits() {
		return this.lithiumoxide$runningAllBits != 0L
				|| (this.lithiumoxide$runningExtraBits != null && !this.lithiumoxide$runningExtraBits.isEmpty());
	}

	@Unique
	private boolean lithiumoxide$isRunningBitSet(int allIdx) {
		if (allIdx < 64) {
			return (this.lithiumoxide$runningAllBits & (1L << allIdx)) != 0L;
		}
		return this.lithiumoxide$runningExtraBits != null && this.lithiumoxide$runningExtraBits.get(allIdx);
	}

	@Unique
	private void lithiumoxide$setRunningBit(int allIdx) {
		if (allIdx < 64) {
			this.lithiumoxide$runningAllBits |= (1L << allIdx);
		} else {
			BitSet extra = this.lithiumoxide$runningExtraBits;
			if (extra == null) {
				extra = new BitSet();
				this.lithiumoxide$runningExtraBits = extra;
			}
			extra.set(allIdx);
		}
	}
}
