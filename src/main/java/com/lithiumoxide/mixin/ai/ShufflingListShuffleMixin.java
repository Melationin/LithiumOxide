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
			(a, b) -> Double.compare(
					((ShufflingListEntryMaskAccess) a).lithiumoxide$getRandWeight(),
					((ShufflingListEntryMaskAccess) b).lithiumoxide$getRandWeight()
			);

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
		if (n == 0) {
			return;
		}
		final RandomSource rng = this.random;
		if (n == 1) {
			((ShufflingListEntryMaskAccess) list.get(0)).lithiumoxide$setRandom(rng.nextFloat());
			return;
		}
		for (int i = 0; i < n; i++) {
			((ShufflingListEntryMaskAccess) list.get(i)).lithiumoxide$setRandom(rng.nextFloat());
		}
		if (n == 2) {
			final ShufflingList.WeightedEntry<U> a = list.get(0);
			final ShufflingList.WeightedEntry<U> b = list.get(1);
			if (Double.compare(
					((ShufflingListEntryMaskAccess) a).lithiumoxide$getRandWeight(),
					((ShufflingListEntryMaskAccess) b).lithiumoxide$getRandWeight()
			) > 0) {
				list.set(0, b);
				list.set(1, a);
			}
		} else if (n <= 16) {
			for (int i = 1; i < n; i++) {
				final ShufflingList.WeightedEntry<U> key = list.get(i);
				final double keyWeight = ((ShufflingListEntryMaskAccess) key).lithiumoxide$getRandWeight();
				int j = i - 1;
				ShufflingList.WeightedEntry<U> prev = list.get(j);
				if (Double.compare(((ShufflingListEntryMaskAccess) prev).lithiumoxide$getRandWeight(), keyWeight) > 0) {
					list.set(j + 1, prev);
					j--;
					while (j >= 0) {
						prev = list.get(j);
						if (Double.compare(((ShufflingListEntryMaskAccess) prev).lithiumoxide$getRandWeight(), keyWeight) > 0) {
							list.set(j + 1, prev);
							j--;
						} else {
							break;
						}
					}
					list.set(j + 1, key);
				}
			}
		} else {
			list.sort(LITHIUMOXIDE$WEIGHT_COMPARATOR);
		}
	}
}
