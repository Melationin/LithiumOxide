package com.lithiumoxide.push;

import net.minecraft.server.level.ServerLevel;

public interface PushableSectionAccess {
	PushSectionSoA lithiumoxide$getPushSoA();

	PushSectionSoA lithiumoxide$getOrCreatePushSoA(ServerLevel level);
}
