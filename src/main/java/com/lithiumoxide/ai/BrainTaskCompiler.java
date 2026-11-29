package com.lithiumoxide.ai;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.GateBehavior;
import net.minecraft.world.entity.schedule.Activity;

import java.util.ArrayList;
import java.util.Map;
import java.util.Set;

/**
 * Flattens a {@link net.minecraft.world.entity.ai.Brain}'s priority/activity task maps into flat
 * arrays for the active activity set, so the scheduler iterates an array instead of walking
 * {@code TreeMap -> Map -> HashSet} every tick.
 *
 * <p>Memory preconditions are not part of this table: they are evaluated once per behavior
 * instance by {@link MemoryRequirementMask} inside {@code hasRequiredMemories}.
 */
public final class BrainTaskCompiler {
	public static final byte KIND_OTHER = 0;
	public static final byte KIND_GATE = 1;

	private BrainTaskCompiler() {
	}

	public static final class CompiledBrainTasks<E extends LivingEntity> {
		public final Activity[] activeSnapshot;
		public final BehaviorControl<? super E>[] allTasks;
		public final byte[] allTaskKind;
		public final BehaviorControl<? super E>[] activeTasks;
		public final int[] activeToAllIdx;
		public final MemoryRequirementMask[] activeMasks;

		CompiledBrainTasks(
				Activity[] activeSnapshot,
				BehaviorControl<? super E>[] allTasks,
				byte[] allTaskKind,
				BehaviorControl<? super E>[] activeTasks,
				int[] activeToAllIdx,
				MemoryRequirementMask[] activeMasks
		) {
			this.activeSnapshot = activeSnapshot;
			this.allTasks = allTasks;
			this.allTaskKind = allTaskKind;
			this.activeTasks = activeTasks;
			this.activeToAllIdx = activeToAllIdx;
			this.activeMasks = activeMasks;
		}

		public boolean matchesActiveActivities(Set<Activity> active) {
			final Activity[] snap = this.activeSnapshot;
			final int n = snap.length;
			if (active.size() != n) {
				return false;
			}
			if (n == 2) {
				return active.contains(snap[0]) && active.contains(snap[1]);
			}
			if (n == 1) {
				return active.contains(snap[0]);
			}
			for (int i = 0; i < n; i++) {
				if (!active.contains(snap[i])) {
					return false;
				}
			}
			return true;
		}
	}

	@SuppressWarnings("unchecked")
	public static <E extends LivingEntity> CompiledBrainTasks<E> compile(
			Map<Integer, Map<Activity, Set<BehaviorControl<? super E>>>> availableBehaviorsByPriority,
			Set<Activity> activeActivities,
			BehaviorControl<? super E>[] sharedAllTasks,
			byte[] sharedAllTaskKind
	) {
		final Activity[] activeSnapshot = activeActivities.toArray(new Activity[0]);
		final ArrayList<BehaviorControl<? super E>> allList = sharedAllTasks == null ? new ArrayList<>() : null;
		final ArrayList<BehaviorControl<? super E>> activeList = new ArrayList<>();
		final ArrayList<Integer> activeIdxList = new ArrayList<>();
		int allIdxCounter = 0;

		for (Map<Activity, Set<BehaviorControl<? super E>>> byActivity : availableBehaviorsByPriority.values()) {
			for (Map.Entry<Activity, Set<BehaviorControl<? super E>>> entry : byActivity.entrySet()) {
				final boolean isActive = activeActivities.contains(entry.getKey());
				for (BehaviorControl<? super E> task : entry.getValue()) {
					final int allIdx = allIdxCounter++;
					if (allList != null) {
						allList.add(task);
					}
					if (isActive) {
						activeList.add(task);
						activeIdxList.add(allIdx);
					}
				}
			}
		}

		final BehaviorControl<? super E>[] allTasks;
		final byte[] allTaskKind;
		if (allList != null) {
			allTasks = allList.toArray(new BehaviorControl[allList.size()]);
			allTaskKind = classifyKinds(allTasks);
		} else if (allIdxCounter == sharedAllTasks.length) {
			allTasks = sharedAllTasks;
			allTaskKind = sharedAllTaskKind;
		} else {
			final ArrayList<BehaviorControl<? super E>> rebuilt = new ArrayList<>(allIdxCounter);
			for (Map<Activity, Set<BehaviorControl<? super E>>> byActivity : availableBehaviorsByPriority.values()) {
				for (Set<BehaviorControl<? super E>> set : byActivity.values()) {
					rebuilt.addAll(set);
				}
			}
			allTasks = rebuilt.toArray(new BehaviorControl[rebuilt.size()]);
			allTaskKind = classifyKinds(allTasks);
		}

		final int activeLen = activeList.size();
		final BehaviorControl<? super E>[] activeTasks = activeList.toArray(new BehaviorControl[activeLen]);
		final int[] activeToAllIdx = new int[activeLen];
		final MemoryRequirementMask[] activeMasks = new MemoryRequirementMask[activeLen];
		for (int i = 0; i < activeLen; i++) {
			activeToAllIdx[i] = activeIdxList.get(i);
			activeMasks[i] = MemoryRequirementMask.of(activeTasks[i]);
		}

		return new CompiledBrainTasks<>(
				activeSnapshot, allTasks, allTaskKind, activeTasks, activeToAllIdx, activeMasks);
	}

	private static byte[] classifyKinds(BehaviorControl<?>[] allTasks) {
		final byte[] kinds = new byte[allTasks.length];
		for (int i = 0; i < allTasks.length; i++) {
			kinds[i] = allTasks[i] instanceof GateBehavior<?> ? KIND_GATE : KIND_OTHER;
		}
		return kinds;
	}
}
