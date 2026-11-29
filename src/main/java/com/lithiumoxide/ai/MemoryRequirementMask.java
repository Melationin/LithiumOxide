package com.lithiumoxide.ai;

import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;

import java.util.Map;

/**
 * Precomputed 128-bit form of a {@code Behavior}/{@code GateBehavior} entry condition.
 *
 * <p>Built once per behavior instance from the (final, immutable) {@code entryCondition} map:
 * {@code VALUE_PRESENT} requirements become the {@code pres} bits, {@code VALUE_ABSENT}
 * requirements become the {@code abs} bits, {@code REGISTERED} requirements become the
 * {@code reg} bits. Evaluating it against a {@code Brain}'s presence/registration bitmasks is
 * four AND operations, replacing a per-tick map walk.
 *
 * <p>{@link #build} returns {@code null} when the condition cannot be expressed (memory bit IDs
 * past 128, or an unknown status), in which case the caller simply leaves the vanilla check in
 * place.
 */
public final class MemoryRequirementMask {
	private final long presLo;
	private final long presHi;
	private final long absLo;
	private final long absHi;
	private final long regLo;
	private final long regHi;

	private MemoryRequirementMask(long presLo, long presHi, long absLo, long absHi, long regLo, long regHi) {
		this.presLo = presLo;
		this.presHi = presHi;
		this.absLo = absLo;
		this.absHi = absHi;
		this.regLo = regLo;
		this.regHi = regHi;
	}

	public static MemoryRequirementMask build(Map<MemoryModuleType<?>, MemoryStatus> entryCondition) {
		if (entryCondition == null || entryCondition.isEmpty()) {
			return new MemoryRequirementMask(0L, 0L, 0L, 0L, 0L, 0L);
		}
		long presLo = 0L, presHi = 0L, absLo = 0L, absHi = 0L, regLo = 0L, regHi = 0L;
		for (Map.Entry<MemoryModuleType<?>, MemoryStatus> entry : entryCondition.entrySet()) {
			final int bitId = ((MemoryModuleTypeBitAccess) entry.getKey()).lithiumoxide$getMemBitId();
			if (bitId < 0 || bitId >= 128) {
				return null;
			}
			final long bit = bitId < 64 ? (1L << bitId) : (1L << (bitId - 64));
			final boolean low = bitId < 64;
			final MemoryStatus status = entry.getValue();
			if (status == MemoryStatus.VALUE_PRESENT) {
				if (low) {
					presLo |= bit;
				} else {
					presHi |= bit;
				}
			} else if (status == MemoryStatus.VALUE_ABSENT) {
				if (low) {
					absLo |= bit;
				} else {
					absHi |= bit;
				}
			} else if (status == MemoryStatus.REGISTERED) {
				if (low) {
					regLo |= bit;
				} else {
					regHi |= bit;
				}
			} else {
				return null;
			}
		}
		return new MemoryRequirementMask(presLo, presHi, absLo, absHi, regLo, regHi);
	}

	/**
	 * Builds the mask for a task that exposes its declared entry condition, or {@code null} when the
	 * task does not expose one (behavior-builder tasks) or the condition cannot be encoded.
	 */
	public static MemoryRequirementMask of(Object task) {
		if (!(task instanceof BehaviorEntryConditionAccess access)) {
			return null;
		}
		return build(access.lithiumoxide$getEntryCondition());
	}

	/**
	 * Evaluates the mask. {@code present}/{@code registered} are the brain's 128-bit bitmasks.
	 */
	public boolean matches(long presentLo, long presentHi, long registeredLo, long registeredHi) {
		return (presentLo & this.presLo) == this.presLo
				&& (presentHi & this.presHi) == this.presHi
				&& (presentLo & this.absLo) == 0L
				&& (presentHi & this.absHi) == 0L
				&& (registeredLo & this.absLo) == this.absLo
				&& (registeredHi & this.absHi) == this.absHi
				&& (registeredLo & this.regLo) == this.regLo
				&& (registeredHi & this.regHi) == this.regHi;
	}
}
