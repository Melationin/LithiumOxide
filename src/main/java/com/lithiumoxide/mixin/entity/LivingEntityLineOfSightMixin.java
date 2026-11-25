package com.lithiumoxide.mixin.entity;

import com.lithiumoxide.entity.EntityConfig;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LivingEntity.class)
public abstract class LivingEntityLineOfSightMixin {
	private static final double MAX_LOS_DISTANCE = 128.0;
	private static final double MAX_LOS_DISTANCE_SQ = MAX_LOS_DISTANCE * MAX_LOS_DISTANCE;

	@Unique
	private static final ThreadLocal<BlockPos.MutableBlockPos> LITHIUMOXIDE_LOS_POS =
			ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

	@WrapMethod(
			method = "hasLineOfSight(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/level/ClipContext$Block;Lnet/minecraft/world/level/ClipContext$Fluid;D)Z"
	)
	private boolean lithiumoxide$fastHasLineOfSight(
			Entity target,
			ClipContext.Block blockMode,
			ClipContext.Fluid fluidMode,
			double yTarget,
			Operation<Boolean> original
	) {
		if (!EntityConfig.isFastLineOfSightEnabled()) {
			return original.call(target, blockMode, fluidMode, yTarget);
		}
		final LivingEntity self = (LivingEntity) (Object) this;
		final Level level = self.level();
		if (target.level() != level) {
			return false;
		}

		final double fx = self.getX();
		final double fy = self.getEyeY();
		final double fz = self.getZ();
		final double tx = target.getX();
		final double tz = target.getZ();

		final double dx = tx - fx;
		final double dy = yTarget - fy;
		final double dz = tz - fz;
		final double distSq = dx * dx + dy * dy + dz * dz;
		if (distSq > MAX_LOS_DISTANCE_SQ && Math.sqrt(distSq) > MAX_LOS_DISTANCE) {
			return false;
		}

		if (Double.compare(fx, tx) == 0 && Double.compare(fy, yTarget) == 0 && Double.compare(fz, tz) == 0) {
			return true;
		}

		if (blockMode == ClipContext.Block.COLLIDER && fluidMode == ClipContext.Fluid.NONE
				&& lithiumoxide$trySameBlockEmptyCollision(level, fx, fy, fz, tx, yTarget, tz)) {
			return true;
		}

		return original.call(target, blockMode, fluidMode, yTarget);
	}

	@Unique
	private static boolean lithiumoxide$trySameBlockEmptyCollision(
			Level level,
			double fx, double fy, double fz,
			double tx, double yTarget, double tz
	) {
		final double toX = Mth.lerp(-1.0E-7, tx, fx);
		final double toY = Mth.lerp(-1.0E-7, yTarget, fy);
		final double toZ = Mth.lerp(-1.0E-7, tz, fz);
		final double fromX = Mth.lerp(-1.0E-7, fx, tx);
		final double fromY = Mth.lerp(-1.0E-7, fy, yTarget);
		final double fromZ = Mth.lerp(-1.0E-7, fz, tz);
		final int bx = Mth.floor(fromX);
		final int by = Mth.floor(fromY);
		final int bz = Mth.floor(fromZ);
		if (bx == Mth.floor(toX)
				&& by == Mth.floor(toY)
				&& bz == Mth.floor(toZ)
				&& lithiumoxide$staysInSingleBlock(fromX, fromY, fromZ, toX, toY, toZ)) {
			final BlockPos.MutableBlockPos pos = LITHIUMOXIDE_LOS_POS.get().set(bx, by, bz);
			return lithiumoxide$isUnconditionalEmptyCollision(level.getBlockState(pos), level, pos);
		}
		return false;
	}

	@Unique
	private static boolean lithiumoxide$staysInSingleBlock(
			double fromX, double fromY, double fromZ,
			double toX, double toY, double toZ
	) {
		final double dx = toX - fromX;
		final double dy = toY - fromY;
		final double dz = toZ - fromZ;
		final int sx = Mth.sign(dx);
		final int sy = Mth.sign(dy);
		final int sz = Mth.sign(dz);
		final double invX = sx == 0 ? Double.MAX_VALUE : (double) sx / dx;
		final double invY = sy == 0 ? Double.MAX_VALUE : (double) sy / dy;
		final double invZ = sz == 0 ? Double.MAX_VALUE : (double) sz / dz;
		final double tMaxX = invX * (sx > 0 ? 1.0 - Mth.frac(fromX) : Mth.frac(fromX));
		final double tMaxY = invY * (sy > 0 ? 1.0 - Mth.frac(fromY) : Mth.frac(fromY));
		final double tMaxZ = invZ * (sz > 0 ? 1.0 - Mth.frac(fromZ) : Mth.frac(fromZ));
		return tMaxX > 1.0 && tMaxY > 1.0 && tMaxZ > 1.0;
	}

	@Unique
	private static boolean lithiumoxide$isUnconditionalEmptyCollision(BlockState state, Level level, BlockPos pos) {
		if (state.isAir()) {
			return true;
		}
		final Block block = state.getBlock();
		return !block.hasDynamicShape()
				&& !(block instanceof LiquidBlock)
				&& !(block instanceof PowderSnowBlock)
				&& !(block instanceof ScaffoldingBlock)
				&& state.getCollisionShape(level, pos).isEmpty();
	}
}
