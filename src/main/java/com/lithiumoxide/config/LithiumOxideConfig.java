package com.lithiumoxide.config;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * Centralized configuration for LithiumOxide.
 *
 * <p>Layer 1 (Mixin load time): {@code config/lithiumoxide.properties} plus JVM {@code -D}
 * overrides determine the {@code static final boolean} flags read by
 * {@link com.lithiumoxide.mixin.LithiumOxideMixinPlugin}. When {@link #DEBUG_MODE} is
 * {@code false}, every {@code is*Enabled()} helper constant-folds in HotSpot C2 with zero
 * runtime overhead.
 *
 * <p>Layer 2 (Runtime debug mode, {@code -Dlithiumoxide.debug=true}): any Mixin-loaded
 * optimization can be temporarily toggled ON/OFF live via {@code /lithiumoxide}.
 */
public final class LithiumOxideConfig {
	public static final String KEY_MIXIN_ROOT = "mixin";
	public static final String KEY_WORLD_GROUP = "mixin.world";
	public static final String KEY_ENTITY_GROUP = "mixin.entity";
	public static final String KEY_CHUNK_GROUP = "mixin.chunk";
	public static final String KEY_AI_GROUP = "mixin.ai";

	public static final String KEY_LAST_SECTION_CACHE = "mixin.world.last_section_cache";
	public static final String KEY_ENTITY_PUSH = "mixin.entity.push_cramming";
	public static final String KEY_ENTITY_PUSH_SINGLE_DIV = "mixin.entity.push_cramming.single_div";
	public static final String KEY_EXPLOSIONS = "mixin.world.explosions";
	public static final String KEY_BLOCK_ENTITY_COMPACTION = "mixin.world.block_entity_compaction";
	public static final String KEY_POW2_PALETTE = "mixin.chunk.pow2_palette";
	public static final String KEY_POI_COMPETITOR_INDEX = "mixin.ai.poi_competitor_index";
	public static final String KEY_LAZY_NEAREST_ENTITIES = "mixin.ai.lazy_nearest_entities";
	public static final String KEY_SET_LOOK_AND_INTERACT = "mixin.ai.set_look_and_interact";
	public static final String KEY_PLAYER_SPATIAL_LOOKUP = "mixin.ai.player_spatial_lookup";
	public static final String KEY_DIRECT_SECTION_ITERATION = "mixin.entity.direct_section_iteration";
	public static final String KEY_FAST_TARGETING_CONDITIONS = "mixin.ai.fast_targeting_conditions";
	public static final String KEY_FAST_LINE_OF_SIGHT = "mixin.entity.fast_line_of_sight";
	public static final String KEY_SYNCHED_DATA_CACHE = "mixin.entity.synched_data_cache";
	public static final String KEY_FAST_PIGLIN_SENSOR = "mixin.ai.fast_piglin_sensor";
	public static final String KEY_POI_BITMASK_INDEX = "mixin.ai.poi_bitmask_index";
	public static final String KEY_FAST_BRAIN_SCHEDULER = "mixin.ai.fast_brain_scheduler";
	public static final String KEY_FAST_VILLAGER_SENSORS = "mixin.ai.fast_villager_sensors";
	public static final String KEY_SOA_NEAREST_ENTITY_SCAN = "mixin.ai.soa_nearest_entity_scan";
	public static final String KEY_VEHICLE_PUSH_SOA = "mixin.entity.vehicle_push_soa";
	public static final String KEY_PISTON_ALLOC_INLINE = "mixin.world.piston_alloc_inline";
	public static final String KEY_PISTON_ENTITY_ALLOC = "mixin.world.piston_entity_alloc";
	public static final String KEY_FAST_SHAPE_UPDATE = "mixin.world.fast_shape_update";

	public static final boolean DEBUG_MODE = Boolean.getBoolean("lithiumoxide.debug");

	public static final boolean LAST_SECTION_ENABLED;
	public static final boolean ENTITY_PUSH_ENABLED;
	public static final boolean ENTITY_PUSH_SINGLE_DIV_ENABLED;
	public static final boolean EXPLOSION_ENABLED;
	public static final boolean BLOCK_ENTITY_COMPACTION_ENABLED;
	public static final boolean POW2_PALETTE_ENABLED;
	public static final boolean POI_COMPETITOR_INDEX_ENABLED;
	public static final boolean LAZY_NEAREST_ENTITIES_ENABLED;
	public static final boolean SET_LOOK_AND_INTERACT_ENABLED;
	public static final boolean PLAYER_SPATIAL_LOOKUP_ENABLED;
	public static final boolean DIRECT_SECTION_ITERATION_ENABLED;
	public static final boolean FAST_TARGETING_CONDITIONS_ENABLED;
	public static final boolean FAST_LINE_OF_SIGHT_ENABLED;
	public static final boolean SYNCHED_DATA_CACHE_ENABLED;
	public static final boolean FAST_PIGLIN_SENSOR_ENABLED;
	public static final boolean POI_BITMASK_INDEX_ENABLED;
	public static final boolean FAST_BRAIN_SCHEDULER_ENABLED;
	public static final boolean FAST_VILLAGER_SENSORS_ENABLED;
	public static final boolean SOA_NEAREST_ENTITY_SCAN_ENABLED;
	public static final boolean VEHICLE_PUSH_SOA_ENABLED;
	public static final boolean PISTON_ALLOC_INLINE_ENABLED;
	public static final boolean PISTON_ENTITY_ALLOC_ENABLED;
	public static final boolean FAST_SHAPE_UPDATE_ENABLED;
	public static final boolean DEBUG_STATS_ENABLED;

	public static final int OPTION_COUNT = 23;
	public static final int OVERRIDE_COUNT;
	public static final Path CONFIG_PATH;

	private static final Logger LOGGER = LoggerFactory.getLogger("lithiumoxide");

	private static final Map<String, Boolean> DEFAULTS;
	private static final Set<String> GROUP_KEYS;

	private static volatile boolean runtimeLastSection;
	private static volatile boolean runtimeEntityPush;
	private static volatile boolean runtimeEntityPushSingleDiv;
	private static volatile boolean runtimeExplosion;
	private static volatile boolean runtimeBlockEntityCompaction;
	private static volatile boolean runtimePow2Palette;
	private static volatile boolean runtimePoiCompetitorIndex;
	private static volatile boolean runtimeLazyNearestEntities;
	private static volatile boolean runtimeSetLookAndInteract;
	private static volatile boolean runtimePlayerSpatialLookup;
	private static volatile boolean runtimeDirectSectionIteration;
	private static volatile boolean runtimeFastTargetingConditions;
	private static volatile boolean runtimeFastLineOfSight;
	private static volatile boolean runtimeSynchedDataCache;
	private static volatile boolean runtimeFastPiglinSensor;
	private static volatile boolean runtimePoiBitmaskIndex;
	private static volatile boolean runtimeFastBrainScheduler;
	private static volatile boolean runtimeFastVillagerSensors;
	private static volatile boolean runtimeSoaNearestEntityScan;
	private static volatile boolean runtimeVehiclePushSoa;
	private static volatile boolean runtimePistonAllocInline;
	private static volatile boolean runtimePistonEntityAlloc;
	private static volatile boolean runtimeDebugStats;

	static {
		final Map<String, Boolean> defaults = new LinkedHashMap<>();
		defaults.put(KEY_LAST_SECTION_CACHE, Boolean.TRUE);
		defaults.put(KEY_ENTITY_PUSH, Boolean.TRUE);
		defaults.put(KEY_ENTITY_PUSH_SINGLE_DIV, Boolean.FALSE);
		defaults.put(KEY_EXPLOSIONS, Boolean.TRUE);
		defaults.put(KEY_BLOCK_ENTITY_COMPACTION, Boolean.TRUE);
		defaults.put(KEY_POW2_PALETTE, Boolean.TRUE);
		defaults.put(KEY_POI_COMPETITOR_INDEX, Boolean.TRUE);
		defaults.put(KEY_LAZY_NEAREST_ENTITIES, Boolean.TRUE);
		defaults.put(KEY_SET_LOOK_AND_INTERACT, Boolean.TRUE);
		defaults.put(KEY_PLAYER_SPATIAL_LOOKUP, Boolean.TRUE);
		defaults.put(KEY_DIRECT_SECTION_ITERATION, Boolean.TRUE);
		defaults.put(KEY_FAST_TARGETING_CONDITIONS, Boolean.TRUE);
		defaults.put(KEY_FAST_LINE_OF_SIGHT, Boolean.TRUE);
		defaults.put(KEY_SYNCHED_DATA_CACHE, Boolean.TRUE);
		defaults.put(KEY_FAST_PIGLIN_SENSOR, Boolean.TRUE);
		defaults.put(KEY_POI_BITMASK_INDEX, Boolean.TRUE);
		defaults.put(KEY_FAST_BRAIN_SCHEDULER, Boolean.TRUE);
		defaults.put(KEY_FAST_VILLAGER_SENSORS, Boolean.TRUE);
		defaults.put(KEY_SOA_NEAREST_ENTITY_SCAN, Boolean.TRUE);
		defaults.put(KEY_VEHICLE_PUSH_SOA, Boolean.TRUE);
		defaults.put(KEY_PISTON_ALLOC_INLINE, Boolean.TRUE);
		defaults.put(KEY_PISTON_ENTITY_ALLOC, Boolean.TRUE);
		defaults.put(KEY_FAST_SHAPE_UPDATE, Boolean.TRUE);
		DEFAULTS = Collections.unmodifiableMap(defaults);

		GROUP_KEYS = Set.of(KEY_MIXIN_ROOT, KEY_WORLD_GROUP, KEY_ENTITY_GROUP, KEY_CHUNK_GROUP, KEY_AI_GROUP);

		CONFIG_PATH = resolveConfigPath();
		final LoadResult result = loadConfiguration(CONFIG_PATH);

		LAST_SECTION_ENABLED = result.effective.get(KEY_LAST_SECTION_CACHE);
		ENTITY_PUSH_ENABLED = result.effective.get(KEY_ENTITY_PUSH);
		ENTITY_PUSH_SINGLE_DIV_ENABLED = result.effective.get(KEY_ENTITY_PUSH_SINGLE_DIV);
		EXPLOSION_ENABLED = result.effective.get(KEY_EXPLOSIONS);
		BLOCK_ENTITY_COMPACTION_ENABLED = result.effective.get(KEY_BLOCK_ENTITY_COMPACTION);
		POW2_PALETTE_ENABLED = result.effective.get(KEY_POW2_PALETTE);
		POI_COMPETITOR_INDEX_ENABLED = result.effective.get(KEY_POI_COMPETITOR_INDEX);
		LAZY_NEAREST_ENTITIES_ENABLED = result.effective.get(KEY_LAZY_NEAREST_ENTITIES);
		SET_LOOK_AND_INTERACT_ENABLED = result.effective.get(KEY_SET_LOOK_AND_INTERACT);
		PLAYER_SPATIAL_LOOKUP_ENABLED = result.effective.get(KEY_PLAYER_SPATIAL_LOOKUP);
		DIRECT_SECTION_ITERATION_ENABLED = result.effective.get(KEY_DIRECT_SECTION_ITERATION);
		FAST_TARGETING_CONDITIONS_ENABLED = result.effective.get(KEY_FAST_TARGETING_CONDITIONS);
		FAST_LINE_OF_SIGHT_ENABLED = result.effective.get(KEY_FAST_LINE_OF_SIGHT);
		SYNCHED_DATA_CACHE_ENABLED = result.effective.get(KEY_SYNCHED_DATA_CACHE);
		FAST_PIGLIN_SENSOR_ENABLED = result.effective.get(KEY_FAST_PIGLIN_SENSOR);
		POI_BITMASK_INDEX_ENABLED = result.effective.get(KEY_POI_BITMASK_INDEX);
		FAST_BRAIN_SCHEDULER_ENABLED = result.effective.get(KEY_FAST_BRAIN_SCHEDULER);
		FAST_VILLAGER_SENSORS_ENABLED = result.effective.get(KEY_FAST_VILLAGER_SENSORS);
		SOA_NEAREST_ENTITY_SCAN_ENABLED = result.effective.get(KEY_SOA_NEAREST_ENTITY_SCAN);
		VEHICLE_PUSH_SOA_ENABLED = result.effective.get(KEY_VEHICLE_PUSH_SOA);
		PISTON_ALLOC_INLINE_ENABLED = result.effective.get(KEY_PISTON_ALLOC_INLINE);
		PISTON_ENTITY_ALLOC_ENABLED = result.effective.get(KEY_PISTON_ENTITY_ALLOC);
		FAST_SHAPE_UPDATE_ENABLED = result.effective.get(KEY_FAST_SHAPE_UPDATE);
		DEBUG_STATS_ENABLED = result.debugStats;
		OVERRIDE_COUNT = result.overrideCount;

		runtimeLastSection = LAST_SECTION_ENABLED;
		runtimeEntityPush = ENTITY_PUSH_ENABLED;
		runtimeEntityPushSingleDiv = ENTITY_PUSH_SINGLE_DIV_ENABLED;
		runtimeExplosion = EXPLOSION_ENABLED;
		runtimeBlockEntityCompaction = BLOCK_ENTITY_COMPACTION_ENABLED;
		runtimePow2Palette = POW2_PALETTE_ENABLED;
		runtimePoiCompetitorIndex = POI_COMPETITOR_INDEX_ENABLED;
		runtimeLazyNearestEntities = LAZY_NEAREST_ENTITIES_ENABLED;
		runtimeSetLookAndInteract = SET_LOOK_AND_INTERACT_ENABLED;
		runtimePlayerSpatialLookup = PLAYER_SPATIAL_LOOKUP_ENABLED;
		runtimeDirectSectionIteration = DIRECT_SECTION_ITERATION_ENABLED;
		runtimeFastTargetingConditions = FAST_TARGETING_CONDITIONS_ENABLED;
		runtimeFastLineOfSight = FAST_LINE_OF_SIGHT_ENABLED;
		runtimeSynchedDataCache = SYNCHED_DATA_CACHE_ENABLED;
		runtimeFastPiglinSensor = FAST_PIGLIN_SENSOR_ENABLED;
		runtimePoiBitmaskIndex = POI_BITMASK_INDEX_ENABLED;
		runtimeFastBrainScheduler = FAST_BRAIN_SCHEDULER_ENABLED;
		runtimeFastVillagerSensors = FAST_VILLAGER_SENSORS_ENABLED;
		runtimeSoaNearestEntityScan = SOA_NEAREST_ENTITY_SCAN_ENABLED;
		runtimeVehiclePushSoa = VEHICLE_PUSH_SOA_ENABLED;
		runtimePistonAllocInline = PISTON_ALLOC_INLINE_ENABLED;
		runtimePistonEntityAlloc = PISTON_ENTITY_ALLOC_ENABLED;
		runtimeDebugStats = DEBUG_STATS_ENABLED;
	}

	private LithiumOxideConfig() {
	}

	/**
	 * Ensures class static initialization has completed.
	 */
	public static void init() {
		// Trigger <clinit>
	}

	public static boolean isLastSectionEnabled() {
		return !DEBUG_MODE ? LAST_SECTION_ENABLED : runtimeLastSection;
	}

	public static boolean isEntityPushEnabled() {
		return !DEBUG_MODE ? ENTITY_PUSH_ENABLED : runtimeEntityPush;
	}

	public static boolean isEntityPushSingleDivEnabled() {
		return !DEBUG_MODE ? ENTITY_PUSH_SINGLE_DIV_ENABLED : runtimeEntityPushSingleDiv;
	}

	public static boolean isExplosionEnabled() {
		return !DEBUG_MODE ? EXPLOSION_ENABLED : runtimeExplosion;
	}

	public static boolean isBlockEntityCompactionEnabled() {
		return !DEBUG_MODE ? BLOCK_ENTITY_COMPACTION_ENABLED : runtimeBlockEntityCompaction;
	}

	public static boolean isPow2PaletteEnabled() {
		return !DEBUG_MODE ? POW2_PALETTE_ENABLED : runtimePow2Palette;
	}

	public static boolean isPoiCompetitorIndexEnabled() {
		return !DEBUG_MODE ? POI_COMPETITOR_INDEX_ENABLED : runtimePoiCompetitorIndex;
	}

	public static boolean isLazyNearestEntitiesEnabled() {
		return !DEBUG_MODE ? LAZY_NEAREST_ENTITIES_ENABLED : runtimeLazyNearestEntities;
	}

	public static boolean isSetLookAndInteractEnabled() {
		return !DEBUG_MODE ? SET_LOOK_AND_INTERACT_ENABLED : runtimeSetLookAndInteract;
	}

	public static boolean isPlayerSpatialLookupEnabled() {
		return !DEBUG_MODE ? PLAYER_SPATIAL_LOOKUP_ENABLED : runtimePlayerSpatialLookup;
	}

	public static boolean isDirectSectionIterationEnabled() {
		return !DEBUG_MODE ? DIRECT_SECTION_ITERATION_ENABLED : runtimeDirectSectionIteration;
	}

	public static boolean isFastTargetingConditionsEnabled() {
		return !DEBUG_MODE ? FAST_TARGETING_CONDITIONS_ENABLED : runtimeFastTargetingConditions;
	}

	public static boolean isFastLineOfSightEnabled() {
		return !DEBUG_MODE ? FAST_LINE_OF_SIGHT_ENABLED : runtimeFastLineOfSight;
	}

	public static boolean isSynchedDataCacheEnabled() {
		return !DEBUG_MODE ? SYNCHED_DATA_CACHE_ENABLED : runtimeSynchedDataCache;
	}

	public static boolean isFastPiglinSensorEnabled() {
		return !DEBUG_MODE ? FAST_PIGLIN_SENSOR_ENABLED : runtimeFastPiglinSensor;
	}

	public static boolean isPoiBitmaskIndexEnabled() {
		return !DEBUG_MODE ? POI_BITMASK_INDEX_ENABLED : runtimePoiBitmaskIndex;
	}

	public static boolean isFastBrainSchedulerEnabled() {
		return !DEBUG_MODE ? FAST_BRAIN_SCHEDULER_ENABLED : runtimeFastBrainScheduler;
	}

	public static boolean isFastVillagerSensorsEnabled() {
		return !DEBUG_MODE ? FAST_VILLAGER_SENSORS_ENABLED : runtimeFastVillagerSensors;
	}

	public static boolean isSoaNearestEntityScanEnabled() {
		return !DEBUG_MODE ? SOA_NEAREST_ENTITY_SCAN_ENABLED : runtimeSoaNearestEntityScan;
	}

	public static boolean isVehiclePushSoaEnabled() {
		return !DEBUG_MODE ? VEHICLE_PUSH_SOA_ENABLED : runtimeVehiclePushSoa;
	}

	public static boolean isPistonAllocInlineEnabled() {
		return !DEBUG_MODE ? PISTON_ALLOC_INLINE_ENABLED : runtimePistonAllocInline;
	}

	public static boolean isPistonEntityAllocEnabled() {
		return !DEBUG_MODE ? PISTON_ENTITY_ALLOC_ENABLED : runtimePistonEntityAlloc;
	}

	public static boolean isDebugStatsEnabled() {
		return !DEBUG_MODE ? DEBUG_STATS_ENABLED : runtimeDebugStats;
	}

	public static void setRuntimeLastSection(boolean enabled) {
		runtimeLastSection = enabled;
	}

	public static void setRuntimeEntityPush(boolean enabled) {
		runtimeEntityPush = enabled;
	}

	public static void setRuntimeEntityPushSingleDiv(boolean enabled) {
		runtimeEntityPushSingleDiv = enabled;
	}

	public static void setRuntimeExplosion(boolean enabled) {
		runtimeExplosion = enabled;
	}

	public static void setRuntimeBlockEntityCompaction(boolean enabled) {
		runtimeBlockEntityCompaction = enabled;
	}

	public static void setRuntimePow2Palette(boolean enabled) {
		runtimePow2Palette = enabled;
	}

	public static void setRuntimePoiCompetitorIndex(boolean enabled) {
		runtimePoiCompetitorIndex = enabled;
	}

	public static void setRuntimeLazyNearestEntities(boolean enabled) {
		runtimeLazyNearestEntities = enabled;
	}

	public static void setRuntimeSetLookAndInteract(boolean enabled) {
		runtimeSetLookAndInteract = enabled;
	}

	public static void setRuntimePlayerSpatialLookup(boolean enabled) {
		runtimePlayerSpatialLookup = enabled;
	}

	public static void setRuntimeDirectSectionIteration(boolean enabled) {
		runtimeDirectSectionIteration = enabled;
	}

	public static void setRuntimeFastTargetingConditions(boolean enabled) {
		runtimeFastTargetingConditions = enabled;
	}

	public static void setRuntimeFastLineOfSight(boolean enabled) {
		runtimeFastLineOfSight = enabled;
	}

	public static void setRuntimeSynchedDataCache(boolean enabled) {
		runtimeSynchedDataCache = enabled;
	}

	public static void setRuntimeFastPiglinSensor(boolean enabled) {
		runtimeFastPiglinSensor = enabled;
	}

	public static void setRuntimePoiBitmaskIndex(boolean enabled) {
		runtimePoiBitmaskIndex = enabled;
	}

	public static void setRuntimeFastBrainScheduler(boolean enabled) {
		runtimeFastBrainScheduler = enabled;
	}

	public static void setRuntimeFastVillagerSensors(boolean enabled) {
		runtimeFastVillagerSensors = enabled;
	}

	public static void setRuntimeSoaNearestEntityScan(boolean enabled) {
		runtimeSoaNearestEntityScan = enabled;
	}

	public static void setRuntimeVehiclePushSoa(boolean enabled) {
		runtimeVehiclePushSoa = enabled;
	}

	public static void setRuntimePistonAllocInline(boolean enabled) {
		runtimePistonAllocInline = enabled;
	}

	public static void setRuntimePistonEntityAlloc(boolean enabled) {
		runtimePistonEntityAlloc = enabled;
	}

	public static void setRuntimeDebugStats(boolean enabled) {
		runtimeDebugStats = enabled;
	}

	private static Path resolveConfigPath() {
		return FabricLoader.getInstance().getConfigDir().resolve("lithiumoxide.properties");
	}

	private static LoadResult loadConfiguration(Path path) {
		final Map<String, Boolean> values = new LinkedHashMap<>(DEFAULTS);
		final Map<String, Boolean> groupValues = new LinkedHashMap<>();
		for (String group : GROUP_KEYS) {
			groupValues.put(group, Boolean.TRUE);
		}
		final Set<String> overriddenKeys = new LinkedHashSet<>();

		if (Files.exists(path)) {
			final Properties props = new Properties();
			try (InputStream in = Files.newInputStream(path)) {
				props.load(in);
			} catch (IOException e) {
				throw new RuntimeException("Could not load configuration file for LithiumOxide: " + path, e);
			}
			for (Map.Entry<Object, Object> entry : props.entrySet()) {
				final String key = String.valueOf(entry.getKey()).trim();
				final String rawValue = String.valueOf(entry.getValue()).trim();
				final Boolean parsed = parseBooleanStrict(rawValue);
				if (parsed == null) {
					LOGGER.warn("Invalid value '{}' encountered for configuration key '{}', ignoring", rawValue, key);
					continue;
				}
				if (DEFAULTS.containsKey(key)) {
					values.put(key, parsed);
					overriddenKeys.add(key);
				} else if (GROUP_KEYS.contains(key)) {
					groupValues.put(key, parsed);
					overriddenKeys.add(key);
				} else {
					LOGGER.warn("No configuration key exists with name '{}', ignoring", key);
				}
			}
		} else {
			writeDefaultConfig(path);
		}

		// Apply hierarchical parent disables from config file
		applyParentHierarchy(values, groupValues);

		// Apply JVM -D overrides (highest priority over lithiumoxide.properties)
		for (String group : GROUP_KEYS) {
			final Boolean jvmGroup = readJvmOverride(group);
			if (jvmGroup != null) {
				groupValues.put(group, jvmGroup);
				overriddenKeys.add(group);
				applyGroupOverride(values, group, jvmGroup);
			}
		}

		for (String key : DEFAULTS.keySet()) {
			final Boolean jvmVal = readJvmOverride(key);
			if (jvmVal != null) {
				values.put(key, jvmVal);
				overriddenKeys.add(key);
			}
		}

		// Backwards-compatible legacy -Dlithiumoxide.* system properties
		applyLegacyDisableOverride("lithiumoxide.disableEntityPush", KEY_ENTITY_PUSH, values, overriddenKeys);
		applyLegacyEnableOverride("lithiumoxide.fastPushSingleDiv", KEY_ENTITY_PUSH_SINGLE_DIV, values, overriddenKeys);
		applyLegacyDisableOverride("lithiumoxide.disableExplosion", KEY_EXPLOSIONS, values, overriddenKeys);
		applyLegacyDisableOverride("lithiumoxide.disableBlockEntityCompaction", KEY_BLOCK_ENTITY_COMPACTION, values, overriddenKeys);
		applyLegacyDisableOverride("lithiumoxide.disablePow2Palette", KEY_POW2_PALETTE, values, overriddenKeys);

		// Child option cannot be active if its parent feature is disabled
		if (!values.get(KEY_ENTITY_PUSH)) {
			values.put(KEY_ENTITY_PUSH_SINGLE_DIV, Boolean.FALSE);
		}

		boolean debugStats = Boolean.getBoolean("lithiumoxide.debugStats");
		final Boolean debugStatsOpt = readJvmOverride("debugStats");
		if (debugStatsOpt != null) {
			debugStats = debugStatsOpt;
		}
		final Boolean debugStatsSnake = readJvmOverride("debug_stats");
		if (debugStatsSnake != null) {
			debugStats = debugStatsSnake;
		}

		return new LoadResult(values, overriddenKeys.size(), debugStats);
	}

	private static void applyParentHierarchy(Map<String, Boolean> values, Map<String, Boolean> groupValues) {
		if (!groupValues.get(KEY_MIXIN_ROOT)) {
			applyGroupOverride(values, KEY_MIXIN_ROOT, false);
			return;
		}
		if (!groupValues.get(KEY_WORLD_GROUP)) {
			applyGroupOverride(values, KEY_WORLD_GROUP, false);
		}
		if (!groupValues.get(KEY_ENTITY_GROUP)) {
			applyGroupOverride(values, KEY_ENTITY_GROUP, false);
		}
		if (!groupValues.get(KEY_CHUNK_GROUP)) {
			applyGroupOverride(values, KEY_CHUNK_GROUP, false);
		}
		if (!groupValues.get(KEY_AI_GROUP)) {
			applyGroupOverride(values, KEY_AI_GROUP, false);
		}
	}

	private static void applyGroupOverride(Map<String, Boolean> values, String prefix, boolean enabled) {
		final String dotPrefix = prefix + ".";
		for (String key : DEFAULTS.keySet()) {
			if (key.startsWith(dotPrefix)) {
				values.put(key, enabled);
			}
		}
	}

	private static Boolean readJvmOverride(String key) {
		final String optionsProp = System.getProperty("lithiumoxide.options." + key);
		if (optionsProp != null) {
			final Boolean parsed = parseBooleanStrict(optionsProp.trim());
			if (parsed != null) {
				return parsed;
			}
			LOGGER.warn("Invalid JVM override value '{}' for lithiumoxide.options.{}, ignoring", optionsProp, key);
		}
		final String directProp = System.getProperty("lithiumoxide." + key);
		if (directProp != null) {
			final Boolean parsed = parseBooleanStrict(directProp.trim());
			if (parsed != null) {
				return parsed;
			}
			LOGGER.warn("Invalid JVM override value '{}' for lithiumoxide.{}, ignoring", directProp, key);
		}
		return null;
	}

	private static void applyLegacyDisableOverride(
			String property,
			String targetKey,
			Map<String, Boolean> values,
			Set<String> overriddenKeys
	) {
		final String raw = System.getProperty(property);
		if (raw == null) {
			return;
		}
		final Boolean parsed = parseBooleanStrict(raw.trim());
		if (parsed == null) {
			LOGGER.warn("Invalid legacy JVM value '{}' for {}, ignoring", raw, property);
			return;
		}
		values.put(targetKey, !parsed);
		overriddenKeys.add(targetKey);
	}

	private static void applyLegacyEnableOverride(
			String property,
			String targetKey,
			Map<String, Boolean> values,
			Set<String> overriddenKeys
	) {
		final String raw = System.getProperty(property);
		if (raw == null) {
			return;
		}
		final Boolean parsed = parseBooleanStrict(raw.trim());
		if (parsed == null) {
			LOGGER.warn("Invalid legacy JVM value '{}' for {}, ignoring", raw, property);
			return;
		}
		values.put(targetKey, parsed);
		overriddenKeys.add(targetKey);
	}

	private static Boolean parseBooleanStrict(String value) {
		if ("true".equalsIgnoreCase(value)) {
			return Boolean.TRUE;
		}
		if ("false".equalsIgnoreCase(value)) {
			return Boolean.FALSE;
		}
		return null;
	}

	private static void writeDefaultConfig(Path path) {
		final String content = """
				# This is the configuration file for LithiumOxide.
				#
				# Uncomment any option below to override its default value.
				# Parent prefixes (e.g. mixin.world=false) also disable all child options.
				# JVM system properties (-Dlithiumoxide.<key>=true|false or
				# -Dlithiumoxide.options.<key>=true|false) take highest priority over this file.
				#
				# By default, all options below are commented out and use their default values.

				# 1-slot lastSection direct-read cache on ServerLevel.getBlockState / getFluidState.
				# Default: true
				# mixin.world.last_section_cache=true

				# SoA entity push & cramming pass on ServerLevel (LivingEntity.pushEntities).
				# Default: true
				# mixin.entity.push_cramming=true

				# Optional 1-ULP single-division reciprocal approximation inside entity push.
				# Requires mixin.entity.push_cramming=true.
				# Default: false
				# mixin.entity.push_cramming.single_div=false

				# Precomputed 1352-ray resistance cache & 2-bit entity collision grid for explosions.
				# Default: true
				# mixin.world.explosions=true

				# O(N) single-pass compacting iterator for Level.tickBlockEntities().
				# Default: true
				# mixin.world.block_entity_compaction=true

				# Power-of-two palette bit-width rounding (shift+mask SimpleBitStorage + wire repacking).
				# Default: true
				# mixin.chunk.pow2_palette=true

				# Per-ServerLevel O(1) reverse JOB_SITE claim index for Villager PoiCompetitorScan.
				# Default: true
				# mixin.ai.poi_competitor_index=true

				# Lazy distance-sorted NEAREST_LIVING_ENTITIES + coordinated NearestVisibleLivingEntities.
				# Default: true
				# mixin.ai.lazy_nearest_entities=true

				# Check entity type before squared distance inside SetLookAndInteract predicate.
				# Default: true
				# mixin.ai.set_look_and_interact=true

				# Direct player-list (<6) & 64x64 2D player spatial bucket (>=6) lookup for player-only AI tasks/sensors.
				# Default: true
				# mixin.ai.player_spatial_lookup=true

				# Zero-wrapper indexed iteration in EntitySection.getEntities(EntityTypeTest, AABB, consumer).
				# Default: true
				# mixin.entity.direct_section_iteration=true

				# Range-first lower/upper-bound pruning in TargetingConditions and MOB_VISIBILITY equipment tracking.
				# Default: true
				# mixin.ai.fast_targeting_conditions=true

				# Allocation-free same-block static empty-collision fast path in LivingEntity.hasLineOfSight.
				# Default: true
				# mixin.entity.fast_line_of_sight=true

				# Direct primitive caches for Entity.DATA_SHARED_FLAGS_ID, LivingEntity.DATA_HEALTH_ID, and Piglin.DATA_BABY_ID.
				# Default: true
				# mixin.entity.synched_data_cache=true

				# Single-pass direct PiglinSpecificSensor with read-only LOS check and reusable adult piglin lists.
				# Default: true
				# mixin.ai.fast_piglin_sensor=true

				# Per-chunk-column & sub-chunk 64-bit POI bitmask index for O(1) section/chunk pruning in PoiManager & AcquirePoi.
				# Default: true
				# mixin.ai.poi_bitmask_index=true

				# Brain memory-presence bitmask pruning, compiled flat task table, timed-slots expiry list, and WakeUp condition flip.
				# Default: true
				# mixin.ai.fast_brain_scheduler=true

				# EntityType villager-sensor flags & summary short-circuits in GolemSensor, VillagerBabiesSensor, and VillagerHostilesSensor.
				# Default: true
				# mixin.ai.fast_villager_sensors=true

				# Reuse PushSectionSoA livingBits & SoA AABBs in NearestLivingEntitySensor (requires mixin.entity.push_cramming=true at runtime).
				# Default: true
				# mixin.ai.soa_nearest_entity_scan=true

				# Reuse PushSectionSoA visibleBits & minecartBits for Minecart and Boat push/pickup range queries (requires mixin.entity.push_cramming=true at runtime).
				# Default: true
				# mixin.entity.vehicle_push_soa=true

				# Allocation-free & inlined piston signal/structure checks, precomputed states, and zero-HashMap fast paths.
				# Default: true
				# mixin.world.piston_alloc_inline=true

				# Zero-alloc scalar entity sweep/sticking checks and cached head states in PistonMovingBlockEntity.
				# Default: true
				# mixin.world.piston_entity_alloc=true

				# Zero-BlockPos coordinate-first updateNeighbourShapes pruning and pooled SixWayShapeUpdate (static, restart required).
				# Default: true
				# mixin.world.fast_shape_update=true
				""";
		try {
			final Path parent = path.getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			Files.writeString(path, content, StandardCharsets.UTF_8);
		} catch (IOException e) {
			LOGGER.warn("Could not write default configuration file for LithiumOxide at {}", path, e);
		}
	}

	private record LoadResult(Map<String, Boolean> effective, int overrideCount, boolean debugStats) {
	}
}
