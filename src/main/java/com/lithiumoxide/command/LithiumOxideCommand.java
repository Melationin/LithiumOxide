package com.lithiumoxide.command;

import com.lithiumoxide.LastSectionCacheAccess;
import com.lithiumoxide.LithiumOxideStats;
import com.lithiumoxide.ai.BrainMemoryTrackerAccess;
import com.lithiumoxide.ai.PoiManagerBitmaskAccess;
import com.lithiumoxide.ai.SoaLivingEntityCollector;
import com.lithiumoxide.ai.VillagerSensorFlags;
import com.lithiumoxide.config.LithiumOxideConfig;
import com.lithiumoxide.push.ServerLevelPushAccess;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/**
 * Registers the {@code /lithiumoxide} in-game debug toggle command when
 * {@code -Dlithiumoxide.debug=true} is active.
 */
public final class LithiumOxideCommand {
	private static final String[] OPTION_NAMES = {
			"last_section",
			"entity_push",
			"entity_push_single_div",
			"explosion",
			"block_entity_compaction",
			"pow2_palette",
			"poi_competitor_index",
			"lazy_nearest_entities",
			"set_look_and_interact",
			"player_spatial_lookup",
			"direct_section_iteration",
			"fast_targeting_conditions",
			"fast_line_of_sight",
			"synched_data_cache",
			"fast_piglin_sensor",
			"poi_bitmask_index",
			"fast_brain_scheduler",
			"fast_villager_sensors",
			"soa_nearest_entity_scan",
			"vehicle_push_soa",
			"piston_alloc_inline",
			"piston_entity_alloc",
			"fast_shape_update",
			"debug_stats"
	};

	private static final String[] CORE_OPTIONS = {
			"last_section",
			"entity_push",
			"explosion",
			"block_entity_compaction",
			"pow2_palette",
			"poi_competitor_index",
			"lazy_nearest_entities",
			"set_look_and_interact",
			"player_spatial_lookup",
			"direct_section_iteration",
			"fast_targeting_conditions",
			"fast_line_of_sight",
			"synched_data_cache",
			"fast_piglin_sensor",
			"poi_bitmask_index",
			"fast_brain_scheduler",
			"fast_villager_sensors",
			"soa_nearest_entity_scan",
			"vehicle_push_soa",
			"piston_alloc_inline",
			"piston_entity_alloc"
	};

	private static final SuggestionProvider<CommandSourceStack> OPTION_SUGGESTIONS =
			(ctx, builder) -> SharedSuggestionProvider.suggest(OPTION_NAMES, builder);

