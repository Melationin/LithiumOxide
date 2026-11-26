package com.lithiumoxide.mixin.shape;

import com.lithiumoxide.LastSectionCacheAccess;
import com.lithiumoxide.shape.FastShapeLevelAccess;
import com.lithiumoxide.shape.FastShapeUpdaterAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.DebugLevelSource;
import net.minecraft.world.level.redstone.CollectingNeighborUpdater;
import net.minecraft.world.level.storage.WritableLevelData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ServerLevel.class)
public abstract class FastShapeServerLevelMixin extends Level implements FastShapeLevelAccess {
	@Unique
	private static final BlockState LITHIUMOXIDE$SHAPE_AIR = Blocks.AIR.defaultBlockState();
	@Unique
	private static final BlockState LITHIUMOXIDE$SHAPE_VOID_AIR = Blocks.VOID_AIR.defaultBlockState();

	@Shadow
	@Final
	private ServerChunkCache chunkSource;

	@Shadow
	public abstract MinecraftServer getServer();

	protected FastShapeServerLevelMixin(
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

	@Override
	public BlockState lithiumoxide$getBlockStateXYZ(int x, int y, int z) {
		if (this instanceof LastSectionCacheAccess cached) {
			return cached.lithiumoxide$getBlockStateXYZCached(x, y, z);
		}
		if (this.isOutsideBuildHeight(y)) {
			return LITHIUMOXIDE$SHAPE_VOID_AIR;
		}
		final int cx = x >> 4;
		final int cz = z >> 4;
		if (!ChunkPos.isValid(cx, cz)) {
			return LITHIUMOXIDE$SHAPE_VOID_AIR;
		}
		if (this.isDebug()) {
			BlockState debugState = null;
			if (y == 60) {
				debugState = Blocks.BARRIER.defaultBlockState();
			} else if (y == 70) {
				debugState = DebugLevelSource.getBlockStateFor(x, z);
			}
			return debugState == null ? LITHIUMOXIDE$SHAPE_AIR : debugState;
		}
		LevelChunk chunk = this.chunkSource.getChunkNow(cx, cz);
		if (chunk == null) {
			chunk = this.getChunk(cx, cz);
		}
		if (chunk.isEmpty()) {
			return LITHIUMOXIDE$SHAPE_VOID_AIR;
		}
		final LevelChunkSection[] sections = chunk.getSections();
		final int sectionIndex = this.getSectionIndex(y);
		if (sectionIndex < 0 || sectionIndex >= sections.length) {
			return LITHIUMOXIDE$SHAPE_VOID_AIR;
		}
		final LevelChunkSection section = sections[sectionIndex];
		if (section == null || section.hasOnlyAir()) {
			return LITHIUMOXIDE$SHAPE_AIR;
		}
		return section.getBlockState(x & 15, y & 15, z & 15);
	}

	@Override
	public void lithiumoxide$updateNeighbourShapes(BlockState state, BlockPos pos, int flags, int limit) {
		final CollectingNeighborUpdater updater = this.neighborUpdater;
		if (updater != null && this.getServer().isSameThread()) {
			((FastShapeUpdaterAccess) updater).lithiumoxide$updateNeighbourShapesXYZ(state, pos, flags, limit);
			return;
		}
		final BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
		for (int d = 0; d < 6; d++) {
			mpos.setWithOffset(pos, com.lithiumoxide.shape.ShapeDirections.ORDER[d]);
			this.neighborShapeChanged(com.lithiumoxide.shape.ShapeDirections.OPPOSITE[d], mpos, pos, state, flags, limit);
		}
	}
}
