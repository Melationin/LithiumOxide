package com.lithiumoxide.mixin.entity;

import com.lithiumoxide.entity.EntityCollisionCacheAccess;
import com.lithiumoxide.entity.EntityCollisionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

@Mixin(value = Entity.class, priority = 1100)
public abstract class EntityCollisionCacheMixin implements EntityCollisionCacheAccess {
	@Shadow
	private Level level;
	@Shadow
	public Optional<BlockPos> mainSupportingBlockPos;
	@Shadow
	private boolean onGroundNoBlocks;

	@Shadow
	public abstract AABB getBoundingBox();

	@Shadow
	public abstract float maxUpStep();

	@Shadow
	public abstract boolean onGround();

	@Shadow
	public abstract Vec3 position();

	@Unique
	private long lithiumoxide$lastBlockerY = Long.MIN_VALUE;
	@Unique
	private long lithiumoxide$lastBlockerX = Long.MIN_VALUE;
	@Unique
	private long lithiumoxide$lastHeadBlockerX = Long.MIN_VALUE;
	@Unique
	private long lithiumoxide$lastBlockerZ = Long.MIN_VALUE;
	@Unique
	private long lithiumoxide$lastHeadBlockerZ = Long.MIN_VALUE;
	@Unique
	private long lithiumoxide$lastCeilingBlocker = Long.MIN_VALUE;

	@Inject(
			method = "collide(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;",
			at = @At("HEAD"),
			cancellable = true
	)
	private void lithiumoxide$fastCollide(Vec3 movement, CallbackInfoReturnable<Vec3> cir) {
		final Level lvl = this.level;
		if (lvl == null || lvl.isDebug()) {
			return;
		}
		final Entity self = (Entity) (Object) this;
		cir.setReturnValue(EntityCollisionHelper.collide(
				self,
				this,
				lvl,
				this.getBoundingBox(),
				movement,
				this.maxUpStep(),
				this.onGround()
		));
	}

	@Inject(
			method = "checkSupportingBlock(ZLnet/minecraft/world/phys/Vec3;)V",
			at = @At("HEAD"),
			cancellable = true
	)
	private void lithiumoxide$fastCheckSupportingBlock(boolean onGround, Vec3 movement, CallbackInfo ci) {
		final Level lvl = this.level;
		if (lvl == null || lvl.isDebug()) {
			return;
		}
		if (!onGround) {
			this.onGroundNoBlocks = false;
			if (this.mainSupportingBlockPos.isPresent()) {
				this.mainSupportingBlockPos = Optional.empty();
			}
			ci.cancel();
			return;
		}

		final Entity self = (Entity) (Object) this;
		final AABB box = this.getBoundingBox();
		final Vec3 pos = this.position();
		final double checkMinY = box.minY - 1.0E-6;
		final double checkMaxY = box.minY;

		long packed = EntityCollisionHelper.findSupportingBlockPacked(
				lvl, self, pos.x, pos.y, pos.z,
				box.minX, checkMinY, box.minZ,
				box.maxX, checkMaxY, box.maxZ
		);

		if (packed != Long.MIN_VALUE) {
			this.lithiumoxide$updateSupportingBlockPos(packed);
			this.onGroundNoBlocks = false;
		} else if (this.onGroundNoBlocks) {
			if (this.mainSupportingBlockPos.isPresent()) {
				this.mainSupportingBlockPos = Optional.empty();
			}
			this.onGroundNoBlocks = true;
		} else if (movement != null) {
			packed = EntityCollisionHelper.findSupportingBlockPacked(
					lvl, self, pos.x, pos.y, pos.z,
					box.minX - movement.x, checkMinY, box.minZ - movement.z,
					box.maxX - movement.x, checkMaxY, box.maxZ - movement.z
			);
			if (packed != Long.MIN_VALUE) {
				this.lithiumoxide$updateSupportingBlockPos(packed);
				this.onGroundNoBlocks = false;
			} else {
				if (this.mainSupportingBlockPos.isPresent()) {
					this.mainSupportingBlockPos = Optional.empty();
				}
				this.onGroundNoBlocks = true;
			}
		} else {
			// Matches vanilla: when !found.isPresent() && !onGroundNoBlocks && movement == null,
			// mainSupportingBlockPos is left unchanged and onGroundNoBlocks becomes true.
			this.onGroundNoBlocks = true;
		}

		ci.cancel();
	}

	@Unique
	private void lithiumoxide$updateSupportingBlockPos(long packed) {
		final int bx = BlockPos.getX(packed);
		final int by = BlockPos.getY(packed);
		final int bz = BlockPos.getZ(packed);
		final Optional<BlockPos> current = this.mainSupportingBlockPos;
		if (current.isPresent()) {
			final BlockPos p = current.get();
			if (p.getX() == bx && p.getY() == by && p.getZ() == bz) {
				return;
			}
		}
		this.mainSupportingBlockPos = Optional.of(new BlockPos(bx, by, bz));
	}

	@Override
	public long lithiumoxide$getLastBlockerY() {
		return this.lithiumoxide$lastBlockerY;
	}

	@Override
	public void lithiumoxide$setLastBlockerY(long packedPos) {
		this.lithiumoxide$lastBlockerY = packedPos;
	}

	@Override
	public long lithiumoxide$getLastBlockerX() {
		return this.lithiumoxide$lastBlockerX;
	}

	@Override
	public void lithiumoxide$setLastBlockerX(long packedPos) {
		this.lithiumoxide$lastBlockerX = packedPos;
	}

	@Override
	public long lithiumoxide$getLastHeadBlockerX() {
		return this.lithiumoxide$lastHeadBlockerX;
	}

	@Override
	public void lithiumoxide$setLastHeadBlockerX(long packedPos) {
		this.lithiumoxide$lastHeadBlockerX = packedPos;
	}

	@Override
	public long lithiumoxide$getLastBlockerZ() {
		return this.lithiumoxide$lastBlockerZ;
	}

	@Override
	public void lithiumoxide$setLastBlockerZ(long packedPos) {
		this.lithiumoxide$lastBlockerZ = packedPos;
	}

	@Override
	public long lithiumoxide$getLastHeadBlockerZ() {
		return this.lithiumoxide$lastHeadBlockerZ;
	}

	@Override
	public void lithiumoxide$setLastHeadBlockerZ(long packedPos) {
		this.lithiumoxide$lastHeadBlockerZ = packedPos;
	}

	@Override
	public long lithiumoxide$getLastCeilingBlocker() {
		return this.lithiumoxide$lastCeilingBlocker;
	}

	@Override
	public void lithiumoxide$setLastCeilingBlocker(long packedPos) {
		this.lithiumoxide$lastCeilingBlocker = packedPos;
	}
}
