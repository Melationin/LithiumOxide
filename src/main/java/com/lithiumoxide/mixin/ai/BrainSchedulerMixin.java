package com.lithiumoxide.mixin.ai;

import com.google.common.collect.ImmutableList;
import com.lithiumoxide.ai.AiConfig;
import com.lithiumoxide.ai.BrainMemoryTrackerAccess;
import com.lithiumoxide.ai.BrainTaskCompiler;
import com.lithiumoxide.ai.MemoryModuleTypeBitAccess;
import com.lithiumoxide.ai.MemorySlotTrackerAccess;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.datafixers.util.Pair;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.memory.MemoryMap;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemorySlot;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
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
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Mixin(value = Brain.class, priority = 1500)
public abstract class BrainSchedulerMixin<E extends LivingEntity> implements BrainMemoryTrackerAccess {
	@Unique
	private static final Logger LITHIUMOXIDE$LOGGER = LoggerFactory.getLogger("lithiumoxide");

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

	@Shadow
	public abstract List<BehaviorControl<? super E>> getRunningBehaviors();

	@Unique
	private final ArrayList<MemorySlot<?>> lithiumoxide$timedMemories = new ArrayList<>(4);

	@Unique
	private long lithiumoxide$presentLo;

	@Unique
	private long lithiumoxide$presentHi;

	@Unique
	private long[] lithiumoxide$presentExtra;

