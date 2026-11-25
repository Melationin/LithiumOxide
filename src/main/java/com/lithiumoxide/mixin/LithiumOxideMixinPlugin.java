package com.lithiumoxide.mixin;

import com.lithiumoxide.config.LithiumOxideConfig;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Mixin config plugin for LithiumOxide.
 *
 * <p>Controls Mixin bytecode injection at load time based on {@link LithiumOxideConfig} so
 * disabled optimizations are never injected into Minecraft classes. When
 * {@code -Dlithiumoxide.debug=true} is set, additionally enables the {@code /lithiumoxide}
 * command mixin and {@link MinecraftServerMixin} for live in-game toggling of Mixin-loaded
 * optimizations.
 */
public final class LithiumOxideMixinPlugin implements IMixinConfigPlugin {
	private static final String MIXIN_PACKAGE_ROOT = "com.lithiumoxide.mixin.";
	private static final Logger LOGGER = LoggerFactory.getLogger("lithiumoxide");

	@Override
	public void onLoad(String mixinPackage) {
		LithiumOxideConfig.init();
		LOGGER.info(
				"Loaded configuration file for LithiumOxide: {} options available, {} override(s) found (debug={})",
				LithiumOxideConfig.OPTION_COUNT,
				LithiumOxideConfig.OVERRIDE_COUNT,
				LithiumOxideConfig.DEBUG_MODE
		);
		if (LithiumOxideConfig.DEBUG_MODE) {
			LOGGER.info("LithiumOxide debug runtime-toggle mode enabled (-Dlithiumoxide.debug=true); /lithiumoxide command active");
		}
	}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		if (!mixinClassName.startsWith(MIXIN_PACKAGE_ROOT)) {
			LOGGER.error("Expected mixin '{}' to start with '{}', disabling!", mixinClassName, MIXIN_PACKAGE_ROOT);
			return false;
		}
		final String relativeName = mixinClassName.substring(MIXIN_PACKAGE_ROOT.length());
		final boolean enabled = switch (relativeName) {
			case "ServerLevelMixin", "ServerChunkCacheMixin", "LevelThreadAccessor" ->
					LithiumOxideConfig.LAST_SECTION_ENABLED;
			case "MinecraftServerMixin" ->
					(LithiumOxideConfig.LAST_SECTION_ENABLED && LithiumOxideConfig.DEBUG_STATS_ENABLED)
							|| LithiumOxideConfig.DEBUG_MODE;
			case "CommandsMixin" ->
					LithiumOxideConfig.DEBUG_MODE;
			default -> {
				if (relativeName.startsWith("push.")) {
					yield LithiumOxideConfig.ENTITY_PUSH_ENABLED;
				}
				if (relativeName.startsWith("entity.")) {
					yield switch (relativeName) {
						case "entity.ClassInstanceMultiMapDirectMixin",
								"entity.EntitySectionDirectMixin" ->
								LithiumOxideConfig.DIRECT_SECTION_ITERATION_ENABLED;
						case "entity.LivingEntityLineOfSightMixin",
								"entity.SensingLineOfSightMixin" ->
								LithiumOxideConfig.FAST_LINE_OF_SIGHT_ENABLED;
						case "entity.EntitySharedFlagsCacheMixin",
								"entity.LivingEntityClimbableCacheMixin",
								"entity.LivingEntityHealthCacheMixin",
								"entity.PiglinBabyCacheMixin",
								"entity.SynchedEntityDataCacheMixin" ->
								LithiumOxideConfig.SYNCHED_DATA_CACHE_ENABLED;
						case "entity.OldMinecartBehaviorPushMixin",
								"entity.NewMinecartBehaviorPushMixin",
								"entity.AbstractBoatPushMixin" ->
								LithiumOxideConfig.VEHICLE_PUSH_SOA_ENABLED;
						default -> {
							LOGGER.error("No config rule matched LithiumOxide entity mixin '{}', disabling!", relativeName);
							yield false;
						}
					};
				}
				if (relativeName.startsWith("explosion.")) {
					yield LithiumOxideConfig.EXPLOSION_ENABLED;
				}
				if (relativeName.startsWith("shape.")) {
					yield LithiumOxideConfig.FAST_SHAPE_UPDATE_ENABLED;
				}
				if (relativeName.startsWith("piston.")) {
					yield switch (relativeName) {
						case "piston.PistonBaseBlockAllocMixin" ->
								LithiumOxideConfig.PISTON_ALLOC_INLINE_ENABLED;
						case "piston.PistonMovingBlockEntityAllocMixin",
								"piston.ServerLevelPistonEntityMixin",
								"piston.PersistentEntitySectionManagerPistonAccessor",
								"piston.EntitySectionStoragePistonAccessor",
								"piston.EntitySectionPistonAccessor",
								"piston.ClassInstanceMultiMapPistonAccessor" ->
								LithiumOxideConfig.PISTON_ENTITY_ALLOC_ENABLED;
						default -> {
							LOGGER.error("No config rule matched LithiumOxide piston mixin '{}', disabling!", relativeName);
							yield false;
						}
					};
				}
				if (relativeName.startsWith("blockentity.")) {
					yield LithiumOxideConfig.BLOCK_ENTITY_COMPACTION_ENABLED;
				}
				if (relativeName.startsWith("palette.")) {
					yield LithiumOxideConfig.POW2_PALETTE_ENABLED;
				}
				if (relativeName.startsWith("ai.")) {
					yield switch (relativeName) {
						case "ai.PoiCompetitorScanMixin",
								"ai.BrainJobSiteMixin",
								"ai.VillagerJobSiteMixin",
								"ai.ServerLevelJobSiteMixin",
								"ai.ServerLevelEntityCallbacksJobSiteMixin" ->
								LithiumOxideConfig.POI_COMPETITOR_INDEX_ENABLED;
						case "ai.NearestLivingEntitySensorMixin" ->
								LithiumOxideConfig.LAZY_NEAREST_ENTITIES_ENABLED
										|| LithiumOxideConfig.SOA_NEAREST_ENTITY_SCAN_ENABLED;
						case "ai.NearestVisibleLivingEntitiesMixin" ->
								LithiumOxideConfig.LAZY_NEAREST_ENTITIES_ENABLED;
						case "ai.SetLookAndInteractMixin" ->
								LithiumOxideConfig.SET_LOOK_AND_INTERACT_ENABLED
										|| LithiumOxideConfig.PLAYER_SPATIAL_LOOKUP_ENABLED;
						case "ai.ServerLevelPlayerGridMixin",
								"ai.ServerPlayerGridMixin",
								"ai.EntityPlayerGridMixin",
								"ai.SetEntityLookTargetMixin",
								"ai.SetEntityLookTargetSometimesMixin",
								"ai.PlayerSensorMixin",
								"ai.PiglinAiLookTargetMixin" ->
								LithiumOxideConfig.PLAYER_SPATIAL_LOOKUP_ENABLED;
						case "ai.TargetingConditionsMixin",
								"ai.LivingEntityVisibilityMixin",
								"ai.EntityEquipmentVisibilityMixin" ->
								LithiumOxideConfig.FAST_TARGETING_CONDITIONS_ENABLED;
						case "ai.PiglinSpecificSensorMixin" ->
								LithiumOxideConfig.FAST_PIGLIN_SENSOR_ENABLED;
						case "ai.AcquirePoiBitmaskMixin",
								"ai.PoiManagerBitmaskMixin",
								"ai.PoiRecordBitmaskMixin",
								"ai.PoiSectionBitmaskMixin",
								"ai.SectionStorageBitmaskMixin" ->
								LithiumOxideConfig.POI_BITMASK_INDEX_ENABLED;
						case "ai.BehaviorEntryConditionMixin",
								"ai.BrainSchedulerMixin",
								"ai.GateBehaviorEntryConditionMixin",
								"ai.MemoryModuleTypeBitMixin",
								"ai.MemorySlotTrackerMixin",
								"ai.WakeUpMixin" ->
								LithiumOxideConfig.FAST_BRAIN_SCHEDULER_ENABLED;
						case "ai.EntityTypeSensorMixin",
								"ai.GolemSensorMixin",
								"ai.NearestVisibleLivingEntitySensorMixin",
								"ai.VillagerBabiesSensorMixin" ->
								LithiumOxideConfig.FAST_VILLAGER_SENSORS_ENABLED;
						default -> {
							LOGGER.error("No config rule matched LithiumOxide AI mixin '{}', disabling!", relativeName);
							yield false;
						}
					};
				}
				LOGGER.error("No config rule matched LithiumOxide mixin '{}', disabling!", relativeName);
				yield false;
			}
		};

		if (LithiumOxideConfig.DEBUG_MODE) {
			LOGGER.info("{} mixin '{}' for target '{}'", enabled ? "Enabling" : "Disabling", relativeName, targetClassName);
		} else if (!enabled) {
			LOGGER.info("Disabling mixin '{}' due to LithiumOxide configuration", relativeName);
		}
		return enabled;
	}

	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
	}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
	}

	@Override
	public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
	}
}
