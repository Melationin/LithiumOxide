package com.lithiumoxide.palette;

import net.minecraft.world.level.chunk.Configuration;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.Strategy;

import java.util.List;

/**
 * Palette {@link Configuration} separating power-of-two in-memory bit widths
 * from vanilla-compatible disk storage and network wire bit widths.
 */
public record Pow2Configuration(
		Palette.Factory factory,
		int bitsInMemory,
		int bitsInStorage,
		int bitsInWire
) implements Configuration {
	@Override
	public boolean alwaysRepack() {
		return false;
	}

	@Override
	public int bitsInMemory() {
		return this.bitsInMemory;
	}

	@Override
	public int bitsInStorage() {
		return this.bitsInStorage;
	}

	@Override
	public <T> Palette<T> createPalette(Strategy<T> strategy, List<T> entries) {
		return this.factory.create(this.bitsInMemory, entries);
	}
}
