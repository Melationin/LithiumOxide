# LithiumOxide

High-performance server-side optimization mod built on top of [Lithium](https://modrinth.com/mod/lithium) for Minecraft **26.3** (Fabric Loader `>=0.20.1`, Java `25`).

## Optimizations

1. **1-Slot `lastSection` Cache (`mixin.world.last_section_cache`)**
   - Overrides `ServerLevel.getBlockState(BlockPos)` and `ServerLevel.getFluidState(BlockPos)` with an ultra-compact 1-slot `LevelChunkSection` direct-read cache (leaving `ClientLevel` untouched and avoiding conflict with Lithium's `Level.getBlockState` `@Overwrite`).
   - Invalidates automatically on chunk unload, cache clear, and level close.
2. **SoA Entity Push & Cramming (`mixin.entity.push_cramming`)**
   - Replaces per-entity `EntitySectionStorage` queries and AABB allocations in `LivingEntity.pushEntities()` on `ServerLevel` with a section-local Struct-of-Arrays (`PushSectionSoA`) pass and deferred impulse flushing.
   - Optional `-Dlithiumoxide.mixin.entity.push_cramming.single_div=true` (`mixin.entity.push_cramming.single_div`): uses a 1-ULP single-division reciprocal scale inside the push loop.
3. **Explosion Ray & Collision Acceleration (`mixin.world.explosions`)**
   - Precomputed 1352-ray step table + 2048-slot direct-mapped resistance cache for `ServerExplosion.calculateExplodedPositions()`.
   - Shared L1-resident 2-bit collision grid (`ExplosionCollisionGrid`) across entities in `ServerExplosion.hurtEntities()` / `getSeenPercent()`, with `O(1)` cell invalidation on `Level.setBlock()`.
4. **Block Entity Ticker Compaction (`mixin.world.block_entity_compaction`)**
   - Replaces `ArrayList.iterator()` in `Level.tickBlockEntities()` with an `O(N)` single-pass compacting iterator (`CompactingBlockEntityIterator`) to eliminate quadratic `ArrayList.remove()` shifts during bulk removals.
5. **Power-of-Two Palette Bit Widths (`mixin.chunk.pow2_palette`)**
   - Rounds non-power-of-two in-memory palette bit widths (`1/2/4/8/16`) so `SimpleBitStorage.get`, `set`, and `getAndSet` use pure shift+mask indexing, while transparently repacking to vanilla wire bit widths in `PalettedContainer$Data` and `PalettedContainer.read`.
6. **O(1) `PoiCompetitorScan` Reverse Index (`mixin.ai.poi_competitor_index`)**
   - Maintains a per-`ServerLevel` `JobSiteClaimIndex` (`Long2ObjectOpenHashMap<Object>` fast path for same-dimension `GlobalPos`, storing a single `Villager` directly and promoting to `ArrayList<Villager>` only on 2+ claimants) synchronized across `Brain` `JOB_SITE` memory updates, `Villager` brain creation/refresh, and `ServerLevel$EntityCallbacks` tracking start/end.
   - Replaces the `O(N)` `NEAREST_LIVING_ENTITIES` stream in `PoiCompetitorScan` with an `O(1)` index lookup in the uncontended fast path while preserving exact vanilla `NEAREST_LIVING_ENTITIES` membership and tie-breaking order on contention.
7. **Lazy-Sorted `NearestLivingEntitySensor` & Coordinated `NearestVisibleLivingEntities` (`mixin.ai.lazy_nearest_entities`)**
   - Reuses a per-sensor `ArrayList<LivingEntity>` and `LazySortedLivingEntityList` wrapper across ticks (with shrink protection after transient spikes) and uses `NearestVisibleLivingEntities.empty()` when empty, deferring distance sorting until an order-dependent operation (`get`, `iterator`, `spliterator`, etc.) is actually invoked.
   - Coordinates with `NearestVisibleLivingEntities` to lazily allocate the `Object2BooleanOpenHashMap` line-of-sight cache on first use and evaluate `contains(Predicate)`, `findClosest`, `findAll`, and `find` on matching candidates only (sorting only matched subsets when needed).
8. **Direct `EntitySection` Typed Iteration (`mixin.entity.direct_section_iteration`)**
   - Exposes `ClassInstanceMultiMap` raw type lists (via `ClassInstanceMultiMapDirectAccess`, delegating cold misses to `find(type)`) and iterates `RandomAccess` lists by index in `EntitySection.getEntities(EntityTypeTest, AABB, consumer)` to eliminate `Collections$UnmodifiableCollection$1` and `ArrayList$Itr` allocations.
9. **Fast `TargetingConditions` & `MOB_VISIBILITY` Tracking (`mixin.ai.fast_targeting_conditions`)**
   - Preserves exact vanilla `TargetingConditions.test` ordering while computing `distanceToSqr` before `getVisibilityPercent`: accepts `distSq <= 4.0` immediately, rejects `distSq > max(range, 2.0)^2` for non-`Player` targets without `DataComponents.MOB_VISIBILITY` equipment, and tracks `MOB_VISIBILITY` presence in `EntityEquipment` so `LivingEntity.getVisibilityPercent` skips scanning all 8 `EquipmentSlot.VALUES` when absent.
10. **Fast Same-Block Line of Sight (`mixin.entity.fast_line_of_sight`)**
    - Computes squared distance (`<= 128.0^2`) and coincident-endpoint checks without allocating `Vec3` or calling `Math.sqrt` inside 128 blocks, for `COLLIDER`/`NONE` rays that stay within a single DDA block (`tMax > 1.0` on all axes) reads `level.getBlockState` with a `ThreadLocal` `MutableBlockPos` and returns `true` directly when the block has unconditional empty collision, and adds a coincident-eye fast path in `Sensing.hasLineOfSight(Entity)`.
11. **Hot `SynchedEntityData` Primitive Caches (`mixin.entity.synched_data_cache`)**
    - Caches `Entity.DATA_SHARED_FLAGS_ID` (`byte`), `LivingEntity.DATA_HEALTH_ID` (`float`), and `Piglin.DATA_BABY_ID` (`boolean`) directly on entity instances via `<clinit>` `@At("TAIL")` accessor registration and `SynchedEntityData` `<init>` / `set` / `assignValue` write synchronization, bypassing `getItem` + `DataItem.getValue` + unboxing on hot `getSharedFlag`, `getHealth`, and `isBaby` reads.
12. **Single-Pass `PiglinSpecificSensor` (`mixin.ai.fast_piglin_sensor`)**
    - Preserves Lithium's `findNearestRepellent` `@WrapOperation`, then scans `NEAREST_LIVING_ENTITIES` raw list once with type-first dispatch, read-only `losCache` lookup + direct `Sensor.isEntityTargetable` (avoiding bloating `losCache` with unused neighbor entries), reusable per-sensor `ArrayList<AbstractPiglin>` adult lists with shrink protection, and `@Nullable` `Brain.setMemory` writes without `Optional.of` wrappers. Also extends `mixin.ai.player_spatial_lookup` to `PiglinAi`'s `isPlayerHoldingLovedItem` `SetEntityLookTarget` behaviors.
13. **Chunk-Column & Sub-Chunk POI 64-bit Bitmask Index (`mixin.ai.poi_bitmask_index`)**
    - Maintains exact 64-bit `any` / `hasSpace` / `occupied` type bitmasks per `PoiSection` and per `PoiColumnMask` (bits `0..62` per `PoiType`, bit `63` overflow bucket, zero-array `EMPTY` sentinel for POI-free chunks, `0`-overhead atomic delta updates on `PoiRecord` ticket acquisition/release and `PoiSection` add/remove/clear), plus per-`PoiTypeBitmaskTable` stateless predicate mask caching.
    - Wraps `PoiManager` query methods (cooperating cleanly at priority 1500 alongside Lithium's POI mixins) and `AcquirePoi.create(...)` (`@WrapMethod`, avoiding `@Redirect` conflicts with Lithium's `AcquirePoiMixin`) to prune unmatched sections/columns in O(1) bitwise AND with zero stream allocations and L2 top-K cutoff pruning.
14. **Bitmask-Pruned `Brain` Scheduler & Timed-Slot Expiry (`mixin.ai.fast_brain_scheduler`)**
    - Assigns sequential `MemoryModuleType` bit IDs and tracks per-`Brain` `presentLo` / `presentHi` (+ `presentExtra` for `>= 128`) memory-presence bitmasks and a swap-removed `timedMemories` list in `MemorySlot.set`/`clear`/`forgetOutdatedMemories` while keeping Lithium's `MemoryModificationCounter` synchronized on expiry.
    - Compiles active priority/activity behaviors into flat arrays with exact preconditions extracted from `Behavior`, `GateBehavior`, and pure `BehaviorBuilder` AST prefixes (`PureMemory` / `ap*`), skips memory-blocked tasks via bitwise checks, invokes unique non-duplicate `OneShot.trigger` directly without `RUNNING` churn, ticks running tasks via `runningAllBits` `numberOfTrailingZeros` iteration, and checks `body.isSleeping()` before `brain.isActive(Activity.REST)` in `WakeUp.create()`.
15. **Sensor Summary Short-Circuits (`mixin.ai.fast_villager_sensors`)**
    - Caches `IRON_GOLEM`, `VILLAGER`, and the 11 `VillagerHostilesSensor` hostile entity types on `EntityType`, accumulates `byte sensorSummaryFlags` during `NearestLivingEntitySensor` collection onto `LazySortedLivingEntityList`, and short-circuits `GolemSensor.checkForNearbyGolem`, `VillagerBabiesSensor.doTick`, and `VillagerHostilesSensor` (`NearestVisibleLivingEntitySensor.doTick`) in O(1) when matching entity categories are absent (scanning raw backing lists without sorting when present).
16. **SoA Nearest Living Entity Scan (`mixin.ai.soa_nearest_entity_scan`)**
    - Reuses `PushSectionSoA` (`long[] livingBits` + `livingCount` + `unpushableLivingCount` maintained in `EntitySectionPushMixin`) inside `NearestLivingEntitySensor` via a zero-allocation `SoaLivingEntityCollector`, filtering contiguous SoA `double[] minX..maxZ` bounds before reading `entities[j]` in exact vanilla `EntitySectionStorage` & insertion order (skipping item/minecart-only sections in O(1), and falling back cleanly when `unpushableLivingCount > 0` or `entity_push=false`).
17. **Vehicle Push & Pickup SoA Scan (`mixin.entity.vehicle_push_soa`)**
    - Reuses `PushSectionSoA` (`visibleBits` + `minecartBits` + `minecartCount`) for `OldMinecartBehavior.pushAndPickupEntities()`, `NewMinecartBehavior.pickupEntities()`/`pushEntities()`, and `AbstractBoat.tick()` (`EntitySelector.pushableBy` query), collecting hits safely before `startRiding`/`push` in exact vanilla section & insertion order (skipping villager/item-only sections in O(1) during stationary/non-rideable minecart `minecartBits` scans, and falling back cleanly when `entity_push=false`).
18. **Allocation-Free & Inlined Piston Logic (`mixin.world.piston_alloc_inline`)**
    - Preserves 100% vanilla piston logic, update order, `HashMap` `deleteAfterMove` bucket order (`>= 2` leftovers), 0-tick block-dropping, and drop behavior while eliminating per-check `BlockPos`/`ArrayList` allocations in `PistonBaseBlock#getNeighborSignal` (`SignalGetter.hasDirectSignalTo` short-circuiting on `> 0`), `checkIfExtend`, and `moveBlocks`, precomputing `MOVING_PISTON`/`PISTON_HEAD` states (`PistonStateCache`), and fast-pathing air extensions.
19. **Zero-Alloc Piston Block Entity Sweeps (`mixin.world.piston_entity_alloc`)**
    - Replaces per-tick `AABB`, `ArrayList`, predicate lambda, `toAabbs()`, and chained `setValue(...)` allocations in `PistonMovingBlockEntity#getCollisionRelatedBlockState`, `moveCollidedEntities`, and `moveStuckEntities` with cached `PISTON_HEAD` states, scalar 6-`double` sweep bounds probed directly against accessible `EntitySection` raw lists, and inlined full-cube collision math.
20. **Zero-`BlockPos` Coordinate-First Shape Updates (`mixin.world.fast_shape_update`, static)**
    - Wraps `BlockStateBase#updateNeighbourShapes` and `Block#updateFromNeighbourShapes` on `ServerLevel` main thread using direct `(x, y, z)` section reads and cached per-`Block` `updateShape` / Lithium `lithium$handleShapeUpdate` override flags (`BlockShapeClassifier`), skipping no-op neighbors (`AIR`, `STONE`, `SLIME_BLOCK`, `HONEY_BLOCK`, etc.) without allocating `MutableBlockPos`, `pos.immutable()`, or `ShapeUpdate`, and pooling single `SixWayShapeUpdate` batches during recursive cascades (`count > 0`).

## Configuration (`config/lithiumoxide.properties`)

On first startup, LithiumOxide auto-generates `config/lithiumoxide.properties` (resolved via Fabric's config directory) with all defaults documented and commented out:

| Key | Default | Description |
|---|---|---|
| `mixin.world.last_section_cache` | `true` | `ServerLevel` 1-slot `lastSection` block/fluid lookup cache |
| `mixin.entity.push_cramming` | `true` | SoA entity push & cramming pass on `ServerLevel` |
| `mixin.entity.push_cramming.single_div` | `false` | 1-ULP single-division reciprocal approximation in entity push (requires `mixin.entity.push_cramming=true`) |
| `mixin.world.explosions` | `true` | Precomputed ray resistance cache & 2-bit entity collision grid |
| `mixin.world.block_entity_compaction` | `true` | `O(N)` single-pass compacting iterator for `Level.tickBlockEntities()` |
| `mixin.chunk.pow2_palette` | `true` | Power-of-two `SimpleBitStorage` shift+mask + vanilla wire repacking |
| `mixin.ai.poi_competitor_index` | `true` | Per-`ServerLevel` `O(1)` reverse `JOB_SITE` claim index for `PoiCompetitorScan` |
| `mixin.ai.lazy_nearest_entities` | `true` | Reusable lazy distance-sorted `NEAREST_LIVING_ENTITIES` + coordinated `NearestVisibleLivingEntities` fast-paths & lazy LOS cache |
| `mixin.ai.set_look_and_interact` | `true` | Check entity type before squared distance inside `SetLookAndInteract` predicate |
| `mixin.ai.player_spatial_lookup` | `true` | Direct player-list (`<6`) & 64x64 2D player spatial bucket (`>=6`) lookup for player-only AI tasks/sensors |
| `mixin.entity.direct_section_iteration` | `true` | Zero-wrapper indexed iteration in `EntitySection.getEntities(EntityTypeTest, AABB, AbortableIterationConsumer)` |
| `mixin.ai.fast_targeting_conditions` | `true` | Range-first lower/upper-bound pruning in `TargetingConditions` + `MOB_VISIBILITY` tracking in `EntityEquipment` |
| `mixin.entity.fast_line_of_sight` | `true` | Allocation-free same-block empty-collision fast path in `LivingEntity.hasLineOfSight` |
| `mixin.entity.synched_data_cache` | `true` | Direct primitive caches for `Entity.DATA_SHARED_FLAGS_ID`, `LivingEntity.DATA_HEALTH_ID`, and `Piglin.DATA_BABY_ID` |
| `mixin.ai.fast_piglin_sensor` | `true` | Single-pass `PiglinSpecificSensor` with read-only LOS check, reusable adult lists, and zero-`Optional` memory writes |
| `mixin.ai.poi_bitmask_index` | `true` | Per-chunk-column & sub-chunk 64-bit POI bitmask index for `PoiManager` & `AcquirePoi` |
| `mixin.ai.fast_brain_scheduler` | `true` | `Brain` memory-presence bitmask pruning, flat task table, `timedMemories` expiry, and `WakeUp` check order flip |
| `mixin.ai.fast_villager_sensors` | `true` | `EntityType` flags & O(1) absence short-circuits in `GolemSensor`, `VillagerBabiesSensor`, and `VillagerHostilesSensor` |
| `mixin.ai.soa_nearest_entity_scan` | `true` | Reuse `PushSectionSoA` `livingBits` & SoA AABBs in `NearestLivingEntitySensor` |
| `mixin.entity.vehicle_push_soa` | `true` | Reuse `PushSectionSoA` `visibleBits` & `minecartBits` for Minecart and Boat push/pickup queries |
| `mixin.world.piston_alloc_inline` | `true` | Zero-alloc & inlined piston signal/structure checks, precomputed moving states, and zero-HashMap fast paths |
| `mixin.world.piston_entity_alloc` | `true` | Zero-alloc scalar entity sweep & honey-sticking checks and cached head collision states in `PistonMovingBlockEntity` |
| `mixin.world.fast_shape_update` | `true` | Zero-`BlockPos` coordinate-first `updateNeighbourShapes` pruning, pooled `SixWayShapeUpdate`, and `updateFromNeighbourShapes` skip (static, restart required) |

Hierarchical parent prefixes (`mixin=false`, `mixin.world=false`, `mixin.entity=false`, `mixin.chunk=false`, `mixin.ai=false`) disable all child options beneath them.

### Zero-Overhead Mixin Gating

- Disabled options are rejected in `LithiumOxideMixinPlugin.shouldApplyMixin(...)` at Mixin load time, so disabled Mixin classes are never injected into Minecraft bytecode.
- In normal mode (without `-Dlithiumoxide.debug=true`), the `/lithiumoxide` command mixin (`CommandsMixin`) is not injected, `MinecraftServerMixin` is only injected if `-Dlithiumoxide.debugStats=true`, and enabled hot-path checks fold to compile-time constants in HotSpot C2.

## JVM `-D` Overrides

JVM system properties take highest priority over `config/lithiumoxide.properties`:

- `-Dlithiumoxide.<key>=true|false` (e.g. `-Dlithiumoxide.mixin.world.explosions=false`)
- `-Dlithiumoxide.options.<key>=true|false`
- `-Dlithiumoxide.debugStats=true` — Enables `lastSection` hit/miss/invalidation statistics logging on server stop.
- `-Dlithiumoxide.debug=true` — Enables runtime-toggle debug mode and registers `/lithiumoxide`.

Backwards-compatible legacy `-D` flags:

- `-Dlithiumoxide.disableEntityPush=true`
- `-Dlithiumoxide.fastPushSingleDiv=true`
- `-Dlithiumoxide.disableExplosion=true`
- `-Dlithiumoxide.disableBlockEntityCompaction=true`
- `-Dlithiumoxide.disablePow2Palette=true`

## Debug Mode & `/lithiumoxide` Command (`-Dlithiumoxide.debug=true`)

When started with `-Dlithiumoxide.debug=true`, any optimization that was enabled at Mixin load time can be temporarily toggled ON/OFF live in-game (requires OP level 2 / gamemaster, works from player chat and RCON). Options disabled in `config/lithiumoxide.properties` or via `-D` at Mixin load time remain un-injected (`[OFF (mixin-disabled)]`) and cannot be enabled without restarting.

Subcommands:

- `/lithiumoxide` or `/lithiumoxide list` — List all toggles (`last_section`, `entity_push`, `entity_push_single_div`, `explosion`, `block_entity_compaction`, `pow2_palette`, `poi_competitor_index`, `lazy_nearest_entities`, `set_look_and_interact`, `player_spatial_lookup`, `direct_section_iteration`, `fast_targeting_conditions`, `fast_line_of_sight`, `synched_data_cache`, `fast_piglin_sensor`, `poi_bitmask_index`, `fast_brain_scheduler`, `fast_villager_sensors`, `soa_nearest_entity_scan`, `vehicle_push_soa`, `piston_alloc_inline`, `piston_entity_alloc`, `debug_stats`) with live status (`[ON]`, `[OFF (runtime)]`, `[OFF (mixin-disabled)]`) and startup config values.
- `/lithiumoxide set <option> <true|false>` — Set a Mixin-loaded option live.
- `/lithiumoxide toggle <option>` — Flip a Mixin-loaded option live.
- `/lithiumoxide all <true|false>` — Toggle all 21 core optimizations (`last_section`, `entity_push`, `explosion`, `block_entity_compaction`, `pow2_palette`, `poi_competitor_index`, `lazy_nearest_entities`, `set_look_and_interact`, `player_spatial_lookup`, `direct_section_iteration`, `fast_targeting_conditions`, `fast_line_of_sight`, `synched_data_cache`, `fast_piglin_sensor`, `poi_bitmask_index`, `fast_brain_scheduler`, `fast_villager_sensors`, `soa_nearest_entity_scan`, `vehicle_push_soa`, `piston_alloc_inline`, `piston_entity_alloc`) ON or OFF at once.
- `/lithiumoxide stats` — Print `lastSection` cache hit/miss/off-thread/invalidation statistics.
- `/lithiumoxide stats reset` — Reset `lastSection` statistics counters.

## Build

```bash
JAVA_HOME=/home/zhddsj/cpp/redstone-cpp/fabric-bench/jdk25 ./gradlew build --no-daemon
```

## License

Available under the CC0-1.0 license. See [LICENSE](LICENSE).
