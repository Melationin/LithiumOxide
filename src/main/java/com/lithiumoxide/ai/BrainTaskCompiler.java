package com.lithiumoxide.ai;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.GateBehavior;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.behavior.declarative.MemoryCondition;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemorySlot;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.schedule.Activity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;

/**
 * Compiles a {@link net.minecraft.world.entity.ai.Brain}'s priority/activity task maps into
 * flat arrays with exact 64-bit memory-presence/absence precondition masks and OneShot flags.
 */
public final class BrainTaskCompiler {
	public static final byte KIND_NORMAL = 0;
	public static final byte KIND_ONESHOT = 1;

	public static final byte EXTRA_PRESENT = 1;
	public static final byte EXTRA_ABSENT = 2;

	private static final Logger LOGGER = LoggerFactory.getLogger("lithiumoxide");

	private static final Class<?> CLS_BB_1;
	private static final Field FLD_BB_1_RESOLVED;
	private static final Class<?> CLS_BB_2;
	private static final Field FLD_BB_2_WRAPPED;
	private static final Class<?> CLS_PURE_MEMORY_1;
	private static final Field FLD_PURE_MEMORY_COND;
	private static final Class<?> CLS_CONSTANT_1;
	private static final Class<?> CLS_TRIGGER_WRAPPER_1;
	private static final Class<?> CLS_INST_1;
	private static final Field FLD_INST_1_A;
	private static final Field FLD_INST_1_F;
	private static final Class<?> CLS_INST_2;
	private static final Field FLD_INST_2_T;
	private static final Class<?> CLS_INST_3;
	private static final Field FLD_INST_3_A;
	private static final Field FLD_INST_3_B;
	private static final Field FLD_INST_3_F;
	private static final Class<?> CLS_INST_4;
	private static final Field FLD_INST_4_1;
	private static final Field FLD_INST_4_2;
	private static final Field FLD_INST_4_3;
	private static final Field FLD_INST_4_F;
	private static final Class<?> CLS_INST_5;
	private static final Field FLD_INST_5_1;
	private static final Field FLD_INST_5_2;
	private static final Field FLD_INST_5_3;
	private static final Field FLD_INST_5_4;
	private static final Field FLD_INST_5_F;
	private static final boolean REFLECTION_READY;

