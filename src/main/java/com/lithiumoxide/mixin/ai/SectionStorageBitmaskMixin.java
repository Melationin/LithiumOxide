package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.PoiColumnMask;
import com.lithiumoxide.ai.PoiManagerBitmaskAccess;
import com.lithiumoxide.ai.PoiSectionBitmaskAccess;
import com.lithiumoxide.ai.PoiTypeBitmaskTable;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiSection;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import com.mojang.serialization.Codec;
import net.minecraft.world.level.chunk.storage.ChunkIOErrorReporter;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;

@Mixin(SectionStorage.class)
public abstract class SectionStorageBitmaskMixin<R, P> implements PoiManagerBitmaskAccess {
	@Shadow
	@Final
	private static Logger LOGGER;

	@Shadow
	@Final
	private Long2ObjectMap<Optional<R>> storage;

	@Shadow
	@Final
	private RegistryAccess registryAccess;

	@Shadow
	@Final
	protected LevelHeightAccessor levelHeightAccessor;

	@Shadow
	protected abstract Optional<R> get(long sectionKey);

	@Shadow
	protected abstract Optional<R> getOrLoad(long sectionKey);

	@Shadow
	private static long getKey(ChunkPos chunkPos, int sectionY) {
		throw new AssertionError();
	}

	@Shadow
	private void unpackChunk(ChunkPos chunkPos) {
	}

	@Unique
	private PoiTypeBitmaskTable lithiumoxide$typeTable;

	@Unique
	private Long2ObjectOpenHashMap<PoiColumnMask> lithiumoxide$columnMasks;

	@Unique
	private int lithiumoxide$minSectionY;

	@Unique
	private int lithiumoxide$maxSectionY;

	@Unique
	private int lithiumoxide$sectionsCount;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void lithiumoxide$onInit(
			SimpleRegionStorage simpleRegionStorage,
			Codec<P> codec,
			Function<R, P> packer,
			BiFunction<P, Runnable, R> unpacker,
			Function<Runnable, R> factory,
			RegistryAccess registryAccess,
			ChunkIOErrorReporter errorReporter,
			LevelHeightAccessor levelHeightAccessor,
			CallbackInfo ci
	) {
		if (!((Object) this instanceof PoiManager)) {
			return;
		}
		this.lithiumoxide$typeTable = new PoiTypeBitmaskTable(this.registryAccess);
		this.lithiumoxide$columnMasks = new Long2ObjectOpenHashMap<>();
		this.lithiumoxide$minSectionY = this.levelHeightAccessor.getMinSectionY();
		this.lithiumoxide$maxSectionY = this.levelHeightAccessor.getMaxSectionY();
		this.lithiumoxide$sectionsCount = this.lithiumoxide$maxSectionY - this.lithiumoxide$minSectionY + 1;
	}

	@Inject(
			method = "unpackChunk(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/chunk/storage/SectionStorage$PackedChunk;)V",
			at = @At("RETURN")
	)
	private void lithiumoxide$onUnpackChunk(
			ChunkPos chunkPos,
			@Coerce Object packedChunk,
			CallbackInfo ci
	) {
		if (this.lithiumoxide$columnMasks == null) {
			return;
		}
		lithiumoxide$rebuildColumnMask(chunkPos.x(), chunkPos.z());
	}

	@Inject(method = "getOrCreate(J)Ljava/lang/Object;", at = @At("RETURN"))
	private void lithiumoxide$onGetOrCreate(long sectionKey, CallbackInfoReturnable<R> cir) {
		if (this.lithiumoxide$columnMasks == null) {
			return;
		}
		final PoiSection section = (PoiSection) cir.getReturnValue();
		if (section == null) {
			return;
		}
		final int cx = SectionPos.x(sectionKey);
		final int cy = SectionPos.y(sectionKey);
		final int cz = SectionPos.z(sectionKey);
		final int yIdx = cy - this.lithiumoxide$minSectionY;
		if (yIdx < 0 || yIdx >= this.lithiumoxide$sectionsCount) {
			return;
		}
		final long colKey = ChunkPos.pack(cx, cz);
		PoiColumnMask column = this.lithiumoxide$columnMasks.get(colKey);
		if (column == null || column == PoiColumnMask.EMPTY) {
			column = new PoiColumnMask(this.lithiumoxide$sectionsCount);
			this.lithiumoxide$columnMasks.put(colKey, column);
			final ChunkPos chunkPos = new ChunkPos(cx, cz);
			for (int i = 0; i < this.lithiumoxide$sectionsCount; i++) {
				final Optional<R> opt = this.storage.get(getKey(chunkPos, this.lithiumoxide$minSectionY + i));
				if (opt != null && opt.isPresent()) {
					final PoiSection existing = (PoiSection) opt.get();
					column.sections[i] = existing;
					((PoiSectionBitmaskAccess) existing).lithiumoxide$bindToColumn(this.lithiumoxide$typeTable, column, i);
				}
			}
		}
		if (column.sections[yIdx] != section || !((PoiSectionBitmaskAccess) section).lithiumoxide$isBound()) {
			column.sections[yIdx] = section;
			((PoiSectionBitmaskAccess) section).lithiumoxide$bindToColumn(this.lithiumoxide$typeTable, column, yIdx);
		}
	}

