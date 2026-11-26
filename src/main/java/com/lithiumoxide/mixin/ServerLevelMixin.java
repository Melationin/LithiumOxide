package com.lithiumoxide.mixin;

import com.lithiumoxide.LastSectionCacheAccess;
import com.lithiumoxide.LithiumOxideStats;
import com.lithiumoxide.config.LithiumOxideConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.DebugLevelSource;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.WritableLevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin extends Level implements LastSectionCacheAccess {
	@Unique
	private static final BlockState LITHIUMOXIDE$AIR = Blocks.AIR.defaultBlockState();
	@Unique
	private static final BlockState LITHIUMOXIDE$VOID_AIR = Blocks.VOID_AIR.defaultBlockState();
	@Unique
	private static final FluidState LITHIUMOXIDE$EMPTY_FLUID = Fluids.EMPTY.defaultFluidState();

	@Unique
	private long lithiumoxide$lastSectionKey = Long.MIN_VALUE;
	@Unique
	private LevelChunkSection lithiumoxide$lastSection;
	@Unique
	private Thread lithiumoxide$mainThread;

	protected ServerLevelMixin(
			WritableLevelData levelData,
			ResourceKey<Level> dimension,
			RegistryAccess registryAccess,
			Holder<DimensionType> dimensionType,
			boolean isClientSide,
			boolean isDebug,
			long biomeZoomSeed,
			int maxChainedNeighborUpdates
	) {
		super(levelData, dimension, registryAccess, dimensionType, isClientSide, isDebug, biomeZoomSeed, maxChainedNeighborUpdates);
	}

	@Inject(method = "<init>", at = @At("RETURN"))
	private void lithiumoxide$onInit(CallbackInfo ci) {
		this.lithiumoxide$lastSectionKey = Long.MIN_VALUE;
		this.lithiumoxide$lastSection = null;
		this.lithiumoxide$mainThread = this.thread;
	}

	@Override
	public BlockState getBlockState(BlockPos pos) {
		final int x = pos.getX();
		final int y = pos.getY();
		final int z = pos.getZ();
		final long key = SectionPos.asLong(x >> 4, y >> 4, z >> 4);
		if (key == this.lithiumoxide$lastSectionKey) {
			final LevelChunkSection section = this.lithiumoxide$lastSection;
			if (section != null) {
				if (LithiumOxideConfig.DEBUG_STATS_ENABLED) {
					LithiumOxideStats.recordBlockHit();
				}
				if (section.hasOnlyAir()) {
					return LITHIUMOXIDE$AIR;
				}
				return section.getBlockState(x & 15, y & 15, z & 15);
			}
		}
		return this.lithiumoxide$getBlockStateSlow(x, y, z, key);
	}

	@Override
	public BlockState lithiumoxide$getBlockStateXYZCached(int x, int y, int z) {
		final long key = SectionPos.asLong(x >> 4, y >> 4, z >> 4);
		if (key == this.lithiumoxide$lastSectionKey) {
			final LevelChunkSection section = this.lithiumoxide$lastSection;
			if (section != null) {
				if (LithiumOxideConfig.DEBUG_STATS_ENABLED) {
					LithiumOxideStats.recordBlockHit();
				}
				if (section.hasOnlyAir()) {
					return LITHIUMOXIDE$AIR;
				}
				return section.getBlockState(x & 15, y & 15, z & 15);
			}
		}
		return this.lithiumoxide$getBlockStateSlow(x, y, z, key);
	}

	@Override
	public BlockState lithiumoxide$getBlockStateForCollisions(int x, int y, int z) {
		final long key = SectionPos.asLong(x >> 4, y >> 4, z >> 4);
		if (key == this.lithiumoxide$lastSectionKey) {
			final LevelChunkSection section = this.lithiumoxide$lastSection;
			if (section != null) {
				if (LithiumOxideConfig.DEBUG_STATS_ENABLED) {
					LithiumOxideStats.recordBlockHit();
				}
				if (section.hasOnlyAir()) {
					return LITHIUMOXIDE$AIR;
				}
				return section.getBlockState(x & 15, y & 15, z & 15);
			}
		}
		return this.lithiumoxide$getBlockStateForCollisionsSlow(x, y, z, key);
	}

	@Unique
	private BlockState lithiumoxide$getBlockStateForCollisionsSlow(int x, int y, int z, long key) {
		if (LithiumOxideConfig.DEBUG_STATS_ENABLED) {
			LithiumOxideStats.recordBlockMiss();
		}
		final int cx = x >> 4;
		final int cz = z >> 4;
		final BlockGetter chunkGetter = this.getChunkForCollisions(cx, cz);
		if (chunkGetter == null) {
			return null;
		}
		if (this.isOutsideBuildHeight(y)) {
			return LITHIUMOXIDE$VOID_AIR;
		}
		if (this.isDebug()) {
			return chunkGetter.getBlockState(new BlockPos(x, y, z));
		}
		if (chunkGetter instanceof LevelChunk chunk) {
			if (chunk.isEmpty()) {
				return LITHIUMOXIDE$VOID_AIR;
			}
			final LevelChunkSection[] sections = chunk.getSections();
			final int sectionIndex = this.getSectionIndex(y);
			if (sectionIndex < 0 || sectionIndex >= sections.length) {
				return LITHIUMOXIDE$VOID_AIR;
			}
			final LevelChunkSection section = sections[sectionIndex];
			if (section == null) {
				return LITHIUMOXIDE$AIR;
			}
			if (Thread.currentThread() == this.lithiumoxide$mainThread) {
				this.lithiumoxide$lastSectionKey = key;
				this.lithiumoxide$lastSection = section;
			} else if (LithiumOxideConfig.DEBUG_STATS_ENABLED) {
				LithiumOxideStats.recordBlockOffThread();
			}
			if (section.hasOnlyAir()) {
				return LITHIUMOXIDE$AIR;
			}
			return section.getBlockState(x & 15, y & 15, z & 15);
		}
		if (chunkGetter instanceof ChunkAccess chunkAccess) {
			final LevelChunkSection[] sections = chunkAccess.getSections();
			final int sectionIndex = this.getSectionIndex(y);
			if (sectionIndex < 0 || sectionIndex >= sections.length) {
				return LITHIUMOXIDE$VOID_AIR;
			}
			final LevelChunkSection section = sections[sectionIndex];
			if (section == null || section.hasOnlyAir()) {
				return LITHIUMOXIDE$AIR;
			}
			return section.getBlockState(x & 15, y & 15, z & 15);
		}
		return chunkGetter.getBlockState(new BlockPos(x, y, z));
	}

	@Unique
	private BlockState lithiumoxide$getBlockStateSlow(int x, int y, int z, long key) {
		if (LithiumOxideConfig.DEBUG_STATS_ENABLED) {
			LithiumOxideStats.recordBlockMiss();
		}
		if (this.isOutsideBuildHeight(y)) {
			return LITHIUMOXIDE$VOID_AIR;
		}
		final int cx = x >> 4;
		final int cz = z >> 4;
		if (!ChunkPos.isValid(cx, cz)) {
			return LITHIUMOXIDE$VOID_AIR;
		}
		if (this.isDebug()) {
			BlockState debugState = null;
			if (y == 60) {
				debugState = Blocks.BARRIER.defaultBlockState();
			} else if (y == 70) {
				debugState = DebugLevelSource.getBlockStateFor(x, z);
			}
			return debugState == null ? LITHIUMOXIDE$AIR : debugState;
		}
		final LevelChunk chunk = this.getChunk(cx, cz);
		if (chunk.isEmpty()) {
			return LITHIUMOXIDE$VOID_AIR;
		}
		final LevelChunkSection[] sections = chunk.getSections();
		final int sectionIndex = this.getSectionIndex(y);
		if (sectionIndex < 0 || sectionIndex >= sections.length) {
			return LITHIUMOXIDE$VOID_AIR;
		}
		final LevelChunkSection section = sections[sectionIndex];
		if (section == null) {
			return LITHIUMOXIDE$AIR;
		}
		if (Thread.currentThread() == this.lithiumoxide$mainThread) {
			this.lithiumoxide$lastSectionKey = key;
			this.lithiumoxide$lastSection = section;
		} else if (LithiumOxideConfig.DEBUG_STATS_ENABLED) {
			LithiumOxideStats.recordBlockOffThread();
		}
		if (section.hasOnlyAir()) {
			return LITHIUMOXIDE$AIR;
		}
		return section.getBlockState(x & 15, y & 15, z & 15);
	}

	@Override
	public FluidState getFluidState(BlockPos pos) {
		final int x = pos.getX();
		final int y = pos.getY();
		final int z = pos.getZ();
		final long key = SectionPos.asLong(x >> 4, y >> 4, z >> 4);
		if (key == this.lithiumoxide$lastSectionKey) {
			final LevelChunkSection section = this.lithiumoxide$lastSection;
			if (section != null) {
				if (LithiumOxideConfig.DEBUG_STATS_ENABLED) {
					LithiumOxideStats.recordFluidHit();
				}
				if (!section.hasFluid()) {
					return LITHIUMOXIDE$EMPTY_FLUID;
				}
				return section.getFluidState(x & 15, y & 15, z & 15);
			}
		}
		return this.lithiumoxide$getFluidStateSlow(pos, x, y, z, key);
	}

	@Unique
	private FluidState lithiumoxide$getFluidStateSlow(BlockPos pos, int x, int y, int z, long key) {
		if (LithiumOxideConfig.DEBUG_STATS_ENABLED) {
			LithiumOxideStats.recordFluidMiss();
		}
		if (this.isOutsideBuildHeight(y)) {
			return LITHIUMOXIDE$EMPTY_FLUID;
		}
		final int cx = x >> 4;
		final int cz = z >> 4;
		if (!ChunkPos.isValid(cx, cz)) {
			return LITHIUMOXIDE$EMPTY_FLUID;
		}
		if (this.isDebug()) {
			return super.getFluidState(pos);
		}
		final LevelChunk chunk = this.getChunk(cx, cz);
		if (chunk.isEmpty()) {
			return LITHIUMOXIDE$EMPTY_FLUID;
		}
		final LevelChunkSection[] sections = chunk.getSections();
		final int sectionIndex = this.getSectionIndex(y);
		if (sectionIndex < 0 || sectionIndex >= sections.length) {
			return LITHIUMOXIDE$EMPTY_FLUID;
		}
		final LevelChunkSection section = sections[sectionIndex];
		if (section == null) {
			return LITHIUMOXIDE$EMPTY_FLUID;
		}
		if (Thread.currentThread() == this.lithiumoxide$mainThread) {
			this.lithiumoxide$lastSectionKey = key;
			this.lithiumoxide$lastSection = section;
		} else if (LithiumOxideConfig.DEBUG_STATS_ENABLED) {
			LithiumOxideStats.recordFluidOffThread();
		}
		if (!section.hasFluid()) {
			return LITHIUMOXIDE$EMPTY_FLUID;
		}
		return section.getFluidState(x & 15, y & 15, z & 15);
	}

	@Override
	public void lithiumoxide$invalidateLastSection() {
		this.lithiumoxide$lastSectionKey = Long.MIN_VALUE;
		this.lithiumoxide$lastSection = null;
		if (LithiumOxideConfig.DEBUG_STATS_ENABLED) {
			LithiumOxideStats.recordInvalidation();
		}
	}

	@Inject(method = "unload(Lnet/minecraft/world/level/chunk/LevelChunk;)V", at = @At("HEAD"))
	private void lithiumoxide$onUnload(LevelChunk chunk, CallbackInfo ci) {
		this.lithiumoxide$invalidateLastSection();
	}

	@Inject(method = "close()V", at = @At("HEAD"))
	private void lithiumoxide$onClose(CallbackInfo ci) {
		this.lithiumoxide$invalidateLastSection();
	}
}
