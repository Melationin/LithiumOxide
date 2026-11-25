package com.lithiumoxide.mixin.piston;

import com.lithiumoxide.piston.PistonBaseBridge;
import com.lithiumoxide.piston.PistonConfig;
import com.lithiumoxide.piston.PistonSignalHelper;
import com.lithiumoxide.piston.PistonStructureHelper;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.SignalGetter;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Applies allocation-free and inlined signal checking, extend checks, event execution,
 * and structure movement on {@link PistonBaseBlock} without altering vanilla logic or order.
 */
@Mixin(PistonBaseBlock.class)
public abstract class PistonBaseBlockAllocMixin implements PistonBaseBridge {
	@Shadow
	@Final
	private boolean isSticky;

	@Override
	public boolean lithiumoxide$isSticky() {
		return this.isSticky;
	}

	@WrapMethod(method = "getNeighborSignal(Lnet/minecraft/world/level/SignalGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z")
	private boolean lithiumoxide$wrapGetNeighborSignal(
			SignalGetter signalGetter,
			BlockPos pos,
			Direction pushDirection,
			Operation<Boolean> original
	) {
		if (PistonConfig.isPistonAllocInlineEnabled()) {
			return PistonSignalHelper.getNeighborSignal(signalGetter, pos, pushDirection);
		}
		return original.call(signalGetter, pos, pushDirection);
	}

	@WrapMethod(method = "checkIfExtend(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V")
	private void lithiumoxide$wrapCheckIfExtend(
			Level level,
			BlockPos pos,
			BlockState state,
			Operation<Void> original
	) {
		if (PistonConfig.isPistonAllocInlineEnabled()
				&& level instanceof ServerLevel serverLevel
				&& serverLevel.getServer().isSameThread()) {
			PistonStructureHelper.checkIfExtend((PistonBaseBlock) (Object) this, level, pos, state);
			return;
		}
		original.call(level, pos, state);
	}

	@WrapMethod(method = "triggerEvent(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;II)Z")
	private boolean lithiumoxide$wrapTriggerEvent(
			BlockState state,
			Level level,
			BlockPos pos,
			int b0,
			int b1,
			Operation<Boolean> original
	) {
		if (PistonConfig.isPistonAllocInlineEnabled()
				&& level instanceof ServerLevel serverLevel
				&& serverLevel.getServer().isSameThread()) {
			return PistonStructureHelper.triggerEvent((PistonBaseBlock) (Object) this, state, level, pos, b0, b1);
		}
		return original.call(state, level, pos, b0, b1);
	}

	@WrapMethod(method = "moveBlocks(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;Z)Z")
	private boolean lithiumoxide$wrapMoveBlocks(
			Level level,
			BlockPos pistonPos,
			Direction facing,
			boolean extending,
			Operation<Boolean> original
	) {
		if (PistonConfig.isPistonAllocInlineEnabled()
				&& level instanceof ServerLevel serverLevel
				&& serverLevel.getServer().isSameThread()) {
			return PistonStructureHelper.moveBlocks((PistonBaseBlock) (Object) this, level, pistonPos, facing, extending);
		}
		return original.call(level, pistonPos, facing, extending);
	}
}
