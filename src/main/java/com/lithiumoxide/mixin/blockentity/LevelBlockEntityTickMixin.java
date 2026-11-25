package com.lithiumoxide.mixin.blockentity;

import com.lithiumoxide.blockentity.BlockEntityConfig;
import com.lithiumoxide.blockentity.CompactingBlockEntityIterator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Replaces {@code blockEntityTickers.iterator()} inside {@link Level#tickBlockEntities()} with
 * {@link CompactingBlockEntityIterator} so bulk ticker removals compact in {@code O(N)} time.
 *
 * <p>Redirecting only {@code List.iterator()} preserves vanilla loop control flow and avoids any
 * Mixin conflicts with Lithium ({@code chunk_tickable.LevelMixin}, {@code sleeping.LevelMixin}),
 * Fabric Carpet ({@code Level_tickMixin}), and Carpet TIS Addition ({@code WorldMixin}).
 */
@Mixin(Level.class)
public abstract class LevelBlockEntityTickMixin {
	@Redirect(
			method = "tickBlockEntities()V",
			at = @At(
					value = "INVOKE",
					target = "Ljava/util/List;iterator()Ljava/util/Iterator;"
			)
	)
	private Iterator<TickingBlockEntity> lithiumoxide$compactBlockEntityTickers(List<TickingBlockEntity> list) {
		if (BlockEntityConfig.isEnabled() && list instanceof ArrayList<TickingBlockEntity> arrayList) {
			return new CompactingBlockEntityIterator(arrayList);
		}
		return list.iterator();
	}
}
