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
   - Precomputed 1352-ray step table + 2048-slot direct-mapped resistance cache for `ServerExplosion.calculateExplodedPositions()`, plus a center-resistance early-out: when the block at the explosion center already absorbs the strongest possible ray (`radius * 1.3F`), the entire 1352-ray surface loop is skipped and an empty list is returned (every ray would die inside that first cell anyway).
   - Shared L1-resident 2-bit collision grid (`ExplosionCollisionGrid`) across entities in `ServerExplosion.hurtEntities()` / `getSeenPercent()`, handed over through the single static `ExplosionCollisionGrid.current` slot (main thread only, outer grid restored on return so nested explosions stay correct), with `O(1)` cell invalidation on `Level.setBlock()`.
4. **Block Entity Ticker Compaction (`mixin.world.block_entity_compaction`)**
   - Replaces `ArrayList.iterator()` in `Level.tickBlockEntities()` with an `O(N)` single-pass compacting iterator (`CompactingBlockEntityIterator`) to eliminate quadratic `ArrayList.remove()` shifts during bulk removals.
5. **Power-of-Two Palette Bit Widths (`mixin.chunk.pow2_palette`)**
   - Rounds non-power-of-two in-memory palette bit widths (`1/2/4/8/16`) so `SimpleBitStorage.get`, `set`, and `getAndSet` use pure shift+mask indexing, while transparently repacking to vanilla wire bit widths in `PalettedContainer$Data` and `PalettedContainer.read`.
6. **Job site UUID cache (`mixin.ai.poi_competitor_index`)**
   - A villager skips the nearby scan when its UUID matches the one cached on the POI. Releasing a ticket clears the cache.
   - Other villagers run the vanilla scan. A new conflict can go unnoticed until the challenger scans.
7. **Lazy-Sorted `NearestLivingEntitySensor` & Coordinated `NearestVisibleLivingEntities` (`mixin.ai.lazy_nearest_entities`)**
   - Reuses the per-sensor list, a float squared-distance array and an integer index array. The first ordered read snapshots distances and builds a min-heap unless the scan is already ordered. Equal float distances retain scan order.
   - Each extracted index stays at the end of the same array. Indexed reads, iterators, and streams share the nearest entries already extracted. A fresh scan resets the view.
   - Indexed visibility tests reuse one byte per backing slot across scans. Both ordered and unsorted lookups share the result. Queries with only an entity reference check targetability directly.
   - `contains(Predicate)` scans the backing list without sorting. `findClosest`, `findAll` and `find` consume the distance-ordered view on demand. A search with no match may exhaust the heap.
8. **Direct `EntitySection` Typed Iteration (`mixin.entity.direct_section_iteration`)**
   - Exposes `ClassInstanceMultiMap` raw type lists (via `ClassInstanceMultiMapDirectAccess`, delegating cold misses to `find(type)`) and iterates `RandomAccess` lists by index in `EntitySection.getEntities(EntityTypeTest, AABB, consumer)` to eliminate `Collections$UnmodifiableCollection$1` and `ArrayList$Itr` allocations.
9. **Fast `TargetingConditions` & `MOB_VISIBILITY` Tracking (`mixin.ai.fast_targeting_conditions`)**
   - Preserves exact vanilla `TargetingConditions.test` ordering while computing `distanceToSqr` before `getVisibilityPercent`: accepts `distSq <= 4.0` immediately, rejects `distSq > max(range, 2.0)^2` for non-`Player` targets without `DataComponents.MOB_VISIBILITY` equipment, and tracks `MOB_VISIBILITY` presence in `EntityEquipment` so `LivingEntity.getVisibilityPercent` skips scanning all 8 `EquipmentSlot.VALUES` when absent.
10. **Fast Same-Block Line of Sight (`mixin.entity.fast_line_of_sight`)**
    - Computes squared distance (`<= 128.0^2`) and coincident-endpoint checks without allocating `Vec3` or calling `Math.sqrt` inside 128 blocks, for `COLLIDER`/`NONE` rays that stay within a single DDA block (`tMax > 1.0` on all axes) reads `level.getBlockState` with a `ThreadLocal` `MutableBlockPos` and returns `true` directly when the block has unconditional empty collision, and adds a coincident-eye fast path in `Sensing.hasLineOfSight(Entity)`.
11. **Hot `SynchedEntityData` Primitive Caches (`mixin.entity.synched_data_cache`)**
    - Caches `Entity.DATA_SHARED_FLAGS_ID` (`byte`), `LivingEntity.DATA_HEALTH_ID` (`float`), and `Piglin.DATA_BABY_ID` (`boolean`) directly on entity instances via `<clinit>` `@At("TAIL")` accessor registration and `SynchedEntityData` `<init>` / `set` / `assignValue` write synchronization, bypassing `getItem` + `DataItem.getValue` + unboxing on hot `getSharedFlag`, `getHealth`, and `isBaby` reads.
