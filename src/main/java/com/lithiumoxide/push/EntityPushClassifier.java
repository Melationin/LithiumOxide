package com.lithiumoxide.push;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.decoration.ArmorStand;

import java.lang.reflect.Method;

public final class EntityPushClassifier {
	public static final byte KIND_NEVER_PUSHABLE = 0;
	public static final byte KIND_STANDARD_LIVING = 1;
	public static final byte KIND_SPECIAL = 2;

	private static final ClassValue<Byte> CLASS_KINDS = new ClassValue<>() {
		@Override
		protected Byte computeValue(Class<?> type) {
			return classifyUncached(type);
		}
	};

	private EntityPushClassifier() {
	}

	public static byte classify(Class<?> entityClass) {
		return CLASS_KINDS.get(entityClass);
	}

	private static byte classifyUncached(Class<?> type) {
		if (!Entity.class.isAssignableFrom(type)) {
			return KIND_NEVER_PUSHABLE;
		}
		final Class<?> isPushableDecl = findDeclaringClass(type, "isPushable");
		if (isPushableDecl == Entity.class) {
			// Base Entity.isPushable() always returns false unless overridden.
			return KIND_NEVER_PUSHABLE;
		}
		if (isPushableDecl == Bat.class || isPushableDecl == ArmorStand.class) {
			return KIND_NEVER_PUSHABLE;
		}

		if (LivingEntity.class.isAssignableFrom(type)) {
			final Class<?> doPushDecl = findDeclaringClass(type, "doPush", Entity.class);
			final Class<?> pushEntityDecl = findDeclaringClass(type, "push", Entity.class);
			final Class<?> pushDddDecl = findDeclaringClass(type, "push", double.class, double.class, double.class);
			final Class<?> onClimbableDecl = findDeclaringClass(type, "onClimbable");
			if (isPushableDecl == LivingEntity.class
					&& doPushDecl == LivingEntity.class
					&& pushEntityDecl == LivingEntity.class
					&& pushDddDecl == Entity.class
					&& onClimbableDecl == LivingEntity.class) {
				return KIND_STANDARD_LIVING;
			}
		}
		return KIND_SPECIAL;
	}

	private static Class<?> findDeclaringClass(Class<?> startClass, String name, Class<?>... params) {
		Class<?> current = startClass;
		while (current != null && current != Object.class) {
			try {
				Method m = current.getDeclaredMethod(name, params);
				return m.getDeclaringClass();
			} catch (NoSuchMethodException ignored) {
				current = current.getSuperclass();
			}
		}
		return null;
	}
}