	static {
		Class<?> bb1 = null, bb2 = null, pm1 = null, c1 = null, tw1 = null;
		Class<?> i1 = null, i2 = null, i3 = null, i4 = null, i5 = null;
		Field fBb1 = null, fBb2 = null, fPm = null;
		Field fI1a = null, fI1f = null, fI2t = null;
		Field fI3a = null, fI3b = null, fI3f = null;
		Field fI41 = null, fI42 = null, fI43 = null, fI4f = null;
		Field fI51 = null, fI52 = null, fI53 = null, fI54 = null, fI5f = null;
		boolean ok = false;
		try {
			final String p = "net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder";
			bb1 = Class.forName(p + "$1");
			fBb1 = bb1.getDeclaredField("val$resolvedBuilder");
			fBb1.setAccessible(true);

			bb2 = Class.forName(p + "$2");
			fBb2 = bb2.getDeclaredField("val$wrapped");
			fBb2.setAccessible(true);

			pm1 = Class.forName(p + "$PureMemory$1");
			fPm = pm1.getDeclaredField("val$condition");
			fPm.setAccessible(true);

			c1 = Class.forName(p + "$Constant$1");
			tw1 = Class.forName(p + "$TriggerWrapper$1");

			i1 = Class.forName(p + "$Instance$1");
			fI1a = i1.getDeclaredField("val$aTrigger");
			fI1f = i1.getDeclaredField("val$fTrigger");
			fI1a.setAccessible(true);
			fI1f.setAccessible(true);

			i2 = Class.forName(p + "$Instance$2");
			fI2t = i2.getDeclaredField("val$tTrigger");
			fI2t.setAccessible(true);

			i3 = Class.forName(p + "$Instance$3");
			fI3a = i3.getDeclaredField("val$aTrigger");
			fI3b = i3.getDeclaredField("val$bTrigger");
			fI3f = i3.getDeclaredField("val$fTrigger");
			fI3a.setAccessible(true);
			fI3b.setAccessible(true);
			fI3f.setAccessible(true);

			i4 = Class.forName(p + "$Instance$4");
			fI41 = i4.getDeclaredField("val$t1Trigger");
			fI42 = i4.getDeclaredField("val$t2Trigger");
			fI43 = i4.getDeclaredField("val$t3Trigger");
			fI4f = i4.getDeclaredField("val$fTrigger");
			fI41.setAccessible(true);
			fI42.setAccessible(true);
			fI43.setAccessible(true);
			fI4f.setAccessible(true);

			i5 = Class.forName(p + "$Instance$5");
			fI51 = i5.getDeclaredField("val$t1Trigger");
			fI52 = i5.getDeclaredField("val$t2Trigger");
			fI53 = i5.getDeclaredField("val$t3Trigger");
			fI54 = i5.getDeclaredField("val$t4Trigger");
			fI5f = i5.getDeclaredField("val$fTrigger");
			fI51.setAccessible(true);
			fI52.setAccessible(true);
			fI53.setAccessible(true);
			fI54.setAccessible(true);
			fI5f.setAccessible(true);
			ok = true;
		} catch (Throwable t) {
			LOGGER.warn("LithiumOxide BehaviorBuilder inspection unavailable; falling back to unmasked OneShot start checks", t);
		}
		CLS_BB_1 = bb1;
		FLD_BB_1_RESOLVED = fBb1;
		CLS_BB_2 = bb2;
		FLD_BB_2_WRAPPED = fBb2;
		CLS_PURE_MEMORY_1 = pm1;
		FLD_PURE_MEMORY_COND = fPm;
		CLS_CONSTANT_1 = c1;
		CLS_TRIGGER_WRAPPER_1 = tw1;
		CLS_INST_1 = i1;
		FLD_INST_1_A = fI1a;
		FLD_INST_1_F = fI1f;
		CLS_INST_2 = i2;
		FLD_INST_2_T = fI2t;
		CLS_INST_3 = i3;
		FLD_INST_3_A = fI3a;
		FLD_INST_3_B = fI3b;
		FLD_INST_3_F = fI3f;
		CLS_INST_4 = i4;
		FLD_INST_4_1 = fI41;
		FLD_INST_4_2 = fI42;
		FLD_INST_4_3 = fI43;
		FLD_INST_4_F = fI4f;
		CLS_INST_5 = i5;
		FLD_INST_5_1 = fI51;
		FLD_INST_5_2 = fI52;
		FLD_INST_5_3 = fI53;
		FLD_INST_5_4 = fI54;
		FLD_INST_5_F = fI5f;
		REFLECTION_READY = ok;
	}

	private BrainTaskCompiler() {
	}

	public static final class CompiledBrainTasks<E extends LivingEntity> {
		public final BehaviorControl<? super E>[] allTasks;
		public final BehaviorControl<? super E>[] activeTasks;
		public final int[] activeToAllIdx;
		public final long[] activeReqPresLo;
		public final long[] activeReqPresHi;
		public final long[] activeReqAbsLo;
		public final long[] activeReqAbsHi;
		public final int[][] activeExtraReqIds;
		public final byte[][] activeExtraReqModes;
		public final boolean hasAnyExtraReqs;
		public final boolean[] activeImpossible;
		public final byte[] activeTaskKind;

		CompiledBrainTasks(
				BehaviorControl<? super E>[] allTasks,
				BehaviorControl<? super E>[] activeTasks,
				int[] activeToAllIdx,
				long[] activeReqPresLo,
				long[] activeReqPresHi,
				long[] activeReqAbsLo,
				long[] activeReqAbsHi,
				int[][] activeExtraReqIds,
				byte[][] activeExtraReqModes,
				boolean hasAnyExtraReqs,
				boolean[] activeImpossible,
				byte[] activeTaskKind
		) {
			this.allTasks = allTasks;
			this.activeTasks = activeTasks;
			this.activeToAllIdx = activeToAllIdx;
			this.activeReqPresLo = activeReqPresLo;
			this.activeReqPresHi = activeReqPresHi;
			this.activeReqAbsLo = activeReqAbsLo;
			this.activeReqAbsHi = activeReqAbsHi;
			this.activeExtraReqIds = activeExtraReqIds;
			this.activeExtraReqModes = activeExtraReqModes;
			this.hasAnyExtraReqs = hasAnyExtraReqs;
			this.activeImpossible = activeImpossible;
			this.activeTaskKind = activeTaskKind;
		}
	}

