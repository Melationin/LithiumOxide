package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.ShufflingListEntryMaskAccess;
import com.lithiumoxide.ai.ShufflingListFastAccess;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.behavior.ShufflingList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Comparator;
import java.util.List;

@Mixin(value = ShufflingList.class, priority = 1500)
public abstract class ShufflingListShuffleMixin<U> implements ShufflingListFastAccess {
	@Unique
	private static final Comparator<ShufflingList.WeightedEntry<?>> LITHIUMOXIDE$WEIGHT_COMPARATOR =
			Comparator.comparingDouble(entry -> ((ShufflingListEntryMaskAccess) entry).lithiumoxide$getRandWeight());

	@Shadow
	@Final
	protected List<ShufflingList.WeightedEntry<U>> entries;

	@Shadow
	@Final
	private RandomSource random;

	@Inject(
			method = "shuffle()Lnet/minecraft/world/entity/ai/behavior/ShufflingList;",
			at = @At("HEAD"),
			cancellable = true
	)
	@SuppressWarnings("unchecked")
	private void lithiumoxide$fastShuffle(CallbackInfoReturnable<ShufflingList<U>> cir) {
		this.lithiumoxide$shuffleDirect();
		cir.setReturnValue((ShufflingList<U>) (Object) this);
	}

	@Override
	public void lithiumoxide$shuffleDirect() {
		final List<ShufflingList.WeightedEntry<U>> list = this.entries;
		final int n = list.size();
		final RandomSource rng = this.random;
		for (int i = 0; i < n; i++) {
			((ShufflingListEntryMaskAccess) list.get(i)).lithiumoxide$setRandom(rng.nextFloat());
		}
		if (n > 16) {
			list.sort(LITHIUMOXIDE$WEIGHT_COMPARATOR);
			return;
		}

		// Stable insertion sort keeps equal weights in their original order.
		for (int i = 1; i < n; i++) {
			final var key = list.get(i);
			int j = i;
			while (j > 0) {
				final var prev = list.get(j - 1);
				if (LITHIUMOXIDE$WEIGHT_COMPARATOR.compare(prev, key) <= 0) {
					break;
				}
				list.set(j, prev);
				j--;
			}
			if (j != i) {
				list.set(j, key);
			}
		}
	}
}
