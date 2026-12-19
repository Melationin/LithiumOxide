package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.PoiColumnMask;
import com.lithiumoxide.ai.PoiManagerBitmaskAccess;
import com.lithiumoxide.ai.PoiSectionBitmaskAccess;
import com.lithiumoxide.ai.PoiTypeBitmaskTable;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SectionStorage.class)
public abstract class SectionStorageBitmaskMixin implements PoiManagerBitmaskAccess {
	@Shadow @Final private RegistryAccess registryAccess;
	@Shadow @Final protected LevelHeightAccessor levelHeightAccessor;
	@Unique private PoiTypeBitmaskTable lithiumoxide$types;
	@Unique private Long2ObjectOpenHashMap<PoiColumnMask> lithiumoxide$columns;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void lithiumoxide$init(CallbackInfo ci) {
		if ((Object) this instanceof PoiManager) {
			lithiumoxide$types = new PoiTypeBitmaskTable(registryAccess);
			lithiumoxide$columns = new Long2ObjectOpenHashMap<>();
		}
	}

	@Override
	public PoiTypeBitmaskTable lithiumoxide$getTypeBitmaskTable() {
		return lithiumoxide$types;
	}

	@Override
	public int lithiumoxide$getMinSectionY() {
		return levelHeightAccessor.getMinSectionY();
	}

	@Override
	public PoiColumnMask lithiumoxide$getOrLoadColumnMask(int cx, int cz) {
		long key = ChunkPos.pack(cx, cz);
		PoiColumnMask column = lithiumoxide$columns.get(key);
		if (column != null) return column;

		// Build only on first query. getOrLoad loads the entire column on the first miss.
		PoiManager manager = (PoiManager) (Object) this;
		int height = levelHeightAccessor.getSectionsCount();
		int minY = levelHeightAccessor.getMinSectionY();
		column = PoiColumnMask.EMPTY;
		for (int i = 0; i < height; i++) {
			var section = manager.getOrLoad(SectionPos.asLong(cx, minY + i, cz)).orElse(null);
			if (section == null) continue;
			if (column == PoiColumnMask.EMPTY) column = new PoiColumnMask(lithiumoxide$types, height);
			((PoiSectionBitmaskAccess) section).lithiumoxide$bindToColumn(column, i);
		}
		lithiumoxide$columns.put(key, column);
		return column;
	}

	// Only newly created sections in an already indexed column need binding.
	@Inject(method = "getOrCreate", at = @At("RETURN"))
	private void lithiumoxide$onCreate(long pos, CallbackInfoReturnable<?> cir) {
		if (lithiumoxide$columns == null) return;
		long key = ChunkPos.pack(SectionPos.x(pos), SectionPos.z(pos));
		PoiColumnMask column = lithiumoxide$columns.get(key);
		if (column == null) return;
		if (column == PoiColumnMask.EMPTY) {
			column = new PoiColumnMask(lithiumoxide$types, levelHeightAccessor.getSectionsCount());
			lithiumoxide$columns.put(key, column);
		}
		int index = SectionPos.y(pos) - levelHeightAccessor.getMinSectionY();
		if (column.sections[index] != cir.getReturnValue()) {
			((PoiSectionBitmaskAccess) cir.getReturnValue()).lithiumoxide$bindToColumn(column, index);
		}
	}
}
