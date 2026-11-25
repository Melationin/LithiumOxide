package com.lithiumoxide.ai;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * Per-{@link net.minecraft.server.level.ServerLevel} reverse index mapping a claimed
 * {@code MemoryModuleType.JOB_SITE} {@link GlobalPos} to the {@link Villager}(s) claiming it.
 *
 * <p>Uses a zero-wrapper value encoding in steady state:
 * <ul>
 *   <li>0 claimants: key absent</li>
 *   <li>1 claimant: the {@link Villager} instance stored directly</li>
 *   <li>2+ claimants: {@link ArrayList}{@code <Villager>} (demoted back to single {@link Villager} when size drops to 1)</li>
 * </ul>
 */
public final class JobSiteClaimIndex {
	private final ResourceKey<Level> dimension;
	private final Long2ObjectOpenHashMap<Object> localClaims = new Long2ObjectOpenHashMap<>();
	private HashMap<GlobalPos, Object> crossDimensionClaims;

	public JobSiteClaimIndex(ResourceKey<Level> dimension) {
		this.dimension = dimension;
	}

	public Object get(GlobalPos pos) {
		if (pos.dimension() == this.dimension) {
			return this.localClaims.get(pos.pos().asLong());
		}
		return this.crossDimensionClaims == null ? null : this.crossDimensionClaims.get(pos);
	}

	public void add(GlobalPos pos, Villager villager) {
		if (pos.dimension() == this.dimension) {
			final long key = pos.pos().asLong();
			final Object existing = this.localClaims.get(key);
			final Object updated = addToEntry(existing, villager);
			if (updated != existing) {
				this.localClaims.put(key, updated);
			}
		} else {
			HashMap<GlobalPos, Object> map = this.crossDimensionClaims;
			if (map == null) {
				map = new HashMap<>(4);
				this.crossDimensionClaims = map;
			}
			final Object existing = map.get(pos);
			final Object updated = addToEntry(existing, villager);
			if (updated != existing) {
				map.put(pos, updated);
			}
		}
	}

	public void remove(GlobalPos pos, Villager villager) {
		if (pos.dimension() == this.dimension) {
			final long key = pos.pos().asLong();
			final Object existing = this.localClaims.get(key);
			if (existing == null) {
				return;
			}
			if (existing == villager) {
				this.localClaims.remove(key);
				return;
			}
			if (existing instanceof ArrayList<?> rawList) {
				@SuppressWarnings("unchecked")
				final ArrayList<Villager> list = (ArrayList<Villager>) rawList;
				if (removeIdentity(list, villager)) {
					if (list.isEmpty()) {
						this.localClaims.remove(key);
					} else if (list.size() == 1) {
						this.localClaims.put(key, list.get(0));
					}
				}
			}
		} else if (this.crossDimensionClaims != null) {
			final Object existing = this.crossDimensionClaims.get(pos);
			if (existing == null) {
				return;
			}
			if (existing == villager) {
				this.crossDimensionClaims.remove(pos);
				return;
			}
			if (existing instanceof ArrayList<?> rawList) {
				@SuppressWarnings("unchecked")
				final ArrayList<Villager> list = (ArrayList<Villager>) rawList;
				if (removeIdentity(list, villager)) {
					if (list.isEmpty()) {
						this.crossDimensionClaims.remove(pos);
					} else if (list.size() == 1) {
						this.crossDimensionClaims.put(pos, list.get(0));
					}
				}
			}
		}
	}

	public void clear() {
		this.localClaims.clear();
		if (this.crossDimensionClaims != null) {
			this.crossDimensionClaims.clear();
		}
	}

	private static Object addToEntry(Object existing, Villager villager) {
		if (existing == null || existing == villager) {
			return villager;
		}
		if (existing instanceof Villager other) {
			final ArrayList<Villager> list = new ArrayList<>(4);
			list.add(other);
			list.add(villager);
			return list;
		}
		@SuppressWarnings("unchecked")
		final ArrayList<Villager> list = (ArrayList<Villager>) existing;
		for (int i = 0, n = list.size(); i < n; i++) {
			if (list.get(i) == villager) {
				return existing;
			}
		}
		list.add(villager);
		return existing;
	}

	private static boolean removeIdentity(ArrayList<Villager> list, Villager target) {
		for (int i = 0, n = list.size(); i < n; i++) {
			if (list.get(i) == target) {
				final int last = n - 1;
				if (i != last) {
					list.set(i, list.get(last));
				}
				list.remove(last);
				return true;
			}
		}
		return false;
	}
}