	@SuppressWarnings("unchecked")
	public static <E extends LivingEntity> CompiledBrainTasks<E> compile(
			Map<Integer, Map<Activity, Set<BehaviorControl<? super E>>>> availableBehaviorsByPriority,
			Set<Activity> activeActivities,
			Map<MemoryModuleType<?>, MemorySlot<?>> memories
	) {
		final ArrayList<BehaviorControl<? super E>> allList = new ArrayList<>();
		final ArrayList<BehaviorControl<? super E>> activeList = new ArrayList<>();
		final ArrayList<Integer> activeIdxList = new ArrayList<>();

		for (Map<Activity, Set<BehaviorControl<? super E>>> byActivity : availableBehaviorsByPriority.values()) {
			for (Map.Entry<Activity, Set<BehaviorControl<? super E>>> entry : byActivity.entrySet()) {
				final boolean isActive = activeActivities.contains(entry.getKey());
				for (BehaviorControl<? super E> task : entry.getValue()) {
					final int allIdx = allList.size();
					allList.add(task);
					if (isActive) {
						activeList.add(task);
						activeIdxList.add(allIdx);
					}
				}
			}
		}

		final int allLen = allList.size();
		final int activeLen = activeList.size();
		final BehaviorControl<? super E>[] allTasks = allList.toArray(new BehaviorControl[allLen]);
		final BehaviorControl<? super E>[] activeTasks = activeList.toArray(new BehaviorControl[activeLen]);
		final int[] activeToAllIdx = new int[activeLen];
		final long[] reqPresLo = new long[activeLen];
		final long[] reqPresHi = new long[activeLen];
		final long[] reqAbsLo = new long[activeLen];
		final long[] reqAbsHi = new long[activeLen];
		final int[][] extraIds = new int[activeLen][];
		final byte[][] extraModes = new byte[activeLen][];
		final boolean[] impossible = new boolean[activeLen];
		final byte[] taskKind = new byte[activeLen];
		boolean anyExtra = false;

		final Reference2IntOpenHashMap<BehaviorControl<? super E>> activeIdentityCounts =
				new Reference2IntOpenHashMap<>(Math.max(8, activeLen * 2));
		for (int i = 0; i < activeLen; i++) {
			activeIdentityCounts.addTo(activeTasks[i], 1);
		}

		final MaskBuilder builder = new MaskBuilder();
		for (int i = 0; i < activeLen; i++) {
			activeToAllIdx[i] = activeIdxList.get(i);
			final BehaviorControl<? super E> task = activeTasks[i];
			if (task instanceof OneShot<?> && activeIdentityCounts.getInt(task) == 1) {
				taskKind[i] = KIND_ONESHOT;
			} else {
				taskKind[i] = KIND_NORMAL;
			}

			builder.reset();
			extractPreconditions(task, memories, builder);
			impossible[i] = builder.impossible;
			reqPresLo[i] = builder.presLo;
			reqPresHi[i] = builder.presHi;
			reqAbsLo[i] = builder.absLo;
			reqAbsHi[i] = builder.absHi;
			if (builder.extraCount > 0) {
				anyExtra = true;
				extraIds[i] = Arrays.copyOf(builder.extraIds, builder.extraCount);
				extraModes[i] = Arrays.copyOf(builder.extraModes, builder.extraCount);
			}
		}

		return new CompiledBrainTasks<>(
				allTasks,
				activeTasks,
				activeToAllIdx,
				reqPresLo,
				reqPresHi,
				reqAbsLo,
				reqAbsHi,
				anyExtra ? extraIds : null,
				anyExtra ? extraModes : null,
				anyExtra,
				impossible,
				taskKind
		);
	}

	private static void extractPreconditions(
			BehaviorControl<?> task,
			Map<MemoryModuleType<?>, MemorySlot<?>> memories,
			MaskBuilder out
	) {
		if (task instanceof Behavior<?> || task instanceof GateBehavior<?>) {
			final Map<MemoryModuleType<?>, MemoryStatus> entryCondition =
					((BehaviorEntryConditionAccess) task).lithiumoxide$getEntryCondition();
			if (entryCondition != null && !entryCondition.isEmpty()) {
				for (Map.Entry<MemoryModuleType<?>, MemoryStatus> e : entryCondition.entrySet()) {
					out.addCondition(e.getKey(), e.getValue(), memories);
				}
			}
			return;
		}
		if (REFLECTION_READY && task instanceof OneShot<?>) {
			extractOneShot(task, memories, out);
		}
	}

	private static void extractOneShot(
			Object oneShot,
			Map<MemoryModuleType<?>, MemorySlot<?>> memories,
			MaskBuilder out
	) {
		try {
			Object cur = oneShot;
			while (cur != null && CLS_BB_2.isInstance(cur)) {
				cur = FLD_BB_2_WRAPPED.get(cur);
			}
			if (cur != null && CLS_BB_1.isInstance(cur)) {
				final Object rootTrigger = FLD_BB_1_RESOLVED.get(cur);
				walkTrigger(rootTrigger, memories, out);
			}
		} catch (Throwable ignored) {
			out.stopExtracting();
		}
	}

