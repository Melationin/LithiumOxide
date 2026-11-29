package com.lithiumoxide.push;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.phys.AABB;

import java.util.Arrays;

/**
 * Per-section Structure-of-Arrays cache for entity-push iteration.
 *
 * <p>Preserves exact {@code ClassInstanceMultiMap} insertion order via append-only slots, a
 * primitive {@code visibleBits} bitmap for climb-hidden/live visibility, and order-preserving
 * tombstones plus linear compaction.
 */
public final class PushSectionSoA {
	private static final int INITIAL_CAPACITY = 16;

	public Entity[] entities;
	public byte[] pushKinds;
	public double[] posX;
	public double[] posZ;
	public double[] minX;
	public double[] minY;
	public double[] minZ;
	public double[] maxX;
	public double[] maxY;
	public double[] maxZ;

	/** Bit {@code slot} is 1 iff {@code entities[slot] != null} and the slot is not climb-hidden. */
	public long[] visibleBits;
	/** Bit {@code slot} is 1 iff {@code entities[slot] != null} and it is a {@link LivingEntity}. */
	public long[] livingBits;
	/** Bit {@code slot} is 1 iff {@code entities[slot] != null} and it is an {@link AbstractMinecart}. */
	public long[] minecartBits;
	public int size;
	public int visibleCount;
	public int livingCount;
	public int minecartCount;
	public int unpushableLivingCount;
	public int tombstonedCount;

	private final ServerLevelPushAccess ownerLevel;

	public PushSectionSoA(ServerLevelPushAccess ownerLevel) {
		this.ownerLevel = ownerLevel;
		this.entities = new Entity[INITIAL_CAPACITY];
		this.pushKinds = new byte[INITIAL_CAPACITY];
		this.posX = new double[INITIAL_CAPACITY];
		this.posZ = new double[INITIAL_CAPACITY];
		this.minX = new double[INITIAL_CAPACITY];
		this.minY = new double[INITIAL_CAPACITY];
		this.minZ = new double[INITIAL_CAPACITY];
		this.maxX = new double[INITIAL_CAPACITY];
		this.maxY = new double[INITIAL_CAPACITY];
		this.maxZ = new double[INITIAL_CAPACITY];
		final int wordCap = (INITIAL_CAPACITY + 63) >>> 6;
		this.visibleBits = new long[wordCap];
		this.livingBits = new long[wordCap];
		this.minecartBits = new long[wordCap];
	}

	public int capacity() {
		return this.entities.length;
	}

	public void add(Entity entity, byte kind) {
		final EntityPushStateAccess state = (EntityPushStateAccess) entity;
		final PushSectionSoA prev = state.lithiumoxide$getPushSection();
		if (prev == this) {
			return;
		}
		if (prev != null) {
			prev.remove(entity);
		}
		if (this.size == this.entities.length) {
			if (this.tombstonedCount > 0 && this.tombstonedCount * 2 >= this.size) {
				this.compact();
			} else {
				this.grow(this.entities.length << 1);
			}
		}
		final int slot = this.size++;
		this.entities[slot] = entity;
		this.pushKinds[slot] = kind;
		this.posX[slot] = entity.getX();
		this.posZ[slot] = entity.getZ();
		final AABB bb = entity.getBoundingBox();
		this.minX[slot] = bb.minX;
		this.minY[slot] = bb.minY;
		this.minZ[slot] = bb.minZ;
		this.maxX[slot] = bb.maxX;
		this.maxY[slot] = bb.maxY;
		this.maxZ[slot] = bb.maxZ;
		state.lithiumoxide$setPushSection(this, slot);

		final boolean hidden = kind == EntityPushClassifier.KIND_STANDARD_LIVING && state.lithiumoxide$isCachedClimbable();
		final int w = slot >>> 6;
		final long bit = 1L << slot;
		if (hidden) {
			this.visibleBits[w] &= ~bit;
		} else {
			this.visibleBits[w] |= bit;
			this.visibleCount++;
		}
		final boolean isLiving = (kind == EntityPushClassifier.KIND_STANDARD_LIVING) || (entity instanceof LivingEntity);
		if (isLiving) {
			this.livingBits[w] |= bit;
			this.livingCount++;
		} else {
			this.livingBits[w] &= ~bit;
		}
		if (kind != EntityPushClassifier.KIND_STANDARD_LIVING && entity instanceof AbstractMinecart) {
			this.minecartBits[w] |= bit;
			this.minecartCount++;
		} else {
			this.minecartBits[w] &= ~bit;
		}
	}

