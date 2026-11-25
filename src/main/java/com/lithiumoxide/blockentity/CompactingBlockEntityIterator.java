package com.lithiumoxide.blockentity;

import net.minecraft.world.level.block.entity.TickingBlockEntity;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.NoSuchElementException;

/**
 * Single-pass two-pointer compacting iterator for an {@link ArrayList} of {@link TickingBlockEntity}.
 *
 * <p>Vanilla {@code Level.tickBlockEntities()} calls {@code iterator.remove()} on every removed
 * ticker, which shifts the remaining {@code ArrayList} tail via {@code System.arraycopy} on every
 * removal ({@code O(N^2)} when thousands of moving pistons complete in the same tick). This
 * iterator instead defers writes until the next kept element and truncates the trailing dead slice
 * once at the end of the pass via {@code subList(write, size).clear()}, reducing removal to
 * {@code O(N)} while preserving exact ticker order.
 */
public final class CompactingBlockEntityIterator implements Iterator<TickingBlockEntity> {
	private final ArrayList<TickingBlockEntity> list;
	private final int size;
	private int read;
	private int write;
	private TickingBlockEntity pending;
	private boolean finished;

	public CompactingBlockEntityIterator(ArrayList<TickingBlockEntity> list) {
		this.list = list;
		this.size = list.size();
	}

	@Override
	public boolean hasNext() {
		if (this.read < this.size) {
			return true;
		}
		if (!this.finished) {
			this.finish();
		}
		return false;
	}

	@Override
	public TickingBlockEntity next() {
		if (this.read >= this.size) {
			throw new NoSuchElementException();
		}
		final TickingBlockEntity prev = this.pending;
		if (prev != null) {
			final int w = this.write;
			if (w != this.read - 1) {
				this.list.set(w, prev);
			}
			this.write = w + 1;
		}
		final TickingBlockEntity current = this.list.get(this.read++);
		this.pending = current;
		return current;
	}

	@Override
	public void remove() {
		if (this.pending == null) {
			throw new IllegalStateException();
		}
		this.pending = null;
	}

	private void finish() {
		this.finished = true;
		final TickingBlockEntity last = this.pending;
		if (last != null) {
			final int w = this.write;
			if (w != this.read - 1) {
				this.list.set(w, last);
			}
			this.write = w + 1;
			this.pending = null;
		}
		if (this.write < this.size) {
			this.list.subList(this.write, this.size).clear();
		}
	}
}