12. **Chunk-Column & Sub-Chunk POI 64-bit Bitmask Index (`mixin.ai.poi_bitmask_index`)**
    - Each queried chunk column and its vertical sections cache POI types in a 64-bit mask. Bits 0–62 identify individual types. Bit 63 groups all remaining types, which are checked individually. Empty columns share a sentinel.
    - Adding or removing a POI updates the masks. Searches read occupancy from matching records, so acquiring or releasing tickets requires no index update.
    - `getInChunk`, `getInSquare` and `getInRange` filter columns and sections lazily. The square query ignores height and the range query checks 3D distance. Direct searches share the masks and retain nearest-distance pruning.
    - Bed searches (`findAllWithType`) and reservations (`take`) use the same index. `AcquirePoi` requests the nearest five candidates and writes memory only after a successful ticket acquisition. Vanilla handles retry timing, pathfinding and notifications.
13. **Optional Bitmask-Pruned `Brain` Scheduler & Timed-Slot Expiry (`mixin.ai.fast_brain_scheduler`)**
    - Disabled by default. Set `mixin.ai.fast_brain_scheduler=true` to enable the scheduler, including the GateBehavior fast path and custom weighted shuffle.
    - Assigns sequential `MemoryModuleType` bit IDs and tracks per-`Brain` `presentLo` / `presentHi` (+ `presentExtra` for `>= 128`) memory-presence bitmasks and a swap-removed `timedMemories` list in `MemorySlot.set`/`clear`/`forgetOutdatedMemories` while keeping Lithium's `MemoryModificationCounter` synchronized on expiry.
    - Compiles active priority/activity behaviors into flat arrays with exact preconditions extracted from `Behavior`, `GateBehavior`, and pure `BehaviorBuilder` AST prefixes (`PureMemory` / `ap*`), skips memory-blocked tasks via bitwise checks, invokes unique non-duplicate `OneShot.trigger` directly without `RUNNING` churn, ticks running tasks via `runningAllBits` `numberOfTrailingZeros` iteration, and checks `body.isSleeping()` before `brain.isActive(Activity.REST)` in `WakeUp.create()`.
14. **SoA Nearest Living Entity Scan (`mixin.ai.soa_nearest_entity_scan`)**
    - Reuses `PushSectionSoA` (`long[] livingBits` + `livingCount` + `unpushableLivingCount` maintained in `EntitySectionPushMixin`) inside `NearestLivingEntitySensor` via a zero-allocation `SoaLivingEntityCollector`, filtering contiguous SoA `double[] minX..maxZ` bounds before reading `entities[j]` in exact vanilla `EntitySectionStorage` & insertion order (skipping item/minecart-only sections in O(1), automatically disabled when `mixin.entity.push_cramming=false`).
15. **Vehicle Push & Pickup SoA Scan (`mixin.entity.vehicle_push_soa`)**
    - Reuses `PushSectionSoA` (`visibleBits` + `minecartBits` + `minecartCount`) for `OldMinecartBehavior.pushAndPickupEntities()`, `NewMinecartBehavior.pickupEntities()`/`pushEntities()`, and `AbstractBoat.tick()` (`EntitySelector.pushableBy` query), collecting hits safely before `startRiding`/`push` in exact vanilla section & insertion order (skipping villager/item-only sections in O(1) during stationary/non-rideable minecart `minecartBits` scans, automatically disabled when `mixin.entity.push_cramming=false`).
16. **Zero-`BlockPos` Coordinate-First Shape Updates (`mixin.world.fast_shape_update`)**
    - Wraps `BlockStateBase#updateNeighbourShapes` and `Block#updateFromNeighbourShapes` on `ServerLevel` main thread using direct `(x, y, z)` section reads and cached per-`Block` `updateShape` / Lithium `lithium$handleShapeUpdate` override flags (`BlockShapeClassifier`), skipping no-op neighbors (`AIR`, `STONE`, `SLIME_BLOCK`, `HONEY_BLOCK`, etc.) without allocating `MutableBlockPos`, `pos.immutable()`, or `ShapeUpdate`, and pooling single `SixWayShapeUpdate` batches during recursive cascades (`count > 0`).
17. **Entity Collision Blocker Cache & Step-Up Proof (`mixin.entity.collision_cache`)**
    - Stores six per-entity packed blocker coordinates (`lastBlockerY/X/Z`, `lastHeadBlockerX/Z`, `lastCeilingBlocker`) re-verified live against non-loading chunk/section reads on every use, so a confirmed hit replaces the whole per-axis `BlockCollisions` sweep with a single shape test.
    - Proves the vanilla step-up sweep futile via ceiling-tightened blocking Y-interval coverage in exact `Direction.axisStepOrder`; anything the probe cannot prove returns `null` and the vanilla `Entity.collide` runs unchanged, so shape decomposition and the supporting-block scan are gone.

## Configuration (`config/lithiumoxide.properties`)