	@Unique
	private BrainTaskCompiler.CompiledBrainTasks<E> lithiumoxide$compiled;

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
		this.lithiumoxide$compiled = null;
		this.lithiumoxide$needsStatusSync = true;
	}

	@Inject(method = "clearMemories()V", at = @At("RETURN"))
	private void lithiumoxide$onClearMemories(CallbackInfo ci) {
		this.lithiumoxide$presentLo = 0L;
		this.lithiumoxide$presentHi = 0L;
		if (this.lithiumoxide$presentExtra != null) {
			Arrays.fill(this.lithiumoxide$presentExtra, 0L);
		}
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
		this.lithiumoxide$compiled = null;
		this.lithiumoxide$needsStatusSync = true;
	}

	@Inject(method = "removeAllBehaviors()V", at = @At("RETURN"))
	private void lithiumoxide$onRemoveAllBehaviors(CallbackInfo ci) {
		this.lithiumoxide$compiled = null;
		this.lithiumoxide$runningAllBits = 0L;
		if (this.lithiumoxide$runningExtraBits != null) {
			this.lithiumoxide$runningExtraBits.clear();
		}
		this.lithiumoxide$needsStatusSync = false;
	}

	@Inject(method = "setActiveActivity(Lnet/minecraft/world/entity/schedule/Activity;)V", at = @At("RETURN"))
	private void lithiumoxide$onSetActiveActivity(Activity activity, CallbackInfo ci) {
		this.lithiumoxide$compiled = null;
		this.lithiumoxide$needsStatusSync = true;
	}

	@Unique
	private void lithiumoxide$bindAndIndexAllMemories() {
		this.lithiumoxide$presentLo = 0L;
		this.lithiumoxide$presentHi = 0L;
		if (this.lithiumoxide$presentExtra != null) {
			Arrays.fill(this.lithiumoxide$presentExtra, 0L);
		}
		final ArrayList<MemorySlot<?>> timed = this.lithiumoxide$timedMemories;
		for (int i = 0, n = timed.size(); i < n; i++) {
			((MemorySlotTrackerAccess) timed.get(i)).lithiumoxide$setInTimedList(false);
		}
		timed.clear();

		for (Map.Entry<MemoryModuleType<?>, MemorySlot<?>> entry : this.memories.entrySet()) {
			final MemorySlot<?> slot = entry.getValue();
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
		this.lithiumoxide$compiled = null;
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
		} else {
			final int word = (memBitId - 128) >> 6;
			final long bit = 1L << (memBitId & 63);
			long[] extra = this.lithiumoxide$presentExtra;
			if (extra == null || word >= extra.length) {
				if (!present) {
					return;
				}
				extra = extra == null ? new long[word + 1] : Arrays.copyOf(extra, word + 1);
				this.lithiumoxide$presentExtra = extra;
			}
			if (present) {
				extra[word] |= bit;
			} else {
				extra[word] &= ~bit;
			}
		}
	}

	@Override
	public void lithiumoxide$addTimedSlot(MemorySlot<?> slot) {
		this.lithiumoxide$timedMemories.add(slot);
	}

	@WrapMethod(method = "forgetOutdatedMemories()V")
	private void lithiumoxide$wrapForgetOutdatedMemories(Operation<Void> original) {
		if (!AiConfig.isFastBrainSchedulerEnabled()) {
			original.call();
			return;
		}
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
		if (!AiConfig.isFastBrainSchedulerEnabled()) {
			this.lithiumoxide$needsStatusSync = true;
			original.call(level, body);
			return;
		}
		final BrainTaskCompiler.CompiledBrainTasks<E> compiled = lithiumoxide$ensureCompiled();
		final BehaviorControl<? super E>[] activeTasks = compiled.activeTasks;
		final int len = activeTasks.length;
		if (len == 0) {
			return;
		}

		final int[] activeToAllIdx = compiled.activeToAllIdx;
		final long[] reqPresLo = compiled.activeReqPresLo;
		final long[] reqPresHi = compiled.activeReqPresHi;
		final long[] reqAbsLo = compiled.activeReqAbsLo;
		final long[] reqAbsHi = compiled.activeReqAbsHi;
		final boolean[] impossible = compiled.activeImpossible;
		final byte[] taskKind = compiled.activeTaskKind;
		final boolean hasAnyExtra = compiled.hasAnyExtraReqs;
		final int[][] extraIds = compiled.activeExtraReqIds;
		final byte[][] extraModes = compiled.activeExtraReqModes;

		final long gameTime = level.getGameTime();
		long presLo = this.lithiumoxide$presentLo;
		long presHi = this.lithiumoxide$presentHi;

		for (int i = 0; i < len; i++) {
			if (impossible[i]) {
				continue;
			}
			final int allIdx = activeToAllIdx[i];
			if (lithiumoxide$isRunningBitSet(allIdx)) {
				continue;
			}
			final long pLo = reqPresLo[i];
			final long pHi = reqPresHi[i];
			final long aLo = reqAbsLo[i];
			final long aHi = reqAbsHi[i];
			if (((presLo & pLo) != pLo)
					|| ((presHi & pHi) != pHi)
					|| ((presLo & aLo) != 0L)
					|| ((presHi & aHi) != 0L)) {
				continue;
			}
			if (hasAnyExtra && extraIds[i] != null && !lithiumoxide$checkExtraReqs(extraIds[i], extraModes[i])) {
				continue;
			}

			final BehaviorControl<? super E> task = activeTasks[i];
			if (taskKind[i] == BrainTaskCompiler.KIND_ONESHOT) {
				((OneShot<? super E>) task).trigger(level, body, gameTime);
			} else {
				if (task.tryStart(level, body, gameTime)
						&& this.lithiumoxide$compiled == compiled
						&& task.getStatus() == Behavior.Status.RUNNING) {
					lithiumoxide$setRunningBit(allIdx);
				}
			}
			presLo = this.lithiumoxide$presentLo;
			presHi = this.lithiumoxide$presentHi;
		}
	}

	@WrapMethod(method = "tickEachRunningBehavior(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;)V")
	private void lithiumoxide$wrapTickEachRunningBehavior(
			ServerLevel level,
			E body,
			Operation<Void> original
	) {
		if (!AiConfig.isFastBrainSchedulerEnabled()) {
			if (lithiumoxide$hasRunningBits()) {
				final List<BehaviorControl<? super E>> trackedByOrig = this.getRunningBehaviors();
				original.call(level, body);
				lithiumoxide$tickRemainingBitsNotIn(level, body, trackedByOrig);
			} else {
				original.call(level, body);
			}
			this.lithiumoxide$needsStatusSync = true;
			return;
		}

		final BrainTaskCompiler.CompiledBrainTasks<E> compiled = lithiumoxide$ensureCompiled();
		if (!lithiumoxide$hasRunningBits()) {
			return;
		}
		final long gameTime = level.getGameTime();
		final BehaviorControl<? super E>[] allTasks = compiled.allTasks;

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
			task.tickOrStop(level, body, gameTime);
			if (this.lithiumoxide$compiled != compiled) {
				lithiumoxide$ensureCompiled();
				return;
			}
			if (task.getStatus() != Behavior.Status.RUNNING) {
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
				task.tickOrStop(level, body, gameTime);
				if (this.lithiumoxide$compiled != compiled) {
					lithiumoxide$ensureCompiled();
					return;
				}
				if (task.getStatus() != Behavior.Status.RUNNING) {
					extra.clear(idx);
				}
			}
		}
	}

	@WrapMethod(method = "stopAll(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;)V")
	private void lithiumoxide$wrapStopAll(ServerLevel level, E body, Operation<Void> original) {
		if (!AiConfig.isFastBrainSchedulerEnabled()) {
			if (lithiumoxide$hasRunningBits()) {
				final List<BehaviorControl<? super E>> origRunning = this.getRunningBehaviors();
				final BrainTaskCompiler.CompiledBrainTasks<E> compiled = lithiumoxide$ensureCompiled();
				final long gameTime = body.level().getGameTime();
				for (BehaviorControl<? super E> task : compiled.allTasks) {
					if (task.getStatus() == Behavior.Status.RUNNING && !origRunning.contains(task)) {
						task.doStop(level, body, gameTime);
					}
				}
				this.lithiumoxide$runningAllBits = 0L;
				if (this.lithiumoxide$runningExtraBits != null) {
					this.lithiumoxide$runningExtraBits.clear();
				}
			}
			original.call(level, body);
			return;
		}

		final BrainTaskCompiler.CompiledBrainTasks<E> compiled = lithiumoxide$ensureCompiled();
		if (!lithiumoxide$hasRunningBits()) {
			return;
		}
		final long gameTime = body.level().getGameTime();
		final BehaviorControl<? super E>[] allTasks = compiled.allTasks;

		long bits = this.lithiumoxide$runningAllBits;
		this.lithiumoxide$runningAllBits = 0L;
		while (bits != 0L) {
			final int idx = Long.numberOfTrailingZeros(bits);
			bits &= ~(1L << idx);
			if (idx < allTasks.length) {
				allTasks[idx].doStop(level, body, gameTime);
			}
		}

		final BitSet extra = this.lithiumoxide$runningExtraBits;
		if (extra != null && !extra.isEmpty()) {
			for (int idx = extra.nextSetBit(64); idx >= 0; idx = extra.nextSetBit(idx + 1)) {
				if (idx < allTasks.length) {
					allTasks[idx].doStop(level, body, gameTime);
				}
			}
			extra.clear();
		}
	}

	@WrapMethod(method = "getRunningBehaviors()Ljava/util/List;")
	private List<BehaviorControl<? super E>> lithiumoxide$wrapGetRunningBehaviors(
			Operation<List<BehaviorControl<? super E>>> original
	) {
		if (!AiConfig.isFastBrainSchedulerEnabled()) {
			return original.call();
		}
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
	private void lithiumoxide$tickRemainingBitsNotIn(
			ServerLevel level,
			E body,
			List<BehaviorControl<? super E>> alreadyTicked
	) {
		final BrainTaskCompiler.CompiledBrainTasks<E> compiled = lithiumoxide$ensureCompiled();
		final BehaviorControl<? super E>[] allTasks = compiled.allTasks;
		final long gameTime = level.getGameTime();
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
			if (!alreadyTicked.contains(task) && task.getStatus() == Behavior.Status.RUNNING) {
				task.tickOrStop(level, body, gameTime);
			}
			if (task.getStatus() != Behavior.Status.RUNNING) {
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
				if (!alreadyTicked.contains(task) && task.getStatus() == Behavior.Status.RUNNING) {
					task.tickOrStop(level, body, gameTime);
				}
				if (task.getStatus() != Behavior.Status.RUNNING) {
					extra.clear(idx);
				}
			}
		}
	}

	@Unique
	private BrainTaskCompiler.CompiledBrainTasks<E> lithiumoxide$ensureCompiled() {
		BrainTaskCompiler.CompiledBrainTasks<E> compiled = this.lithiumoxide$compiled;
		if (compiled == null) {
			compiled = BrainTaskCompiler.compile(this.availableBehaviorsByPriority, this.activeActivities, this.memories);
			this.lithiumoxide$compiled = compiled;
			this.lithiumoxide$needsStatusSync = true;
		}
		if (this.lithiumoxide$needsStatusSync) {
			this.lithiumoxide$needsStatusSync = false;
			lithiumoxide$syncRunningBits(compiled.allTasks);
		}
		return compiled;
	}

	@Unique
	private void lithiumoxide$syncRunningBits(BehaviorControl<? super E>[] allTasks) {
		this.lithiumoxide$runningAllBits = 0L;
		if (this.lithiumoxide$runningExtraBits != null) {
			this.lithiumoxide$runningExtraBits.clear();
		}
		for (int i = 0; i < allTasks.length; i++) {
			if (allTasks[i].getStatus() == Behavior.Status.RUNNING) {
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

	@Unique
	private boolean lithiumoxide$checkExtraReqs(int[] ids, byte[] modes) {
		final long[] extra = this.lithiumoxide$presentExtra;
		for (int i = 0; i < ids.length; i++) {
			final int bitId = ids[i];
			final int word = (bitId - 128) >> 6;
			final boolean isPresent = extra != null && word < extra.length && (extra[word] & (1L << (bitId & 63))) != 0L;
			final boolean needPresent = modes[i] == BrainTaskCompiler.EXTRA_PRESENT;
			if (isPresent != needPresent) {
				return false;
			}
		}
		return true;
	}

	@Override
	public boolean lithiumoxide$verifyMemoryMasks() {
		long expLo = 0L;
		long expHi = 0L;
		long[] expExtra = null;
		boolean ok = true;

		for (Map.Entry<MemoryModuleType<?>, MemorySlot<?>> entry : this.memories.entrySet()) {
			final MemorySlot<?> slot = entry.getValue();
			final int bitId = ((MemoryModuleTypeBitAccess) entry.getKey()).lithiumoxide$getMemBitId();
			if (slot.hasValue()) {
				if (bitId < 64) {
					expLo |= (1L << bitId);
				} else if (bitId < 128) {
					expHi |= (1L << (bitId - 64));
				} else {
					final int word = (bitId - 128) >> 6;
					if (expExtra == null || word >= expExtra.length) {
						expExtra = expExtra == null ? new long[word + 1] : Arrays.copyOf(expExtra, word + 1);
					}
					expExtra[word] |= (1L << (bitId & 63));
				}
				if (slot.canExpire() && !this.lithiumoxide$timedMemories.contains(slot)) {
					LITHIUMOXIDE$LOGGER.error("LithiumOxide Brain timedMemories missing expiring slot bitId={}", bitId);
					ok = false;
				}
			}
		}

		if (this.lithiumoxide$presentLo != expLo || this.lithiumoxide$presentHi != expHi) {
			LITHIUMOXIDE$LOGGER.error(
					"LithiumOxide Brain mask mismatch lo={}/{} hi={}/{}",
					this.lithiumoxide$presentLo, expLo, this.lithiumoxide$presentHi, expHi
			);
			ok = false;
		}
		if (expExtra != null) {
			for (int w = 0; w < expExtra.length; w++) {
				final long actual = this.lithiumoxide$presentExtra != null && w < this.lithiumoxide$presentExtra.length
						? this.lithiumoxide$presentExtra[w] : 0L;
				if (actual != expExtra[w]) {
					LITHIUMOXIDE$LOGGER.error("LithiumOxide Brain extra mask mismatch word={}", w);
					ok = false;
				}
			}
		}
		for (int i = 0, n = this.lithiumoxide$timedMemories.size(); i < n; i++) {
			final MemorySlot<?> slot = this.lithiumoxide$timedMemories.get(i);
			if (!((MemorySlotTrackerAccess) slot).lithiumoxide$isInTimedList()) {
				LITHIUMOXIDE$LOGGER.error("LithiumOxide Brain timedMemories slot missing inTimedList flag");
				ok = false;
			}
		}
		return ok;
	}
}
