package com.lithiumoxide.push;

public interface EntityPushStateAccess {
	PushSectionSoA lithiumoxide$getPushSection();

	int lithiumoxide$getPushSlot();

	void lithiumoxide$setPushSection(PushSectionSoA section, int slot);

	boolean lithiumoxide$isCachedClimbable();
}
