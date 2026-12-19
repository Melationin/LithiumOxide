package com.lithiumoxide.ai;

import com.google.common.collect.AbstractIterator;
import net.minecraft.world.entity.LivingEntity;

import java.util.AbstractList;
import java.util.Arrays;
import java.util.ConcurrentModificationException;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.RandomAccess;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.function.Predicate;

/**
 * Distance-ordered view of one sensor scan. The first ordered read snapshots distances.
 * order[0..heapSize) is a min-heap of backing indices. Its tail holds extracted indices,
 * nearest first when read from right to left. Iterators share the same progress via get().
 */
public final class LazySortedLivingEntityList extends AbstractList<LivingEntity> implements RandomAccess {
	private static final int UNBUILT = -1;
	private static final int DIRECT = -2; // Backing list already has the requested order.

	private final List<LivingEntity> backing;
	private LivingEntity origin;
	private int[] order;
	private float[] distances;
	private int heapSize;
	private byte[] visibility;
	private Predicate<LivingEntity> cachedTest;

	public LazySortedLivingEntityList(List<LivingEntity> backing, LivingEntity origin) {
		this.backing = Objects.requireNonNull(backing);
		reset(origin);
	}

	public void reset(LivingEntity origin) {
		this.origin = Objects.requireNonNull(origin);
		cachedTest = null;
		heapSize = backing.size() < 2 ? DIRECT : UNBUILT;
		modCount++;
	}

	@Override
	public int size() {
		return backing.size();
	}

	@Override
	public boolean contains(Object target) {
		return backing.contains(target);
	}

	@Override
	public LivingEntity get(int index) {
		return backing.get(backingIndex(index));
	}

	public boolean mayContain(byte flag) {
		return !(backing instanceof VillagerNearbyList nearby) || (nearby.flags & flag) != 0;
	}

	private int backingIndex(int index) {
		int n = backing.size();
		Objects.checkIndex(index, n);
		if (heapSize == UNBUILT) {
			buildHeap(n);
		}
		if (heapSize == DIRECT) {
			return index;
		}
		int rank = n - 1 - index;
		while (heapSize > rank) {
			extractMin();
		}
		return order[rank];
	}

	// A scan can be queried in raw order (contains) or heap order. Both use the same slot.
	private LivingEntity visibleAt(int slot, Predicate<LivingEntity> filter, Predicate<LivingEntity> test) {
		LivingEntity target = backing.get(slot);
		if (!filter.test(target)) {
			return null;
		}
		// Each visibility snapshot has its own target test, even if it shares the list.
		if (cachedTest != test) {
			int n = size();
			if (visibility == null || visibility.length < n) {
				visibility = new byte[grownCapacity(visibility == null ? 0 : visibility.length, n)];
			} else {
				Arrays.fill(visibility, 0, n, (byte) 0);
			}
			cachedTest = test;
		}
		byte state = visibility[slot];
		if (state == 0) {
			state = test.test(target) ? (byte) 2 : (byte) 1;
			visibility[slot] = state;
		}
		return state == 2 ? target : null;
	}

	public LivingEntity firstVisible(Predicate<LivingEntity> filter, Predicate<LivingEntity> test, boolean nearestFirst) {
		for (int i = 0, n = size(); i < n; i++) {
			LivingEntity match = visibleAt(nearestFirst ? backingIndex(i) : i, filter, test);
			if (match != null) {
				return match;
			}
		}
		return null;
	}

	public Iterator<LivingEntity> visibleIterator(Predicate<LivingEntity> filter, Predicate<LivingEntity> test) {
		return new AbstractIterator<>() {
			private final int expectedModCount = modCount;
			private int next;

			@Override
			protected LivingEntity computeNext() {
				if (modCount != expectedModCount) {
					throw new ConcurrentModificationException();
				}
				while (next < size()) {
					LivingEntity match = visibleAt(backingIndex(next++), filter, test);
					if (match != null) {
						return match;
					}
				}
				return endOfData();
			}
		};
	}

	private static int grownCapacity(int current, int required) {
		return Math.max(required, current + (current >> 1));
	}

	private void buildHeap(int n) {
		if (order == null || order.length < n) {
			int capacity = grownCapacity(order == null ? 0 : order.length, n);
			order = new int[capacity];
			distances = new float[capacity];
		}
		boolean inOrder = true;
		for (int i = 0; i < n; i++) {
			order[i] = i;
			distances[i] = (float) origin.distanceToSqr(backing.get(i));
			if (i > 0 && Float.compare(distances[i - 1], distances[i]) > 0) {
				inOrder = false;
			}
		}
		if (inOrder) {
			heapSize = DIRECT;
			return;
		}
		heapSize = n;
		for (int i = (n >>> 1) - 1; i >= 0; i--) {
			siftDown(i);
		}
	}

	private boolean before(int a, int b) {
		int cmp = Float.compare(distances[a], distances[b]);
		return cmp < 0 || (cmp == 0 && a < b);
	}

	private void siftDown(int pos) {
		int entry = order[pos];
		while (pos < (heapSize >>> 1)) {
			int child = 2 * pos + 1;
			if (child + 1 < heapSize && before(order[child + 1], order[child])) {
				child++;
			}
			if (!before(order[child], entry)) {
				break;
			}
			order[pos] = order[child];
			pos = child;
		}
		order[pos] = entry;
	}

	private void extractMin() {
		int nearest = order[0];
		order[0] = order[--heapSize];
		order[heapSize] = nearest;
		if (heapSize > 1) {
			siftDown(0);
		}
	}

	@Override
	public Spliterator<LivingEntity> spliterator() {
		// Split via the iterator so parallel stream workers never mutate the same heap.
		return Spliterators.spliterator(this, Spliterator.ORDERED);
	}

	// Only writes need the backing list in logical order. Normal sensor reads never copy entities.
	private void materialize() {
		// External writes can introduce any candidate until the next scan.
		if (backing instanceof VillagerNearbyList nearby) nearby.flags = -1;
		cachedTest = null;
		if (heapSize != DIRECT) {
			LivingEntity[] sorted = toArray(LivingEntity[]::new);
			for (int i = 0; i < sorted.length; i++) {
				backing.set(i, sorted[i]);
			}
			heapSize = DIRECT;
		}
	}

	@Override
	public LivingEntity set(int index, LivingEntity element) {
		materialize();
		return backing.set(index, element);
	}

	@Override
	public void add(int index, LivingEntity element) {
		materialize();
		backing.add(index, element);
		modCount++;
	}

	@Override
	public LivingEntity remove(int index) {
		materialize();
		LivingEntity removed = backing.remove(index);
		modCount++;
		return removed;
	}

	@Override
	public void clear() {
		backing.clear();
		cachedTest = null;
		heapSize = DIRECT;
		modCount++;
	}
}