	private static void walkTrigger(
			Object node,
			Map<MemoryModuleType<?>, MemorySlot<?>> memories,
			MaskBuilder out
	) throws IllegalAccessException {
		if (node == null || out.seenSideEffect) {
			return;
		}
		if (CLS_PURE_MEMORY_1.isInstance(node)) {
			final MemoryCondition<?, ?> cond = (MemoryCondition<?, ?>) FLD_PURE_MEMORY_COND.get(node);
			out.addCondition(cond.memory(), cond.condition(), memories);
			return;
		}
		if (CLS_CONSTANT_1.isInstance(node)) {
			return;
		}
		if (CLS_TRIGGER_WRAPPER_1.isInstance(node)) {
			out.seenSideEffect = true;
			return;
		}
		if (CLS_INST_2.isInstance(node)) {
			walkTrigger(FLD_INST_2_T.get(node), memories, out);
			return;
		}
		if (CLS_INST_1.isInstance(node)) {
			walkTrigger(FLD_INST_1_A.get(node), memories, out);
			walkTrigger(FLD_INST_1_F.get(node), memories, out);
			return;
		}
		if (CLS_INST_3.isInstance(node)) {
			walkTrigger(FLD_INST_3_A.get(node), memories, out);
			walkTrigger(FLD_INST_3_B.get(node), memories, out);
			walkTrigger(FLD_INST_3_F.get(node), memories, out);
			return;
		}
		if (CLS_INST_4.isInstance(node)) {
			walkTrigger(FLD_INST_4_1.get(node), memories, out);
			walkTrigger(FLD_INST_4_2.get(node), memories, out);
			walkTrigger(FLD_INST_4_3.get(node), memories, out);
			walkTrigger(FLD_INST_4_F.get(node), memories, out);
			return;
		}
		if (CLS_INST_5.isInstance(node)) {
			walkTrigger(FLD_INST_5_1.get(node), memories, out);
			walkTrigger(FLD_INST_5_2.get(node), memories, out);
			walkTrigger(FLD_INST_5_3.get(node), memories, out);
			walkTrigger(FLD_INST_5_4.get(node), memories, out);
			walkTrigger(FLD_INST_5_F.get(node), memories, out);
			return;
		}
		out.seenSideEffect = true;
	}

	private static final class MaskBuilder {
		long presLo;
		long presHi;
		long absLo;
		long absHi;
		int[] extraIds = new int[4];
		byte[] extraModes = new byte[4];
		int extraCount;
		boolean impossible;
		boolean seenSideEffect;

		void reset() {
			this.presLo = 0L;
			this.presHi = 0L;
			this.absLo = 0L;
			this.absHi = 0L;
			this.extraCount = 0;
			this.impossible = false;
			this.seenSideEffect = false;
		}

		void stopExtracting() {
			this.seenSideEffect = true;
		}

		void addCondition(
				MemoryModuleType<?> type,
				MemoryStatus status,
				Map<MemoryModuleType<?>, MemorySlot<?>> memories
		) {
			if (!memories.containsKey(type)) {
				this.impossible = true;
				return;
			}
			if (status == MemoryStatus.REGISTERED) {
				return;
			}
			final int bitId = ((MemoryModuleTypeBitAccess) type).lithiumoxide$getMemBitId();
			if (bitId < 64) {
				final long bit = 1L << bitId;
				if (status == MemoryStatus.VALUE_PRESENT) {
					this.presLo |= bit;
				} else {
					this.absLo |= bit;
				}
			} else if (bitId < 128) {
				final long bit = 1L << (bitId - 64);
				if (status == MemoryStatus.VALUE_PRESENT) {
					this.presHi |= bit;
				} else {
					this.absHi |= bit;
				}
			} else {
				if (this.extraCount == this.extraIds.length) {
					this.extraIds = Arrays.copyOf(this.extraIds, this.extraCount * 2);
					this.extraModes = Arrays.copyOf(this.extraModes, this.extraCount * 2);
				}
				this.extraIds[this.extraCount] = bitId;
				this.extraModes[this.extraCount] = status == MemoryStatus.VALUE_PRESENT ? EXTRA_PRESENT : EXTRA_ABSENT;
				this.extraCount++;
			}
		}
	}
}