	public boolean isSlotVisible(int slot) {
		return slot >= 0 && slot < this.size && (this.visibleBits[slot >>> 6] & (1L << slot)) != 0L;
	}

	public void setClimbHidden(int slot, boolean hidden) {
		if (slot < 0 || slot >= this.size || this.entities[slot] == null) {
			return;
		}
		final int w = slot >>> 6;
		final long bit = 1L << slot;
		final boolean wasVisible = (this.visibleBits[w] & bit) != 0L;
		if (hidden) {
			if (wasVisible) {
				this.visibleBits[w] &= ~bit;
				this.visibleCount--;
			}
		} else if (!wasVisible) {
			this.visibleBits[w] |= bit;
			this.visibleCount++;
		}
	}

	private void copySlot(int from, int to) {
		final Entity moved = this.entities[from];
		this.entities[to] = moved;
		this.pushKinds[to] = this.pushKinds[from];
		this.posX[to] = this.posX[from];
		this.posZ[to] = this.posZ[from];
		this.minX[to] = this.minX[from];
		this.minY[to] = this.minY[from];
		this.minZ[to] = this.minZ[from];
		this.maxX[to] = this.maxX[from];
		this.maxY[to] = this.maxY[from];
		this.maxZ[to] = this.maxZ[from];
		((EntityPushStateAccess) moved).lithiumoxide$setPushSection(this, to);
	}

	public void remove(Entity entity) {
		final EntityPushStateAccess state = (EntityPushStateAccess) entity;
		if (state.lithiumoxide$getPushSection() != this) {
			return;
		}
		final int slot = state.lithiumoxide$getPushSlot();
		if (slot < 0 || slot >= this.size || this.entities[slot] != entity) {
			state.lithiumoxide$setPushSection(null, -1);
			return;
		}

		final int w = slot >>> 6;
		final long bit = 1L << slot;
		if ((this.visibleBits[w] & bit) != 0L) {
			this.visibleBits[w] &= ~bit;
			this.visibleCount--;
		}
		if ((this.livingBits[w] & bit) != 0L) {
			this.livingBits[w] &= ~bit;
			this.livingCount--;
		}
		if ((this.minecartBits[w] & bit) != 0L) {
			this.minecartBits[w] &= ~bit;
			this.minecartCount--;
		}
		this.entities[slot] = null;
		this.tombstonedCount++;

		state.lithiumoxide$setPushSection(null, -1);

		if (this.tombstonedCount == this.size) {
			this.size = 0;
			this.visibleCount = 0;
			this.livingCount = 0;
			this.minecartCount = 0;
			this.tombstonedCount = 0;
			Arrays.fill(this.visibleBits, 0L);
			Arrays.fill(this.livingBits, 0L);
			Arrays.fill(this.minecartBits, 0L);
		} else if (this.tombstonedCount * 2 > this.size && this.size > INITIAL_CAPACITY) {
			this.compact();
		}
	}