	private LithiumOxideCommand() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(
				Commands.literal("lithiumoxide")
						.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.executes(ctx -> listOptions(ctx.getSource()))
						.then(Commands.literal("list")
								.executes(ctx -> listOptions(ctx.getSource())))
						.then(Commands.literal("set")
								.then(Commands.argument("option", StringArgumentType.word())
										.suggests(OPTION_SUGGESTIONS)
										.then(Commands.argument("enabled", BoolArgumentType.bool())
												.executes(ctx -> setOption(
														ctx.getSource(),
														StringArgumentType.getString(ctx, "option"),
														BoolArgumentType.getBool(ctx, "enabled")
												)))))
						.then(Commands.literal("toggle")
								.executes(ctx -> toggleAllCore(ctx.getSource()))
								.then(Commands.argument("option", StringArgumentType.word())
										.suggests(OPTION_SUGGESTIONS)
										.executes(ctx -> toggleOption(
												ctx.getSource(),
												StringArgumentType.getString(ctx, "option")
										))))
						.then(Commands.literal("on")
								.executes(ctx -> setAllCore(ctx.getSource(), true)))
						.then(Commands.literal("off")
								.executes(ctx -> setAllCore(ctx.getSource(), false)))
						.then(Commands.literal("all")
								.then(Commands.literal("toggle")
										.executes(ctx -> toggleAllCore(ctx.getSource())))
								.then(Commands.argument("enabled", BoolArgumentType.bool())
										.executes(ctx -> setAllCore(
												ctx.getSource(),
												BoolArgumentType.getBool(ctx, "enabled")
										))))
						.then(Commands.literal("stats")
								.executes(ctx -> showStats(ctx.getSource()))
								.then(Commands.literal("reset")
										.executes(ctx -> resetStats(ctx.getSource()))))
						.then(Commands.literal("verify_poi")
								.executes(ctx -> verifyPoiBitmasks(ctx.getSource())))
						.then(Commands.literal("verify_ai")
								.executes(ctx -> verifyAiInvariants(ctx.getSource())))
		);
	}

	private static int listOptions(CommandSourceStack source) {
		final StringBuilder sb = new StringBuilder();
		sb.append("[LithiumOxide] Debug mode active (-Dlithiumoxide.debug=true):");
		for (String name : OPTION_NAMES) {
			sb.append('\n').append(" - ").append(name).append(": ")
					.append(formatOptionStatus(name))
					.append(" (config=").append(getConfigValue(name)).append(')');
		}
		final String output = sb.toString();
		source.sendSuccess(() -> Component.literal(output), false);
		return 1;
	}

	private static int setOption(CommandSourceStack source, String option, boolean enabled) {
		if (!isKnownOption(option)) {
			source.sendFailure(Component.literal("[LithiumOxide] Unknown option '" + option
					+ "'. Valid options: " + String.join(", ", OPTION_NAMES)));
			return 0;
		}
		if ("fast_shape_update".equals(option)) {
			source.sendFailure(Component.literal("[LithiumOxide] Option 'fast_shape_update' is a static startup-only option; change "
					+ LithiumOxideConfig.KEY_FAST_SHAPE_UPDATE + " in config/lithiumoxide.properties and restart."));
			return 0;
		}
		if (!isMixinLoaded(option)) {
			final String reason = "entity_push_single_div".equals(option)
					? "parent option 'entity_push' (" + LithiumOxideConfig.KEY_ENTITY_PUSH + ") was disabled at mixin load time"
					: "disabled at mixin load time";
			source.sendFailure(Component.literal("[LithiumOxide] Option '" + option + "' is " + reason
					+ "; enable in config/lithiumoxide.properties and restart."));
			return 0;
		}

		final String note = applyOptionChange(source.getServer(), option, enabled);
		final String status = enabled ? "ON" : "OFF (runtime)";
		final String msg = note == null
				? "[LithiumOxide] Set " + option + " -> [" + status + "]"
				: "[LithiumOxide] Set " + option + " -> [" + status + "]. " + note;
		source.sendSuccess(() -> Component.literal(msg), true);
		return 1;
	}

	private static int toggleOption(CommandSourceStack source, String option) {
		if (!isKnownOption(option)) {
			source.sendFailure(Component.literal("[LithiumOxide] Unknown option '" + option
					+ "'. Valid options: " + String.join(", ", OPTION_NAMES)));
			return 0;
		}
		if ("fast_shape_update".equals(option)) {
			source.sendFailure(Component.literal("[LithiumOxide] Option 'fast_shape_update' is a static startup-only option; change "
					+ LithiumOxideConfig.KEY_FAST_SHAPE_UPDATE + " in config/lithiumoxide.properties and restart."));
			return 0;
		}
		if (!isMixinLoaded(option)) {
			final String reason = "entity_push_single_div".equals(option)
					? "parent option 'entity_push' (" + LithiumOxideConfig.KEY_ENTITY_PUSH + ") was disabled at mixin load time"
					: "disabled at mixin load time";
			source.sendFailure(Component.literal("[LithiumOxide] Option '" + option + "' is " + reason
					+ "; enable in config/lithiumoxide.properties and restart."));
			return 0;
		}
		final boolean next = !getCurrentValue(option);
		return setOption(source, option, next);
	}

	private static int toggleAllCore(CommandSourceStack source) {
		boolean anyEnabled = false;
		for (String opt : CORE_OPTIONS) {
			if (isMixinLoaded(opt) && getCurrentValue(opt)) {
				anyEnabled = true;
				break;
			}
		}
		return setAllCore(source, !anyEnabled);
	}

	private static int setAllCore(CommandSourceStack source, boolean enabled) {
		final List<String> updated = new ArrayList<>(CORE_OPTIONS.length);
		final List<String> skipped = new ArrayList<>();
		String pow2Note = null;

		for (String opt : CORE_OPTIONS) {
			if (!isMixinLoaded(opt)) {
				skipped.add(opt);
				continue;
			}
			final String note = applyOptionChange(source.getServer(), opt, enabled);
			updated.add(opt);
			if ("pow2_palette".equals(opt) && note != null) {
				pow2Note = note;
			}
		}
		if (!enabled && isMixinLoaded("entity_push_single_div") && getCurrentValue("entity_push_single_div")) {
			applyOptionChange(source.getServer(), "entity_push_single_div", false);
			updated.add("entity_push_single_div");
		}

		final StringBuilder sb = new StringBuilder();
		sb.append("[LithiumOxide] Core optimizations -> [")
				.append(enabled ? "ON" : "OFF (runtime)")
				.append("]: updated=").append(updated);
		if (!skipped.isEmpty()) {
			sb.append(" | skipped (mixin-disabled)=").append(skipped);
		}
		if (pow2Note != null) {
			sb.append(" | ").append(pow2Note);
		}
		final String msg = sb.toString();
		source.sendSuccess(() -> Component.literal(msg), true);
		return updated.size();
	}

	private static int showStats(CommandSourceStack source) {
		final String stats = LithiumOxideStats.formatStats("command");
		final String extra = LithiumOxideConfig.LAST_SECTION_ENABLED
				? " (debug_stats=" + (LithiumOxideConfig.isDebugStatsEnabled() ? "ON" : "OFF") + ")"
				: " (last_section is mixin-disabled; counters will remain 0)";
		source.sendSuccess(() -> Component.literal(stats + extra), false);
		return 1;
	}

	private static int resetStats(CommandSourceStack source) {
		LithiumOxideStats.reset();
		source.sendSuccess(() -> Component.literal("[LithiumOxide] Reset lastSection statistics counters."), true);
		return 1;
	}

	private static int verifyPoiBitmasks(CommandSourceStack source) {
		if (!LithiumOxideConfig.POI_BITMASK_INDEX_ENABLED) {
			source.sendSuccess(() -> Component.literal("[LithiumOxide] poi_bitmask_index is mixin-disabled."), false);
			return 0;
		}
		int checkedLevels = 0;
		for (ServerLevel level : source.getServer().getAllLevels()) {
			if (level.getPoiManager() instanceof PoiManagerBitmaskAccess access) {
				checkedLevels++;
				if (!access.lithiumoxide$verifyBitmasks()) {
					source.sendFailure(Component.literal(
							"[LithiumOxide] POI bitmask verification FAILED in level " + level.dimension().identifier()
					));
					return 0;
				}
			}
		}
		final int levelsCount = checkedLevels;
		source.sendSuccess(() -> Component.literal(
				"[LithiumOxide] POI bitmask verification PASSED across " + levelsCount + " level(s)."
		), false);
		return levelsCount;
	}

	private static int verifyAiInvariants(CommandSourceStack source) {
		try {
		int brainsChecked = 0;
		int babiesMemCount = 0;
		int hostileMemCount = 0;
		int soaScansChecked = 0;
		final boolean checkSoaScan = LithiumOxideConfig.isSoaNearestEntityScanEnabled()
				&& LithiumOxideConfig.isEntityPushEnabled();
		final SoaLivingEntityCollector collector = checkSoaScan ? new SoaLivingEntityCollector() : null;
		final ArrayList<LivingEntity> soaList = checkSoaScan ? new ArrayList<>() : null;
		final ArrayList<LivingEntity> vanillaList = checkSoaScan ? new ArrayList<>() : null;

		for (ServerLevel level : source.getServer().getAllLevels()) {
			final ServerLevelPushAccess levelPush = checkSoaScan && level instanceof ServerLevelPushAccess access ? access : null;
			for (Entity entity : level.getAllEntities()) {
				if (!(entity instanceof LivingEntity living)) {
					continue;
				}
				if (LithiumOxideConfig.FAST_BRAIN_SCHEDULER_ENABLED
						&& living.getBrain() instanceof BrainMemoryTrackerAccess access) {
					brainsChecked++;
					if (!access.lithiumoxide$verifyMemoryMasks()) {
						source.sendFailure(Component.literal(
								"[LithiumOxide] Brain memory mask verification FAILED for " + living.getStringUUID()
						));
						return 0;
					}
				}
				if (levelPush != null) {
					final double followRange = living.getAttributes().hasAttribute(Attributes.FOLLOW_RANGE)
							? living.getAttributeValue(Attributes.FOLLOW_RANGE)
							: 16.0D;
					final AABB bb = living.getBoundingBox().inflate(followRange, followRange, followRange);
					soaList.clear();
					vanillaList.clear();
					collector.prepare(level, bb, living, soaList, true);
					levelPush.lithiumoxide$getEntitySectionStorage().forEachAccessibleNonEmptySection(bb, collector);
					final byte soaSummary = collector.summary;
					collector.resetRefs();
					level.getEntities(
							SoaLivingEntityCollector.LIVING_ENTITY_TEST,
							bb,
							mob -> mob != living && mob.isAlive(),
							vanillaList
					);
					final byte vanillaSummary = VillagerSensorFlags.computeSummaryFlags(vanillaList);
					if (soaList.size() != vanillaList.size()) {
						source.sendFailure(Component.literal(
								"[LithiumOxide] SoA scan size mismatch for " + living.getStringUUID()
										+ ": soa=" + soaList.size() + ", vanilla=" + vanillaList.size()
						));
						return 0;
					}
					for (int i = 0, n = vanillaList.size(); i < n; i++) {
						if (soaList.get(i) != vanillaList.get(i)) {
							source.sendFailure(Component.literal(
									"[LithiumOxide] SoA scan order mismatch for " + living.getStringUUID()
											+ " at index " + i
							));
							return 0;
						}
					}
					if (soaSummary != vanillaSummary) {
						source.sendFailure(Component.literal(
								"[LithiumOxide] SoA summary flag mismatch for " + living.getStringUUID()
										+ ": soa=" + soaSummary + ", vanilla=" + vanillaSummary
						));
						return 0;
					}
					soaScansChecked++;
				}
				if (living.getBrain().checkMemory(MemoryModuleType.VISIBLE_VILLAGER_BABIES, MemoryStatus.VALUE_PRESENT)
						&& living.getBrain().getMemory(MemoryModuleType.VISIBLE_VILLAGER_BABIES)
						.map(l -> !l.isEmpty()).orElse(false)) {
					babiesMemCount++;
				}
				if (living.getBrain().checkMemory(MemoryModuleType.NEAREST_HOSTILE, MemoryStatus.VALUE_PRESENT)) {
					hostileMemCount++;
				}
			}
		}
		final int finalBrains = brainsChecked;
		final int finalBabies = babiesMemCount;
		final int finalHostiles = hostileMemCount;
		final int finalSoaScans = soaScansChecked;
		source.sendSuccess(() -> Component.literal(
				"[LithiumOxide] AI invariants PASSED: brains=" + finalBrains
						+ ", babiesMem=" + finalBabies
						+ ", hostileMem=" + finalHostiles
						+ ", soaScans=" + finalSoaScans
		), false);
		return 1;
		} catch (Throwable t) {
			t.printStackTrace();
			source.sendFailure(Component.literal("[LithiumOxide] verify_ai exception: " + t));
			return 0;
		}
	}

	private static String applyOptionChange(MinecraftServer server, String option, boolean enabled) {
		switch (option) {
			case "last_section" -> {
				invalidateAllLastSections(server);
				LithiumOxideConfig.setRuntimeLastSection(enabled);
				return null;
			}
			case "entity_push" -> {
				LithiumOxideConfig.setRuntimeEntityPush(enabled);
				if (!enabled) {
					flushAllDirtyPushSections(server);
				}
				return null;
			}
			case "entity_push_single_div" -> {
				LithiumOxideConfig.setRuntimeEntityPushSingleDiv(enabled);
				if (!LithiumOxideConfig.isEntityPushEnabled()) {
					return "Note: entity_push is currently OFF; single_div takes effect when entity_push is ON.";
				}
				return null;
			}
			case "explosion" -> {
				LithiumOxideConfig.setRuntimeExplosion(enabled);
				return null;
			}
			case "block_entity_compaction" -> {
				LithiumOxideConfig.setRuntimeBlockEntityCompaction(enabled);
				return null;
			}
			case "pow2_palette" -> {
				LithiumOxideConfig.setRuntimePow2Palette(enabled);
				return enabled
						? "Note: newly resized/created sections use Pow2 palettes and SimpleBitStorage shift+mask fast path."
						: "Note: newly resized/created sections use vanilla bit widths and SimpleBitStorage uses slow fallback; already-loaded Pow2 sections remain safely serializable.";
			}
			case "poi_competitor_index" -> {
				LithiumOxideConfig.setRuntimePoiCompetitorIndex(enabled);
				return null;
			}
			case "lazy_nearest_entities" -> {
				LithiumOxideConfig.setRuntimeLazyNearestEntities(enabled);
				return null;
			}
			case "set_look_and_interact" -> {
				LithiumOxideConfig.setRuntimeSetLookAndInteract(enabled);
				return null;
			}
			case "player_spatial_lookup" -> {
				LithiumOxideConfig.setRuntimePlayerSpatialLookup(enabled);
				return null;
			}
			case "direct_section_iteration" -> {
				LithiumOxideConfig.setRuntimeDirectSectionIteration(enabled);
				return null;
			}
			case "fast_targeting_conditions" -> {
				LithiumOxideConfig.setRuntimeFastTargetingConditions(enabled);
				return null;
			}
			case "fast_line_of_sight" -> {
				LithiumOxideConfig.setRuntimeFastLineOfSight(enabled);
				return null;
			}
			case "synched_data_cache" -> {
				LithiumOxideConfig.setRuntimeSynchedDataCache(enabled);
				return null;
			}
			case "fast_piglin_sensor" -> {
				LithiumOxideConfig.setRuntimeFastPiglinSensor(enabled);
				return null;
			}
			case "poi_bitmask_index" -> {
				LithiumOxideConfig.setRuntimePoiBitmaskIndex(enabled);
				return null;
			}
			case "fast_brain_scheduler" -> {
				LithiumOxideConfig.setRuntimeFastBrainScheduler(enabled);
				return null;
			}
			case "fast_villager_sensors" -> {
				LithiumOxideConfig.setRuntimeFastVillagerSensors(enabled);
				return null;
			}
			case "soa_nearest_entity_scan" -> {
				LithiumOxideConfig.setRuntimeSoaNearestEntityScan(enabled);
				if (enabled && !LithiumOxideConfig.ENTITY_PUSH_ENABLED) {
					return "Note: entity_push was disabled at mixin load time; soa_nearest_entity_scan falls back to level.getEntities.";
				}
				if (enabled && !LithiumOxideConfig.isEntityPushEnabled()) {
					return "Note: entity_push is currently OFF; soa_nearest_entity_scan falls back to level.getEntities until entity_push is ON.";
				}
				return null;
			}
			case "vehicle_push_soa" -> {
				LithiumOxideConfig.setRuntimeVehiclePushSoa(enabled);
				if (enabled && !LithiumOxideConfig.ENTITY_PUSH_ENABLED) {
					return "Note: entity_push was disabled at mixin load time; vehicle_push_soa falls back to vanilla.";
				}
				if (enabled && !LithiumOxideConfig.isEntityPushEnabled()) {
					return "Note: entity_push is currently OFF; vehicle_push_soa falls back to vanilla until entity_push is ON.";
				}
				return null;
			}
			case "piston_alloc_inline" -> {
				LithiumOxideConfig.setRuntimePistonAllocInline(enabled);
				return null;
			}
			case "piston_entity_alloc" -> {
				LithiumOxideConfig.setRuntimePistonEntityAlloc(enabled);
				return null;
			}
			case "debug_stats" -> {
				LithiumOxideConfig.setRuntimeDebugStats(enabled);
				if (enabled && !LithiumOxideConfig.LAST_SECTION_ENABLED) {
					return "Note: last_section is disabled at mixin load time, so lastSection counters will stay 0.";
				}
				return null;
			}
			default -> {
				return null;
			}
		}
	}

	private static void invalidateAllLastSections(MinecraftServer server) {
		for (ServerLevel level : server.getAllLevels()) {
			if (level instanceof LastSectionCacheAccess access) {
				access.lithiumoxide$invalidateLastSection();
			}
		}
	}

	private static void flushAllDirtyPushSections(MinecraftServer server) {
		for (ServerLevel level : server.getAllLevels()) {
			if (level instanceof ServerLevelPushAccess pushAccess) {
				pushAccess.lithiumoxide$flushDirtyPushSections();
			}
		}
	}

	private static boolean isKnownOption(String option) {
		for (String name : OPTION_NAMES) {
			if (name.equals(option)) {
				return true;
			}
		}
		return false;
	}

	private static boolean isMixinLoaded(String option) {
		return switch (option) {
			case "last_section" -> LithiumOxideConfig.LAST_SECTION_ENABLED;
			case "entity_push", "entity_push_single_div" -> LithiumOxideConfig.ENTITY_PUSH_ENABLED;
			case "explosion" -> LithiumOxideConfig.EXPLOSION_ENABLED;
			case "block_entity_compaction" -> LithiumOxideConfig.BLOCK_ENTITY_COMPACTION_ENABLED;
			case "pow2_palette" -> LithiumOxideConfig.POW2_PALETTE_ENABLED;
			case "poi_competitor_index" -> LithiumOxideConfig.POI_COMPETITOR_INDEX_ENABLED;
			case "lazy_nearest_entities" -> LithiumOxideConfig.LAZY_NEAREST_ENTITIES_ENABLED;
			case "set_look_and_interact" -> LithiumOxideConfig.SET_LOOK_AND_INTERACT_ENABLED;
			case "player_spatial_lookup" -> LithiumOxideConfig.PLAYER_SPATIAL_LOOKUP_ENABLED;
			case "direct_section_iteration" -> LithiumOxideConfig.DIRECT_SECTION_ITERATION_ENABLED;
			case "fast_targeting_conditions" -> LithiumOxideConfig.FAST_TARGETING_CONDITIONS_ENABLED;
			case "fast_line_of_sight" -> LithiumOxideConfig.FAST_LINE_OF_SIGHT_ENABLED;
			case "synched_data_cache" -> LithiumOxideConfig.SYNCHED_DATA_CACHE_ENABLED;
			case "fast_piglin_sensor" -> LithiumOxideConfig.FAST_PIGLIN_SENSOR_ENABLED;
			case "poi_bitmask_index" -> LithiumOxideConfig.POI_BITMASK_INDEX_ENABLED;
			case "fast_brain_scheduler" -> LithiumOxideConfig.FAST_BRAIN_SCHEDULER_ENABLED;
			case "fast_villager_sensors" -> LithiumOxideConfig.FAST_VILLAGER_SENSORS_ENABLED;
			case "soa_nearest_entity_scan" -> LithiumOxideConfig.SOA_NEAREST_ENTITY_SCAN_ENABLED;
			case "vehicle_push_soa" -> LithiumOxideConfig.VEHICLE_PUSH_SOA_ENABLED;
			case "piston_alloc_inline" -> LithiumOxideConfig.PISTON_ALLOC_INLINE_ENABLED;
			case "piston_entity_alloc" -> LithiumOxideConfig.PISTON_ENTITY_ALLOC_ENABLED;
			case "fast_shape_update" -> LithiumOxideConfig.FAST_SHAPE_UPDATE_ENABLED;
			case "debug_stats" -> true;
			default -> false;
		};
	}

	private static boolean getCurrentValue(String option) {
		return switch (option) {
			case "last_section" -> LithiumOxideConfig.isLastSectionEnabled();
			case "entity_push" -> LithiumOxideConfig.isEntityPushEnabled();
			case "entity_push_single_div" -> LithiumOxideConfig.isEntityPushSingleDivEnabled();
			case "explosion" -> LithiumOxideConfig.isExplosionEnabled();
			case "block_entity_compaction" -> LithiumOxideConfig.isBlockEntityCompactionEnabled();
			case "pow2_palette" -> LithiumOxideConfig.isPow2PaletteEnabled();
			case "poi_competitor_index" -> LithiumOxideConfig.isPoiCompetitorIndexEnabled();
			case "lazy_nearest_entities" -> LithiumOxideConfig.isLazyNearestEntitiesEnabled();
			case "set_look_and_interact" -> LithiumOxideConfig.isSetLookAndInteractEnabled();
			case "player_spatial_lookup" -> LithiumOxideConfig.isPlayerSpatialLookupEnabled();
			case "direct_section_iteration" -> LithiumOxideConfig.isDirectSectionIterationEnabled();
			case "fast_targeting_conditions" -> LithiumOxideConfig.isFastTargetingConditionsEnabled();
			case "fast_line_of_sight" -> LithiumOxideConfig.isFastLineOfSightEnabled();
			case "synched_data_cache" -> LithiumOxideConfig.isSynchedDataCacheEnabled();
			case "fast_piglin_sensor" -> LithiumOxideConfig.isFastPiglinSensorEnabled();
			case "poi_bitmask_index" -> LithiumOxideConfig.isPoiBitmaskIndexEnabled();
			case "fast_brain_scheduler" -> LithiumOxideConfig.isFastBrainSchedulerEnabled();
			case "fast_villager_sensors" -> LithiumOxideConfig.isFastVillagerSensorsEnabled();
			case "soa_nearest_entity_scan" -> LithiumOxideConfig.isSoaNearestEntityScanEnabled();
			case "vehicle_push_soa" -> LithiumOxideConfig.isVehiclePushSoaEnabled();
			case "piston_alloc_inline" -> LithiumOxideConfig.isPistonAllocInlineEnabled();
			case "piston_entity_alloc" -> LithiumOxideConfig.isPistonEntityAllocEnabled();
			case "fast_shape_update" -> LithiumOxideConfig.FAST_SHAPE_UPDATE_ENABLED;
			case "debug_stats" -> LithiumOxideConfig.isDebugStatsEnabled();
			default -> false;
		};
	}

	private static boolean getConfigValue(String option) {
		return switch (option) {
			case "last_section" -> LithiumOxideConfig.LAST_SECTION_ENABLED;
			case "entity_push" -> LithiumOxideConfig.ENTITY_PUSH_ENABLED;
			case "entity_push_single_div" -> LithiumOxideConfig.ENTITY_PUSH_SINGLE_DIV_ENABLED;
			case "explosion" -> LithiumOxideConfig.EXPLOSION_ENABLED;
			case "block_entity_compaction" -> LithiumOxideConfig.BLOCK_ENTITY_COMPACTION_ENABLED;
			case "pow2_palette" -> LithiumOxideConfig.POW2_PALETTE_ENABLED;
			case "poi_competitor_index" -> LithiumOxideConfig.POI_COMPETITOR_INDEX_ENABLED;
			case "lazy_nearest_entities" -> LithiumOxideConfig.LAZY_NEAREST_ENTITIES_ENABLED;
			case "set_look_and_interact" -> LithiumOxideConfig.SET_LOOK_AND_INTERACT_ENABLED;
			case "player_spatial_lookup" -> LithiumOxideConfig.PLAYER_SPATIAL_LOOKUP_ENABLED;
			case "direct_section_iteration" -> LithiumOxideConfig.DIRECT_SECTION_ITERATION_ENABLED;
			case "fast_targeting_conditions" -> LithiumOxideConfig.FAST_TARGETING_CONDITIONS_ENABLED;
			case "fast_line_of_sight" -> LithiumOxideConfig.FAST_LINE_OF_SIGHT_ENABLED;
			case "synched_data_cache" -> LithiumOxideConfig.SYNCHED_DATA_CACHE_ENABLED;
			case "fast_piglin_sensor" -> LithiumOxideConfig.FAST_PIGLIN_SENSOR_ENABLED;
			case "poi_bitmask_index" -> LithiumOxideConfig.POI_BITMASK_INDEX_ENABLED;
			case "fast_brain_scheduler" -> LithiumOxideConfig.FAST_BRAIN_SCHEDULER_ENABLED;
			case "fast_villager_sensors" -> LithiumOxideConfig.FAST_VILLAGER_SENSORS_ENABLED;
			case "soa_nearest_entity_scan" -> LithiumOxideConfig.SOA_NEAREST_ENTITY_SCAN_ENABLED;
			case "vehicle_push_soa" -> LithiumOxideConfig.VEHICLE_PUSH_SOA_ENABLED;
			case "piston_alloc_inline" -> LithiumOxideConfig.PISTON_ALLOC_INLINE_ENABLED;
			case "piston_entity_alloc" -> LithiumOxideConfig.PISTON_ENTITY_ALLOC_ENABLED;
			case "fast_shape_update" -> LithiumOxideConfig.FAST_SHAPE_UPDATE_ENABLED;
			case "debug_stats" -> LithiumOxideConfig.DEBUG_STATS_ENABLED;
			default -> false;
		};
	}

	private static String formatOptionStatus(String option) {
		if (!isMixinLoaded(option)) {
			return "[OFF (mixin-disabled)]";
		}
		if ("fast_shape_update".equals(option)) {
			return "[ON (static)]";
		}
		return getCurrentValue(option) ? "[ON]" : "[OFF (runtime)]";
	}
}