	@Unique
	private PoiColumnMask lithiumoxide$rebuildColumnMask(int cx, int cz) {
		final ChunkPos chunkPos = new ChunkPos(cx, cz);
		PoiColumnMask column = null;
		final int minSecY = this.lithiumoxide$minSectionY;
		final int count = this.lithiumoxide$sectionsCount;
		for (int i = 0; i < count; i++) {
			final Optional<R> opt = this.storage.get(getKey(chunkPos, minSecY + i));
			if (opt != null && opt.isPresent()) {
				if (column == null) {
					column = new PoiColumnMask(count);
				}
				final PoiSection section = (PoiSection) opt.get();
				column.sections[i] = section;
				((PoiSectionBitmaskAccess) section).lithiumoxide$bindToColumn(this.lithiumoxide$typeTable, column, i);
			}
		}
		if (column == null) {
			column = PoiColumnMask.EMPTY;
		}
		this.lithiumoxide$columnMasks.put(ChunkPos.pack(cx, cz), column);
		return column;
	}

	@Override
	public PoiTypeBitmaskTable lithiumoxide$getTypeBitmaskTable() {
		return this.lithiumoxide$typeTable;
	}

	@Override
	public PoiColumnMask lithiumoxide$getOrLoadColumnMask(int cx, int cz) {
		final long colKey = ChunkPos.pack(cx, cz);
		PoiColumnMask column = this.lithiumoxide$columnMasks.get(colKey);
		if (column != null) {
			return column;
		}
		this.unpackChunk(new ChunkPos(cx, cz));
		column = this.lithiumoxide$columnMasks.get(colKey);
		if (column != null) {
			return column;
		}
		return lithiumoxide$rebuildColumnMask(cx, cz);
	}

	@Override
	public int lithiumoxide$getMinSectionY() {
		return this.lithiumoxide$minSectionY;
	}

	@Override
	public int lithiumoxide$getMaxSectionY() {
		return this.lithiumoxide$maxSectionY;
	}

	@Override
	public int lithiumoxide$getSectionsCount() {
		return this.lithiumoxide$sectionsCount;
	}

	@Override
	public PoiRecord lithiumoxide$getPoiRecord(BlockPos pos) {
		final Optional<R> opt = this.getOrLoad(SectionPos.asLong(pos));
		if (opt == null || opt.isEmpty()) {
			return null;
		}
		return ((PoiSectionBitmaskAccess) opt.get()).lithiumoxide$getRecord(pos);
	}

	@Override
	public boolean lithiumoxide$verifyBitmasks() {
		if (this.lithiumoxide$columnMasks == null || this.lithiumoxide$typeTable == null) {
			return true;
		}
		boolean ok = true;
		for (Long2ObjectMap.Entry<PoiColumnMask> entry : this.lithiumoxide$columnMasks.long2ObjectEntrySet()) {
			final PoiColumnMask col = entry.getValue();
			if (col == PoiColumnMask.EMPTY) {
				if (col.colAnyMask != 0L || col.colHasSpaceMask != 0L || col.colOccupiedMask != 0L) {
					LOGGER.error("LithiumOxide POI bitmask mismatch on EMPTY sentinel");
					ok = false;
				}
				continue;
			}
			long expectedColAny = 0L;
			long expectedColHasSpace = 0L;
			long expectedColOccupied = 0L;
			long expectedNonEmpty = 0L;
			for (int i = 0; i < col.sections.length; i++) {
				final PoiSection section = col.sections[i];
				long expectedSecAny = 0L;
				long expectedSecHasSpace = 0L;
				long expectedSecOccupied = 0L;
				if (section != null) {
					final PoiSectionBitmaskAccess secAccess = (PoiSectionBitmaskAccess) section;
					final Map<net.minecraft.core.Holder<PoiType>, Set<PoiRecord>> byType = secAccess.lithiumoxide$getByTypeMap();
					for (Map.Entry<net.minecraft.core.Holder<PoiType>, Set<PoiRecord>> typeEntry : byType.entrySet()) {
						final Set<PoiRecord> set = typeEntry.getValue();
						if (set.isEmpty()) {
							continue;
						}
						final long bit = this.lithiumoxide$typeTable.bitMaskFor(typeEntry.getKey());
						for (PoiRecord r : set) {
							if (((PoiSectionBitmaskAccess) section).lithiumoxide$getRecord(r.getPos()) != r) {
								continue;
							}
							expectedSecAny |= bit;
							if (r.hasSpace()) {
								expectedSecHasSpace |= bit;
							}
							if (r.isOccupied()) {
								expectedSecOccupied |= bit;
							}
						}
					}
					if (secAccess.lithiumoxide$getAnyMask() != expectedSecAny
							|| secAccess.lithiumoxide$getHasSpaceMask() != expectedSecHasSpace
							|| secAccess.lithiumoxide$getOccupiedMask() != expectedSecOccupied) {
						LOGGER.error("LithiumOxide section mask mismatch chunk={} yIdx={}", entry.getLongKey(), i);
						ok = false;
					}
				}
				if (col.secAnyMask[i] != expectedSecAny
						|| col.secHasSpaceMask[i] != expectedSecHasSpace
						|| col.secOccupiedMask[i] != expectedSecOccupied) {
					LOGGER.error("LithiumOxide column section array mismatch chunk={} yIdx={}", entry.getLongKey(), i);
					ok = false;
				}
				expectedColAny |= expectedSecAny;
				expectedColHasSpace |= expectedSecHasSpace;
				expectedColOccupied |= expectedSecOccupied;
				if (col.useNonEmptyBitset && expectedSecAny != 0L) {
					expectedNonEmpty |= (1L << i);
				}
			}
			if (col.colAnyMask != expectedColAny
					|| col.colHasSpaceMask != expectedColHasSpace
					|| col.colOccupiedMask != expectedColOccupied
					|| (col.useNonEmptyBitset && col.nonEmptyBits != expectedNonEmpty)) {
				LOGGER.error("LithiumOxide column aggregate mask mismatch chunk={}", entry.getLongKey());
				ok = false;
			}
		}
		return ok;
	}
}
