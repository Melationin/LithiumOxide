package com.lithiumoxide.entity;

import java.util.List;

/**
 * Direct raw-list accessor on {@link net.minecraft.util.ClassInstanceMultiMap}
 * bypassing {@code Collections.unmodifiableCollection} wrapper allocation.
 */
public interface ClassInstanceMultiMapDirectAccess<T> {
	<S> List<S> lithiumoxide$findRawList(Class<S> type);
}
