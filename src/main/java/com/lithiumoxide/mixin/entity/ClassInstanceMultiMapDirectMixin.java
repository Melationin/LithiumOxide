package com.lithiumoxide.mixin.entity;

import com.lithiumoxide.entity.ClassInstanceMultiMapDirectAccess;
import net.minecraft.util.ClassInstanceMultiMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Collection;
import java.util.List;
import java.util.Map;

@Mixin(ClassInstanceMultiMap.class)
public abstract class ClassInstanceMultiMapDirectMixin<T> implements ClassInstanceMultiMapDirectAccess<T> {
	@Shadow
	@Final
	private Map<Class<?>, List<T>> byClass;

	@Shadow
	public abstract <S> Collection<S> find(Class<S> index);

	@Override
	@SuppressWarnings("unchecked")
	public <S> List<S> lithiumoxide$findRawList(Class<S> type) {
		List<T> list = this.byClass.get(type);
		if (list == null) {
			this.find(type);
			list = this.byClass.get(type);
		}
		return (List<S>) list;
	}
}
