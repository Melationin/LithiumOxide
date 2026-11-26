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
 * Centralized Mixin-load-time configuration for LithiumOxide.
 *
 * <p>{@code config/lithiumoxide.properties} plus JVM {@code -D} overrides determine the
 * {@code static final boolean} flags read by {@link com.lithiumoxide.mixin.LithiumOxideMixinPlugin}.
 * Disabled optimizations are never injected into Minecraft bytecode, and any shared-mixin
 * feature checks constant-fold to zero overhead in HotSpot C2.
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
	public static final String KEY_ENTITY_COLLISION_CACHE = "mixin.entity.collision_cache";

	public enum Option {
		LAST_SECTION_CACHE(
				KEY_LAST_SECTION_CACHE, true,
				"1-slot lastSection direct-read cache on ServerLevel.getBlockState / getFluidState."
		),
		ENTITY_PUSH(
				KEY_ENTITY_PUSH, true,
				"SoA entity push & cramming pass on ServerLevel (LivingEntity.pushEntities)."
		),
		ENTITY_PUSH_SINGLE_DIV(
				KEY_ENTITY_PUSH_SINGLE_DIV, false,
				"Optional 1-ULP single-division reciprocal approximation inside entity push (requires mixin.entity.push_cramming=true)."
		),
		EXPLOSIONS(
				KEY_EXPLOSIONS, true,
				"Precomputed 1352-ray resistance cache & 2-bit entity collision grid for explosions."
		),
		BLOCK_ENTITY_COMPACTION(
				KEY_BLOCK_ENTITY_COMPACTION, true,
				"O(N) single-pass compacting iterator for Level.tickBlockEntities()."
		),
		POW2_PALETTE(
				KEY_POW2_PALETTE, true,
				"Power-of-two palette bit-width rounding (shift+mask SimpleBitStorage + wire repacking)."
		),
		POI_COMPETITOR_INDEX(
				KEY_POI_COMPETITOR_INDEX, true,
				"Per-ServerLevel O(1) reverse JOB_SITE claim index for Villager PoiCompetitorScan."
		),
		LAZY_NEAREST_ENTITIES(
				KEY_LAZY_NEAREST_ENTITIES, true,
				"Lazy distance-sorted NEAREST_LIVING_ENTITIES + coordinated NearestVisibleLivingEntities."
		),
		SET_LOOK_AND_INTERACT(
				KEY_SET_LOOK_AND_INTERACT, true,
				"Check entity type before squared distance inside SetLookAndInteract predicate."
		),
		PLAYER_SPATIAL_LOOKUP(
				KEY_PLAYER_SPATIAL_LOOKUP, true,
				"Direct player-list (<6) & 64x64 2D player spatial bucket (>=6) lookup for player-only AI tasks/sensors."
		),
		DIRECT_SECTION_ITERATION(
				KEY_DIRECT_SECTION_ITERATION, true,
				"Zero-wrapper indexed iteration in EntitySection.getEntities(EntityTypeTest, AABB, consumer)."
		),
		FAST_TARGETING_CONDITIONS(
				KEY_FAST_TARGETING_CONDITIONS, true,
				"Range-first lower/upper-bound pruning in TargetingConditions and MOB_VISIBILITY equipment tracking."
		),
		FAST_LINE_OF_SIGHT(
				KEY_FAST_LINE_OF_SIGHT, true,
				"Allocation-free same-block static empty-collision fast path in LivingEntity.hasLineOfSight."
		),
		SYNCHED_DATA_CACHE(
				KEY_SYNCHED_DATA_CACHE, true,
				"Direct primitive caches for Entity.DATA_SHARED_FLAGS_ID, LivingEntity.DATA_HEALTH_ID, and Piglin.DATA_BABY_ID."
		),
		FAST_PIGLIN_SENSOR(
				KEY_FAST_PIGLIN_SENSOR, true,
				"Single-pass direct PiglinSpecificSensor with read-only LOS check and reusable adult piglin lists."
		),
		POI_BITMASK_INDEX(
				KEY_POI_BITMASK_INDEX, true,
				"Per-chunk-column & sub-chunk 64-bit POI bitmask index for O(1) section/chunk pruning in PoiManager & AcquirePoi."
		),
		FAST_BRAIN_SCHEDULER(
				KEY_FAST_BRAIN_SCHEDULER, true,
				"Brain memory-presence bitmask pruning, compiled flat task table, timed-slots expiry list, and WakeUp condition flip."
		),
		FAST_VILLAGER_SENSORS(
				KEY_FAST_VILLAGER_SENSORS, true,
				"EntityType villager-sensor flags & summary short-circuits in GolemSensor, VillagerBabiesSensor, and VillagerHostilesSensor."
		),
		SOA_NEAREST_ENTITY_SCAN(
				KEY_SOA_NEAREST_ENTITY_SCAN, true,
				"Reuse PushSectionSoA livingBits & SoA AABBs in NearestLivingEntitySensor (requires mixin.entity.push_cramming=true)."
		),
		VEHICLE_PUSH_SOA(
				KEY_VEHICLE_PUSH_SOA, true,
				"Reuse PushSectionSoA visibleBits & minecartBits for Minecart and Boat push/pickup range queries (requires mixin.entity.push_cramming=true)."
		),
		PISTON_ALLOC_INLINE(
				KEY_PISTON_ALLOC_INLINE, true,
				"Allocation-free & inlined piston signal/structure checks, precomputed states, and zero-HashMap fast paths."
		),
		PISTON_ENTITY_ALLOC(
				KEY_PISTON_ENTITY_ALLOC, true,
				"Zero-alloc scalar entity sweep/sticking checks and cached head states in PistonMovingBlockEntity."
		),
		FAST_SHAPE_UPDATE(
				KEY_FAST_SHAPE_UPDATE, true,
				"Zero-BlockPos coordinate-first PP shape & NC neighbor update pruning and pooled CollectingNeighborUpdater entries."
		),
		ENTITY_COLLISION_CACHE(
				KEY_ENTITY_COLLISION_CACHE, true,
				"Per-entity live-verified blocker cache, generic step-up interval-coverage short-circuit, and zero-alloc supporting-block search."
		);

		public final String key;
		public final boolean defaultValue;
		public final String comment;

		Option(String key, boolean defaultValue, String comment) {
			this.key = key;
			this.defaultValue = defaultValue;
			this.comment = comment;
		}
	}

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
	public static final boolean ENTITY_COLLISION_CACHE_ENABLED;
	public static final boolean DEBUG_STATS_ENABLED;

	public static final int OPTION_COUNT = Option.values().length;
	public static final int OVERRIDE_COUNT;
	public static final Path CONFIG_PATH;

	private static final Logger LOGGER = LoggerFactory.getLogger("lithiumoxide");

	private static final Map<String, Boolean> DEFAULTS;
	private static final Set<String> GROUP_KEYS = Set.of(
			KEY_MIXIN_ROOT, KEY_WORLD_GROUP, KEY_ENTITY_GROUP, KEY_CHUNK_GROUP, KEY_AI_GROUP
	);

	static {
		final Map<String, Boolean> defaults = new LinkedHashMap<>(OPTION_COUNT * 2);
		for (Option opt : Option.values()) {
			defaults.put(opt.key, opt.defaultValue);
		}
		DEFAULTS = Collections.unmodifiableMap(defaults);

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
		ENTITY_COLLISION_CACHE_ENABLED = result.effective.get(KEY_ENTITY_COLLISION_CACHE);
		DEBUG_STATS_ENABLED = result.debugStats;
		OVERRIDE_COUNT = result.overrideCount;
	}

	private LithiumOxideConfig() {
	}

	/**
	 * Ensures class static initialization has completed.
	 */
	public static void init() {
		// Trigger <clinit>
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

		// Dependent options cannot be active if their parent PushSectionSoA feature is disabled
		if (!values.get(KEY_ENTITY_PUSH)) {
			values.put(KEY_ENTITY_PUSH_SINGLE_DIV, Boolean.FALSE);
			values.put(KEY_SOA_NEAREST_ENTITY_SCAN, Boolean.FALSE);
			values.put(KEY_VEHICLE_PUSH_SOA, Boolean.FALSE);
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
		for (String group : GROUP_KEYS) {
			if (!KEY_MIXIN_ROOT.equals(group) && !groupValues.get(group)) {
				applyGroupOverride(values, group, false);
			}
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
		final StringBuilder sb = new StringBuilder(2048);
		sb.append("# This is the configuration file for LithiumOxide.\n");
		sb.append("#\n");
		sb.append("# Uncomment any option below to override its default value (restart required).\n");
		sb.append("# Parent prefixes (e.g. mixin.world=false) also disable all child options.\n");
		sb.append("# JVM system properties (-Dlithiumoxide.<key>=true|false or\n");
		sb.append("# -Dlithiumoxide.options.<key>=true|false) take highest priority over this file.\n");
		sb.append("#\n");
		sb.append("# By default, all options below are commented out and use their default values.\n");
		for (Option opt : Option.values()) {
			sb.append('\n');
			sb.append("# ").append(opt.comment).append('\n');
			sb.append("# Default: ").append(opt.defaultValue).append('\n');
			sb.append("# ").append(opt.key).append('=').append(opt.defaultValue).append('\n');
		}
		try {
			final Path parent = path.getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			Files.writeString(path, sb.toString(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			LOGGER.warn("Could not write default configuration file for LithiumOxide at {}", path, e);
		}
	}

	private record LoadResult(Map<String, Boolean> effective, int overrideCount, boolean debugStats) {
	}
}