LithiumOxide uses Lithium-style Mixin-load-time gating (changes require a server restart). On first startup, LithiumOxide auto-generates `config/lithiumoxide.properties` (resolved via Fabric's config directory) with all options documented and commented out:

| Key | Default | Description |
|---|---|---|
| `mixin.world.last_section_cache` | `true` | `ServerLevel` 1-slot `lastSection` block/fluid lookup cache |
| `mixin.entity.push_cramming` | `true` | SoA entity push & cramming pass on `ServerLevel` |
| `mixin.entity.push_cramming.single_div` | `false` | 1-ULP single-division reciprocal approximation in entity push (requires `mixin.entity.push_cramming=true`) |
| `mixin.world.explosions` | `true` | Precomputed ray resistance cache & 2-bit entity collision grid |
| `mixin.world.block_entity_compaction` | `true` | `O(N)` single-pass compacting iterator for `Level.tickBlockEntities()` |
| `mixin.chunk.pow2_palette` | `true` | Power-of-two `SimpleBitStorage` shift+mask + vanilla wire repacking |
| `mixin.ai.poi_competitor_index` | `true` | Skip repeat scans for the cached villager |
| `mixin.ai.lazy_nearest_entities` | `true` | Incremental nearest-first heap and lazy visibility cache |
| `mixin.ai.set_look_and_interact` | `true` | Check entity type before squared distance inside `SetLookAndInteract` predicate |
| `mixin.ai.player_spatial_lookup` | `true` | Direct `ServerLevel.players()` lookup for player-only Brain tasks, including piglin look targets, and `PlayerSensor` |
| `mixin.entity.direct_section_iteration` | `true` | Zero-wrapper indexed iteration in `EntitySection.getEntities(EntityTypeTest, AABB, AbortableIterationConsumer)` |
| `mixin.ai.fast_targeting_conditions` | `true` | Range-first lower/upper-bound pruning in `TargetingConditions` + `MOB_VISIBILITY` tracking in `EntityEquipment` |
| `mixin.entity.fast_line_of_sight` | `true` | Allocation-free same-block empty-collision fast path in `LivingEntity.hasLineOfSight` |
| `mixin.entity.synched_data_cache` | `true` | Direct primitive caches for `Entity.DATA_SHARED_FLAGS_ID`, `LivingEntity.DATA_HEALTH_ID`, and `Piglin.DATA_BABY_ID` |
| `mixin.ai.poi_bitmask_index` | `true` | Per-chunk-column & sub-chunk 64-bit POI bitmask index for `PoiManager` & `AcquirePoi` |
| `mixin.ai.fast_brain_scheduler` | `false` | `Brain` memory masks, timed expiry, flat tasks, `GateBehavior`, weighted shuffle and `WakeUp` optimizations |
| `mixin.ai.soa_nearest_entity_scan` | `true` | Reuse `PushSectionSoA` `livingBits` & SoA AABBs in `NearestLivingEntitySensor` (requires `mixin.entity.push_cramming=true`) |
| `mixin.entity.vehicle_push_soa` | `true` | Reuse `PushSectionSoA` `visibleBits` & `minecartBits` for Minecart and Boat push/pickup queries (requires `mixin.entity.push_cramming=true`) |
| `mixin.world.fast_shape_update` | `true` | Zero-`BlockPos` coordinate-first `updateNeighbourShapes` pruning, pooled `SixWayShapeUpdate`, and `updateFromNeighbourShapes` skip |
| `mixin.entity.collision_cache` | `true` | Per-entity live-verified blocker cache, generic step-up interval-coverage short-circuit, and a vanilla fall-back for everything unproven |

Hierarchical parent prefixes (`mixin=false`, `mixin.world=false`, `mixin.entity=false`, `mixin.chunk=false`, `mixin.ai=false`) disable all child options beneath them. Disabling `mixin.entity.push_cramming` also automatically disables its `PushSectionSoA` dependents (`mixin.entity.push_cramming.single_div`, `mixin.ai.soa_nearest_entity_scan`, and `mixin.entity.vehicle_push_soa`).

### Zero-Overhead Mixin Gating

- Disabled options are rejected in `LithiumOxideMixinPlugin.shouldApplyMixin(...)` at Mixin load time, so disabled Mixin classes are never injected into Minecraft bytecode.
- `MinecraftServerMixin` is only injected when both `mixin.world.last_section_cache` and `-Dlithiumoxide.debugStats=true` are active.
- Shared-mixin feature flags are `static final boolean` constants that fold away completely in HotSpot C2.

## JVM `-D` Overrides

JVM system properties take highest priority over `config/lithiumoxide.properties`:

- `-Dlithiumoxide.<key>=true|false` (e.g. `-Dlithiumoxide.mixin.world.explosions=false`)
- `-Dlithiumoxide.options.<key>=true|false`
- `-Dlithiumoxide.debugStats=true` — Enables `lastSection` hit/miss/invalidation statistics logging on server stop.

Backwards-compatible legacy `-D` flags:

- `-Dlithiumoxide.disableEntityPush=true`
- `-Dlithiumoxide.fastPushSingleDiv=true`
- `-Dlithiumoxide.disableExplosion=true`
- `-Dlithiumoxide.disableBlockEntityCompaction=true`
- `-Dlithiumoxide.disablePow2Palette=true`

## Build

```bash
JAVA_HOME=/home/zhddsj/cpp/redstone-cpp/fabric-bench/jdk25 ./gradlew build --no-daemon
```

## License

Available under the GNU Lesser General Public License v3.0 (LGPL-3.0). See [LICENSE](LICENSE).