	private void compact() {
		final int oldSize = this.size;
		int write = 0;
		for (int read = 0; read < oldSize; read++) {
			final Entity e = this.entities[read];
			if (e == null) {
				continue;
			}
			final int rw = read >>> 6;
			final long rbit = 1L << read;
			final boolean vis = (this.visibleBits[rw] & rbit) != 0L;
			final boolean liv = (this.livingBits[rw] & rbit) != 0L;
			final boolean cart = (this.minecartBits[rw] & rbit) != 0L;
			if (write != read) {
				this.copySlot(read, write);
			}
			final int ww = write >>> 6;
			final long wbit = 1L << write;
			if (vis) {
				this.visibleBits[ww] |= wbit;
			} else {
				this.visibleBits[ww] &= ~wbit;
			}
			if (liv) {
				this.livingBits[ww] |= wbit;
			} else {
				this.livingBits[ww] &= ~wbit;
			}
			if (cart) {
				this.minecartBits[ww] |= wbit;
			} else {
				this.minecartBits[ww] &= ~wbit;
			}
			write++;
		}
		if (write < oldSize) {
			Arrays.fill(this.entities, write, oldSize, null);
		}
		final int firstTailWord = write >>> 6;
		final int remBits = write & 63;
		if (firstTailWord < this.visibleBits.length) {
			if (remBits != 0) {
				final long keepMask = (1L << remBits) - 1L;
				this.visibleBits[firstTailWord] &= keepMask;
				this.livingBits[firstTailWord] &= keepMask;
				this.minecartBits[firstTailWord] &= keepMask;
				Arrays.fill(this.visibleBits, firstTailWord + 1, this.visibleBits.length, 0L);
				Arrays.fill(this.livingBits, firstTailWord + 1, this.livingBits.length, 0L);
				Arrays.fill(this.minecartBits, firstTailWord + 1, this.minecartBits.length, 0L);
			} else {
				Arrays.fill(this.visibleBits, firstTailWord, this.visibleBits.length, 0L);
				Arrays.fill(this.livingBits, firstTailWord, this.livingBits.length, 0L);
				Arrays.fill(this.minecartBits, firstTailWord, this.minecartBits.length, 0L);
			}
		}
		this.size = write;
		this.tombstonedCount = 0;
	}

	public void updatePos(int slot, double x, double z) {
		this.posX[slot] = x;
		this.posZ[slot] = z;
	}

	public void updateBounds(int slot, AABB bb) {
		this.minX[slot] = bb.minX;
		this.minY[slot] = bb.minY;
		this.minZ[slot] = bb.minZ;
		this.maxX[slot] = bb.maxX;
		this.maxY[slot] = bb.maxY;
		this.maxZ[slot] = bb.maxZ;
	}

	public void invalidateAll() {
		final int n = this.size;
		for (int i = 0; i < n; i++) {
			final Entity entity = this.entities[i];
			if (entity == null) {
				continue;
			}
			this.entities[i] = null;
			((EntityPushStateAccess) entity).lithiumoxide$setPushSection(null, -1);
		}
		this.size = 0;
		this.visibleCount = 0;
		this.livingCount = 0;
		this.minecartCount = 0;
		this.unpushableLivingCount = 0;
		this.tombstonedCount = 0;
		Arrays.fill(this.visibleBits, 0L);
		Arrays.fill(this.livingBits, 0L);
		Arrays.fill(this.minecartBits, 0L);
	}

	private void grow(int newCapacity) {
		this.entities = Arrays.copyOf(this.entities, newCapacity);
		this.pushKinds = Arrays.copyOf(this.pushKinds, newCapacity);
		this.posX = Arrays.copyOf(this.posX, newCapacity);
		this.posZ = Arrays.copyOf(this.posZ, newCapacity);
		this.minX = Arrays.copyOf(this.minX, newCapacity);
		this.minY = Arrays.copyOf(this.minY, newCapacity);
		this.minZ = Arrays.copyOf(this.minZ, newCapacity);
		this.maxX = Arrays.copyOf(this.maxX, newCapacity);
		this.maxY = Arrays.copyOf(this.maxY, newCapacity);
		this.maxZ = Arrays.copyOf(this.maxZ, newCapacity);
		final int newWordCap = (newCapacity + 63) >>> 6;
		this.visibleBits = Arrays.copyOf(this.visibleBits, newWordCap);
		this.livingBits = Arrays.copyOf(this.livingBits, newWordCap);
		this.minecartBits = Arrays.copyOf(this.minecartBits, newWordCap);
	}
}
