package com.lithiumoxide.ai;

import net.minecraft.world.entity.LivingEntity;

import java.util.AbstractList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;
import java.util.Objects;
import java.util.RandomAccess;
import java.util.Spliterator;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * Lazy distance-sorted wrapper over the {@link List}{@code <LivingEntity>} returned by
 * {@link net.minecraft.server.level.ServerLevel#getEntitiesOfClass}.
 *
 * <p>Operations that do not depend on distance order ({@link #size()}, {@link #isEmpty()},
 * {@link #contains(Object)}, {@link #containsAll(Collection)}) avoid sorting completely.
 * Any order-dependent access triggers {@link #ensureSorted()} once using live entity
 * coordinates and a stable merge/insertion sort matching vanilla {@code TimSort} tie-breaking.
 */
public final class LazySortedLivingEntityList extends AbstractList<LivingEntity> implements RandomAccess {
	private static final int INSERTION_SORT_THRESHOLD = 24;

	private final List<LivingEntity> backing;
	private LivingEntity origin;
	private boolean sorted;
	private byte sensorSummaryFlags;
	private boolean hasSensorSummary;

	public LazySortedLivingEntityList(List<LivingEntity> backing, LivingEntity origin) {
		this.backing = Objects.requireNonNull(backing, "backing");
		this.origin = Objects.requireNonNull(origin, "origin");
		this.sorted = backing.size() <= 1;
	}

	public void reset(LivingEntity origin) {
		this.origin = Objects.requireNonNull(origin, "origin");
		this.sorted = this.backing.size() <= 1;
		this.sensorSummaryFlags = 0;
		this.hasSensorSummary = false;
		this.modCount++;
	}

	public void setSensorSummary(byte flags) {
		this.sensorSummaryFlags = flags;
		this.hasSensorSummary = true;
	}

	public boolean hasSensorSummary() {
		return this.hasSensorSummary;
	}

	public boolean hasIronGolem() {
		return (this.sensorSummaryFlags & VillagerSensorFlags.FLAG_IRON_GOLEM) != 0;
	}

	public boolean hasBabyVillager() {
		return (this.sensorSummaryFlags & VillagerSensorFlags.FLAG_BABY_VILLAGER) != 0;
	}

	public boolean hasVillagerHostile() {
		return (this.sensorSummaryFlags & VillagerSensorFlags.FLAG_VILLAGER_HOSTILE) != 0;
	}

	public List<LivingEntity> rawBacking() {
		return this.backing;
	}

	public boolean isSorted() {
		return this.sorted;
	}

	public LivingEntity origin() {
		return this.origin;
	}

	public void ensureSorted() {
		if (this.sorted) {
			return;
		}
		this.sorted = true;
		sortByDistance(this.backing, this.origin);
	}

	/**
	 * Sorts {@code list} in-place by ascending squared Euclidean distance from {@code origin}'s
	 * live coordinates, preserving relative order on equal distances.
	 */
	public static void sortByDistance(List<LivingEntity> list, LivingEntity origin) {
		final int n = list.size();
		if (n <= 1) {
			return;
		}
		final double ox = origin.getX();
		final double oy = origin.getY();
		final double oz = origin.getZ();
		if (n == 2) {
			final LivingEntity a = list.get(0);
			final LivingEntity b = list.get(1);
			final double da = distSq(ox, oy, oz, a);
			final double db = distSq(ox, oy, oz, b);
			if (Double.compare(da, db) > 0) {
				list.set(0, b);
				list.set(1, a);
			}
			return;
		}

		// Zero-allocation pre-scan: skip sorting & array allocation if already non-decreasing
		// (e.g. stacked mobs at equal distance in twisting vines).
		double prevD = distSq(ox, oy, oz, list.get(0));
		boolean inOrder = true;
		for (int i = 1; i < n; i++) {
			final double d = distSq(ox, oy, oz, list.get(i));
			if (Double.compare(prevD, d) > 0) {
				inOrder = false;
				break;
			}
			prevD = d;
		}
		if (inOrder) {
			return;
		}

		final double[] dists = new double[n];
		final LivingEntity[] elems = new LivingEntity[n];
		for (int i = 0; i < n; i++) {
			final LivingEntity e = list.get(i);
			elems[i] = e;
			dists[i] = distSq(ox, oy, oz, e);
		}
		if (n <= INSERTION_SORT_THRESHOLD) {
			insertionSort(dists, elems, 0, n);
		} else {
			final double[] tmpDists = new double[n];
			final LivingEntity[] tmpElems = new LivingEntity[n];
			mergeSort(dists, elems, tmpDists, tmpElems, 0, n);
		}
		for (int i = 0; i < n; i++) {
			list.set(i, elems[i]);
		}
	}

	public static double distSq(LivingEntity origin, LivingEntity target) {
		return distSq(origin.getX(), origin.getY(), origin.getZ(), target);
	}

	private static double distSq(double ox, double oy, double oz, LivingEntity target) {
		final double dx = ox - target.getX();
		final double dy = oy - target.getY();
		final double dz = oz - target.getZ();
		return dx * dx + dy * dy + dz * dz;
	}

	private static void insertionSort(double[] dists, LivingEntity[] elems, int from, int to) {
		for (int i = from + 1; i < to; i++) {
			final double keyD = dists[i];
			final LivingEntity keyE = elems[i];
			int j = i - 1;
			while (j >= from && Double.compare(dists[j], keyD) > 0) {
				dists[j + 1] = dists[j];
				elems[j + 1] = elems[j];
				j--;
			}
			dists[j + 1] = keyD;
			elems[j + 1] = keyE;
		}
	}

	private static void mergeSort(
			double[] dists,
			LivingEntity[] elems,
			double[] tmpDists,
			LivingEntity[] tmpElems,
			int from,
			int to
	) {
		if (to - from <= INSERTION_SORT_THRESHOLD) {
			insertionSort(dists, elems, from, to);
			return;
		}
		final int mid = (from + to) >>> 1;
		mergeSort(dists, elems, tmpDists, tmpElems, from, mid);
		mergeSort(dists, elems, tmpDists, tmpElems, mid, to);
		if (Double.compare(dists[mid - 1], dists[mid]) <= 0) {
			return;
		}
		System.arraycopy(dists, from, tmpDists, from, to - from);
		System.arraycopy(elems, from, tmpElems, from, to - from);
		int i = from;
		int j = mid;
		int k = from;
		while (i < mid && j < to) {
			if (Double.compare(tmpDists[i], tmpDists[j]) <= 0) {
				dists[k] = tmpDists[i];
				elems[k] = tmpElems[i];
				i++;
			} else {
				dists[k] = tmpDists[j];
				elems[k] = tmpElems[j];
				j++;
			}
			k++;
		}
		if (i < mid) {
			final int rem = mid - i;
			System.arraycopy(tmpDists, i, dists, k, rem);
			System.arraycopy(tmpElems, i, elems, k, rem);
		}
	}

	// --- Non-sorting operations ---

	@Override
	public int size() {
		return this.backing.size();
	}

	@Override
	public boolean isEmpty() {
		return this.backing.isEmpty();
	}

	@Override
	public boolean contains(Object o) {
		return this.backing.contains(o);
	}

	@Override
	public boolean containsAll(Collection<?> c) {
		return this.backing.containsAll(c);
	}

	// --- Sorting-triggering operations ---

	@Override
	public LivingEntity get(int index) {
		this.ensureSorted();
		return this.backing.get(index);
	}

	@Override
	public LivingEntity set(int index, LivingEntity element) {
		this.ensureSorted();
		this.modCount++;
		return this.backing.set(index, element);
	}

	@Override
	public boolean add(LivingEntity element) {
		this.ensureSorted();
		this.modCount++;
		return this.backing.add(element);
	}

	@Override
	public void add(int index, LivingEntity element) {
		this.ensureSorted();
		this.modCount++;
		this.backing.add(index, element);
	}

	@Override
	public boolean addAll(Collection<? extends LivingEntity> c) {
		this.ensureSorted();
		this.modCount++;
		return this.backing.addAll(c);
	}

	@Override
	public boolean addAll(int index, Collection<? extends LivingEntity> c) {
		this.ensureSorted();
		this.modCount++;
		return this.backing.addAll(index, c);
	}

	@Override
	public LivingEntity remove(int index) {
		this.ensureSorted();
		this.modCount++;
		return this.backing.remove(index);
	}

	@Override
	public boolean remove(Object o) {
		this.ensureSorted();
		this.modCount++;
		return this.backing.remove(o);
	}

	@Override
	public boolean removeAll(Collection<?> c) {
		this.ensureSorted();
		this.modCount++;
		return this.backing.removeAll(c);
	}

	@Override
	public boolean retainAll(Collection<?> c) {
		this.ensureSorted();
		this.modCount++;
		return this.backing.retainAll(c);
	}

	@Override
	public boolean removeIf(Predicate<? super LivingEntity> filter) {
		this.ensureSorted();
		this.modCount++;
		return this.backing.removeIf(filter);
	}

	@Override
	public void replaceAll(UnaryOperator<LivingEntity> operator) {
		this.ensureSorted();
		this.modCount++;
		this.backing.replaceAll(operator);
	}

	@Override
	public void clear() {
		this.backing.clear();
		this.sorted = true;
		this.modCount++;
	}

	@Override
	public void sort(Comparator<? super LivingEntity> c) {
		this.backing.sort(c);
		this.sorted = true;
		this.modCount++;
	}

	@Override
	public int indexOf(Object o) {
		this.ensureSorted();
		return this.backing.indexOf(o);
	}

	@Override
	public int lastIndexOf(Object o) {
		this.ensureSorted();
		return this.backing.lastIndexOf(o);
	}

	@Override
	public Iterator<LivingEntity> iterator() {
		this.ensureSorted();
		return this.backing.iterator();
	}

	@Override
	public ListIterator<LivingEntity> listIterator() {
		this.ensureSorted();
		return this.backing.listIterator();
	}

	@Override
	public ListIterator<LivingEntity> listIterator(int index) {
		this.ensureSorted();
		return this.backing.listIterator(index);
	}

	@Override
	public Spliterator<LivingEntity> spliterator() {
		this.ensureSorted();
		return this.backing.spliterator();
	}

	@Override
	public void forEach(Consumer<? super LivingEntity> action) {
		this.ensureSorted();
		this.backing.forEach(action);
	}

	@Override
	public Object[] toArray() {
		this.ensureSorted();
		return this.backing.toArray();
	}

	@Override
	public <T> T[] toArray(T[] a) {
		this.ensureSorted();
		return this.backing.toArray(a);
	}

	@Override
	public List<LivingEntity> subList(int fromIndex, int toIndex) {
		this.ensureSorted();
		return this.backing.subList(fromIndex, toIndex);
	}

	@Override
	public boolean equals(Object o) {
		if (o == this) {
			return true;
		}
		this.ensureSorted();
		return this.backing.equals(o);
	}

	@Override
	public int hashCode() {
		this.ensureSorted();
		return this.backing.hashCode();
	}

	@Override
	public String toString() {
		this.ensureSorted();
		return this.backing.toString();
	}
}
