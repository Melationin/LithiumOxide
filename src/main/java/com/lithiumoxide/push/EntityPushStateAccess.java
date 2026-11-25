package com.lithiumoxide.push;

public interface EntityPushStateAccess {
	PushSectionSoA lithiumoxide$getPushSection();

	int lithiumoxide$getPushSlot();

	void lithiumoxide$setPushSection(PushSectionSoA section, int slot);

	void lithiumoxide$setHasPendingPush(boolean pending);

	void lithiumoxide$flushPendingPush();

	boolean lithiumoxide$isCachedClimbable();
}
