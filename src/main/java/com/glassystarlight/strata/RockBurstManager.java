package com.glassystarlight.strata;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

/**
 * Phase 4 岩爆事件管理。
 * <p>
 * 对应 strata_ai_dev_doc.md 第 9 节 Phase 4：
 * 触发条件：{@code stress > stability && disturbance > threshold}
 * <p>
 * 玩法性改造与视觉强化：
 * - 确保区块有合理的基础承载力（stability 默认设为 45.0，在 Y=0 时仅靠深度 30 无法越界，需加上采掘扰动才越过 stability 触发）。
 * - 增加下落方块、爆炸粒子、爆炸音效。
 */
public class RockBurstManager {

    private static final Random RANDOM = new Random();
    /** 岩爆破坏半径。 */
    private static final int BURST_RADIUS = 3;
    /**
     * 默认岩层承载力。Y=0 的深度压力是 30，设成 40 使得需要积累较多扰动（约 10 块深板岩/20 块石头）
     * 或长时间走路，应力才会越过此阈值触发岩爆。
     */
    public static final float DEFAULT_STABILITY = 40.0F;
    /** 岩爆触发所需的最小扰动。深板岩 +1.0、普通石头 +0.5，2 块石头或 1 块深板岩即可达到。 */
    public static final float BURST_DISTURBANCE_THRESHOLD = 1.0F;

    private RockBurstManager() {}

    /**
     * 判断并触发一次岩爆。
     *
     * @return 是否触发了岩爆
     */
    public static boolean tryTrigger(Level level, LevelChunk chunk, BlockPos center, ChunkStressData data) {
        // 如果 stability 还没有被初始化过，赋予一个合理的默认承载力
        if (data.getStability() <= 0.0F) {
            data.setStability(DEFAULT_STABILITY);
        }

        // 【水旁抑制机制】：检查当前岩体中心旁边是否有水
        if (hasWaterNeighbor(level, center)) {
            data.setHasTouchedWater(true);
        }

        float stress = data.getStress();
        float stability = data.getStability();
        float disturbance = data.getDisturbance();

        if (stress > stability && disturbance >= BURST_DISTURBANCE_THRESHOLD) {
            // 【轻柔 III 免疫】：如果附近玩家穿戴轻柔 III 盔甲，完全阻止岩爆/坍塌触发
            if (level instanceof ServerLevel serverLevel0) {
                AABB checkArea = new AABB(center).inflate(BURST_RADIUS + 1);
                for (ServerPlayer p : serverLevel0.getEntitiesOfClass(ServerPlayer.class, checkArea)) {
                    if (!p.isSpectator() && getGentleArmorLevel(p) >= 3) {
                        // 轻柔 III 完全阻止触发，但不清零应力（应力继续累积，等玩家离开后再触发）
                        return false;
                    }
                }
            }

            // 获取实际配置的触发概率
            float baseProb = Config.ROCK_BURST_PROBABILITY.get().floatValue();
            
            // 如果这个岩石（区块数据）曾经接触过水，岩爆触发概率永久下降到基础概率的 5%
            if (data.hasTouchedWater()) {
                baseProb = baseProb * 0.05F;
            }

            // 岩爆发生概率判定
            if (RANDOM.nextFloat() > baseProb) {
                // 如果这次没随到概率（没有触发），应力值清零！
                data.setDisturbance(0.0F);
                data.setStress(0.0F);
                return false;
            }

            // 触发后重置扰动，并大幅释放应力（降为 0），避免瞬间反复连环触发
            data.setDisturbance(0.0F);
            data.setStress(0.0F);

            Strata.LOGGER.info("[Strata] ROCK BURST triggered at chunk {}: stress={}, stability={}, disturbance={}",
                    chunk.getPos(), stress, stability, disturbance);

            // 执行爆炸：破坏岩体方块并使之砸落。传入触发时的应力，用于决定抛石数量与伤害大小。
            burst(level, chunk, center, data, stress);

            // 【连锁反应】：以 5% 概率在相邻区块诱发新的岩爆
            if (RANDOM.nextFloat() < 0.05F) {
                ChunkPos burstPos = chunk.getPos();
                Direction[] dirs = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
                Direction adj = dirs[RANDOM.nextInt(dirs.length)];
                ChunkPos nextChunk = new ChunkPos(burstPos.x + adj.getStepX(), burstPos.z + adj.getStepZ());
                if (level.hasChunk(nextChunk.x, nextChunk.z)) {
                    LevelChunk adjChunk = level.getChunk(nextChunk.x, nextChunk.z);
                    ChunkStressData adjData = adjChunk.getData(ModAttachments.STRESS_DATA);
                    if (adjData != null) {
                        // 为相邻区块补足足够扰动并重算，诱导其立刻岩爆
                        adjData.addDisturbance(BURST_DISTURBANCE_THRESHOLD);
                        BlockPos adjCenter = nextChunk.getWorldPosition();
                        float adjStress = StressManager.calculate(level, adjChunk, adjCenter, adjData);
                        adjData.setStress(adjStress);
                        if (adjStress > adjData.getStability()) {
                            // 相邻触发的概率也要受其自己的水接触史影响
                            float adjProb = Config.ROCK_BURST_PROBABILITY.get().floatValue();
                            if (adjData.hasTouchedWater()) adjProb *= 0.05F;
                            
                            if (RANDOM.nextFloat() <= adjProb) {
                                adjData.setDisturbance(0);
                                adjData.setStress(0);
                                burst(level, adjChunk, adjCenter, adjData, adjStress);
                            } else {
                                adjData.setDisturbance(0);
                                adjData.setStress(0);
                            }
                        }
                    }
                }
            }
            return true;
        }
        return false;
    }

    /** 检测 3x3x3 范围内是否有水源。 */
    private static boolean hasWaterNeighbor(Level level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
            if (!level.getFluidState(p).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * 执行破坏与视觉效果。
     * 抛出的方块数量和伤害根据触发时的应力大小按比例放大，或加入更多随机性。
     */
    private static void burst(Level level, LevelChunk chunk, BlockPos center, ChunkStressData data, float stressAtTrigger) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }

        // 基于应力的放大系数：假设 baseline 应力约为 35-45，超出越多系数越大。
        float stressScale = Math.max(1.0F, stressAtTrigger / DEFAULT_STABILITY);
        // 为了防止过于夸张，封顶在 3.0 倍
        stressScale = Math.min(3.0F, stressScale);

        // 查找附近玩家的最高轻柔等级，用于减免伤害和方块破坏
        AABB burstArea = new AABB(center).inflate(BURST_RADIUS + 1);
        var nearbyPlayers = level.getEntitiesOfClass(ServerPlayer.class, burstArea);
        int maxGentleLevel = 0;
        for (ServerPlayer p : nearbyPlayers) {
            int lvl = getGentleArmorLevel(p);
            if (lvl > maxGentleLevel) maxGentleLevel = lvl;
        }
        float blockScale = gentleBlockScale(maxGentleLevel); // 等级3=0，等级2=0.5，等级1=0.75

        int exposedFacesCenter = countExposedFaces(serverLevel, center, data);
        boolean isNarrowMine = exposedFacesCenter <= 2; // 周围最多只有2个面是空气（典型狭窄矿道/竖井）

        boolean anyDestroyed = false;
        // 预取中心位置，减少重复对象分配
        int cx = center.getX();
        int cy = center.getY();
        int cz = center.getZ();
        final int r2 = BURST_RADIUS * BURST_RADIUS;

        for (int dx = -BURST_RADIUS; dx <= BURST_RADIUS; dx++) {
            for (int dy = -BURST_RADIUS; dy <= BURST_RADIUS; dy++) {
                for (int dz = -BURST_RADIUS; dz <= BURST_RADIUS; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r2) {
                        continue; // 球形范围
                    }

                    BlockPos pos = new BlockPos(cx + dx, cy + dy, cz + dz);
                    // 排除玩家放置的方块（保护人工建筑）——用 Long 直接查，避免构造 BlockPos.long
                    if (data.getPlayerPlacedBlocks().contains(pos.asLong())) {
                        continue;
                    }

                    BlockState state = level.getBlockState(pos);
                    // 只有拥有完整碰撞箱的方块才会被抛射（排除高价值免疫方块）
                    if (!shouldEject(state, level, pos)) {
                        continue;
                    }

                    // 轻柔 III 完全不破坏方块；轻柔 II 减半；轻柔 I 减少 25%
                    if (blockScale <= 0.0F) {
                        continue; // 完全免疫
                    }
                    // 按缩放比例随机决定是否破坏该方块
                    if (RANDOM.nextFloat() > blockScale) {
                        continue;
                    }

                    anyDestroyed = true;

                    if (isNarrowMine) {
                        // ============ 地下/狭窄矿道：塌方填堵 ============
                        // 面向空气的方块被破开下坠填堵空隙；被岩石完全包围的内部方块，
                        // 上方会塌下落石重新填实，不会出现地下被炸空的空心空洞。
                        Direction exposedDir = findExposedDirection(serverLevel, pos, data);
                        if (exposedDir != null) {
                            // 面向空气的方块被破开，下坠填堵空隙
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                            FallingBlockEntity fallingBlock = FallingBlockEntity.fall(serverLevel, pos, state);
                            double motionX = exposedDir.getStepX() * 0.3 * stressScale;
                            double motionY = 0.1 + RANDOM.nextDouble() * 0.3; // 略为下坠填堵
                            double motionZ = exposedDir.getStepZ() * 0.3 * stressScale;
                            fallingBlock.setDeltaMovement(motionX, motionY, motionZ);
                        } else {
                            // 内部方块：删除原方块，并让上方相邻的岩石塌下来填补，
                            // 模拟“顶板崩塌填实采空区”。
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                            // 在上方寻找可塌落的岩体，令其掉落填补（最多向上扫描 BURST_RADIUS 格）
                            for (int up = 1; up <= BURST_RADIUS + 1; up++) {
                                BlockPos above = pos.above(up);
                                if (!level.getBlockState(above).isAir()) {
                                    BlockState aboveState = level.getBlockState(above);
                                    if (shouldEject(aboveState, level, above)) {
                                        level.setBlock(above, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                                        FallingBlockEntity fb = FallingBlockEntity.fall(serverLevel, above, aboveState);
                                        fb.setDeltaMovement(0, RANDOM.nextDouble() * 0.2 + 0.05, 0);
                                    }
                                    break;
                                }
                            }
                        }
                    } else {
                        // ============ 地表/开放空间：保留原本的爆炸抛射 + 变空效果 ============
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);

                        FallingBlockEntity fallingBlock = FallingBlockEntity.fall(serverLevel, pos, state);
                        double dx0 = (pos.getX() - cx);
                        double dz0 = (pos.getZ() - cz);
                        double len = Math.max(1.0D, Math.sqrt(dx0 * dx0 + dz0 * dz0));
                        double motionX = (dx0 / len) * (0.4 + RANDOM.nextDouble() * 0.5) * stressScale;
                        double motionY = (RANDOM.nextDouble() * 0.6 + 0.3) * stressScale;
                        double motionZ = (dz0 / len) * (0.4 + RANDOM.nextDouble() * 0.5) * stressScale;
                        fallingBlock.setDeltaMovement(motionX, motionY, motionZ);
                    }
                }
            }
        }

        // 播放效果并处理玩家伤害和掩埋
        if (anyDestroyed) {
            if (isNarrowMine) {
                // 矿道塌方：不产生伤害性大爆炸，仅沉闷响声+大量粉尘（表现为被活埋）
                spawnCollapseEffects(serverLevel, center, stressScale);
            } else {
                // 开放空间/地表：真实大爆炸伤害+特效
                spawnExplosionEffects(serverLevel, center, stressScale);
            }
            
            // 处理范围内的玩家伤害（无论是矿道还是爆炸都可能致命），以及如果致死则用大量落石掩埋
            damageAndBuryPlayers(serverLevel, center, isNarrowMine, stressScale, data, maxGentleLevel);
        }
    }

    /**
     * 获取玩家盔甲上"轻柔"附魔的最高等级（取四件盔甲中的最高值）。
     * <ul>
     *   <li>等级 3：完全免疫岩爆/坍塌——不触发、方块不破坏、伤害清零</li>
     *   <li>等级 2：减少 50% 破坏方块、75% 伤害</li>
     *   <li>等级 1：减少 25% 破坏方块、50% 伤害</li>
     *   <li>等级 0：无保护</li>
     * </ul>
     * 注意：轻柔附魔不能免疫窒息伤害（窒息不属于岩爆/坍塌伤害）。
     */
    private static int getGentleArmorLevel(ServerPlayer player) {
        var lookup = player.level().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        var gentle = lookup.get(ModEnchantments.GENTLE).orElse(null);
        if (gentle == null) {
            return 0;
        }
        int maxLevel = 0;
        for (net.minecraft.world.entity.EquipmentSlot slot : net.minecraft.world.entity.EquipmentSlot.values()) {
            if (slot.getType() == net.minecraft.world.entity.EquipmentSlot.Type.HUMANOID_ARMOR) {
                int lvl = player.getItemBySlot(slot).getEnchantmentLevel(gentle);
                if (lvl > maxLevel) {
                    maxLevel = lvl;
                }
            }
        }
        return maxLevel;
    }

    /** 根据轻柔等级返回方块破坏缩放因子（1.0=无减免，0.0=完全阻止）。 */
    private static float gentleBlockScale(int gentleLevel) {
        return switch (gentleLevel) {
            case 0 -> 1.0F;
            case 1 -> 0.75F; // 减少 25%
            case 2 -> 0.50F; // 减少 50%
            default -> 0.0F; // 等级 3+ 完全免疫
        };
    }

    /** 根据轻柔等级返回伤害缩放因子（1.0=无减免，0.0=完全免疫）。 */
    private static float gentleDamageScale(int gentleLevel) {
        return switch (gentleLevel) {
            case 0 -> 1.0F;
            case 1 -> 0.50F; // 减少 50% 伤害
            case 2 -> 0.25F; // 减少 75% 伤害
            default -> 0.0F; // 等级 3+ 完全免疫
        };
    }

    /** 处理范围内玩家的伤害（依据应力缩放），并在玩家死亡时用更多落石掩埋尸体。 */
    private static void damageAndBuryPlayers(ServerLevel level, BlockPos center, boolean isNarrowMine, float stressScale, ChunkStressData data, int maxGentleLevel) {
        AABB area = new AABB(center).inflate(BURST_RADIUS + 1);
        for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, area)) {
            // 旁观者不受岩爆/坍塌影响
            if (player.isSpectator()) {
                continue;
            }

            // 【轻柔附魔】：根据等级减免——等级3完全免疫（伤害清零），等级1/2按比例减免
            int gentleLevel = getGentleArmorLevel(player);
            if (gentleLevel >= 3) {
                continue;
            }

            // 【无顶部覆盖的开放空间】：若玩家头顶 5x5x10 格内完全没有石头，则转入塌陷模式
            if (!isNarrowMine && isOpenCeilingAbove(level, player)) {
                collapseUnderPlayer(level, player, data, gentleLevel);
                continue;
            }

            // 根据玩家运动状态判定使用的伤害类型（如果是狭窄矿道强制用 narrow，否则看速度）
            boolean isMoving = player.getDeltaMovement().horizontalDistanceSqr() > 0.005;

            ResourceKey<DamageType> damageTypeKey;
            if (isNarrowMine) {
                damageTypeKey = ModDamageTypes.ROCK_BURST_NARROW;
            } else if (isMoving) {
                damageTypeKey = ModDamageTypes.ROCK_BURST_MOVING;
            } else {
                damageTypeKey = ModDamageTypes.ROCK_BURST_STILL;
            }

            DamageSource customSource = level.damageSources().source(damageTypeKey);

            // 伤害随应力缩放；基础 16 点，应力越大伤害越高（封顶 40 点=20颗心）
            // 再乘以轻柔等级对应的伤害减免因子（等级1减半，等级2减75%，等级3免疫）
            float damage = 16.0F * stressScale;
            damage = Math.min(40.0F, damage);
            damage *= gentleDamageScale(gentleLevel);
            player.hurt(customSource, damage);

            // 如果该玩家死亡，则在其尸体位置生成大量落石掩埋（50 个以上，制造绝望的被活埋感）
            // 轻柔等级会降低掩埋方块数量
            if (!player.isAlive() || player.getHealth() <= 0.0F) {
                BlockPos pPos = player.blockPosition();
                int baseBuryCount = 50 + RANDOM.nextInt(30); // 50 ~ 79 个
                int buryCount = (int) (baseBuryCount * gentleBlockScale(gentleLevel));
                buryCount = Math.max(0, buryCount);
                for (int i = 0; i < buryCount; i++) {
                    // 落石生成的范围扩大一些，形成一座坟包
                    BlockPos dropPos = pPos.offset(
                            RANDOM.nextInt(6) - 2,     // X: -2 ~ 3
                            1 + RANDOM.nextInt(6),     // Y:  1 ~ 6 (上方空间)
                            RANDOM.nextInt(6) - 2);    // Z: -2 ~ 3
                    if (level.getBlockState(dropPos).isAir()) {
                        BlockState rock = (RANDOM.nextBoolean() ? Blocks.COBBLED_DEEPSLATE : Blocks.COBBLESTONE).defaultBlockState();
                        FallingBlockEntity fb = FallingBlockEntity.fall(level, dropPos, rock);
                        // 让它自然掉落，不需要太多抛射，形成原地堆积
                    }
                }
            }
        }
    }

    /** 检测玩家头顶 5x5x10 区域内是否完全没有石头（即头顶是开放式天空/大洞穴）。10 代表高度格数。 */
    private static boolean isOpenCeilingAbove(ServerLevel level, ServerPlayer player) {
        BlockPos base = player.blockPosition();
        int minX = base.getX() - 2, maxX = base.getX() + 2;
        int minZ = base.getZ() - 2, maxZ = base.getZ() + 2;
        int topY = base.getY() + 10;

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = base.getY(); y <= topY; y++) {
                    BlockState state = level.getBlockState(new BlockPos(x, y, z));
                    /* 头顶有会被岩爆抛射的实心完整方块视为有遮挡（不算无覆盖天空） */
                    if (shouldEject(state, level, new BlockPos(x, y, z))) {
                        return false; // 头顶有遮挡
                    }
                }
            }
        }
        return true; // 头顶一片空旷
    }

    /**
     * 无顶部覆盖场景下的玩家处理：
     * - 塌陷概率从配置中读取，默认 25% (玩家失去支撑坠落摔死)
     * - 若区块曾接触过水，概率永久下降为配置的 5%
     * - 轻柔等级降低塌陷方块破坏数量及伤害
     * - 都不能免疫窒息伤害（窒息不属于岩爆/坍塌伤害）
     */
    private static void collapseUnderPlayer(ServerLevel level, ServerPlayer player, ChunkStressData data, int gentleLevel) {

        // 塌陷概率从配置读取，默认 25%；如接触过水则降为配置的 5%
        float baseProb = Config.NARROW_COLLAPSE_PROBABILITY.get().floatValue();
        if (data != null && data.hasTouchedWater()) {
            baseProb = baseProb * 0.05F;
        }

        if (RANDOM.nextFloat() < baseProb) {
            BlockPos feet = player.blockPosition().below(); // 玩家脚下方块
            int depth = 1 + RANDOM.nextInt(3); // 塌陷深度 1~3 格
            // 轻柔等级降低塌陷深度和方块破坏数量
            int actualDepth = (int) Math.ceil(depth * gentleBlockScale(gentleLevel));
            actualDepth = Math.max(1, actualDepth);

            for (int i = 0; i < actualDepth; i++) {
                BlockPos below = feet.below(i);
                BlockState state = level.getBlockState(below);
                // 只破坏拥有完整碰撞箱且会被岩爆抛射的方块
                if (!shouldEject(state, level, below)) {
                    continue; // 非完整碰撞箱/免疫方块不破坏
                }
                // 破坏下方方块，制造空洞使玩家下坠
                level.setBlock(below, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }

        // 给玩家巨大伤害（因为岩爆本身致命），确保死亡并触发正确提示
        // 轻柔等级按比例减免伤害；等级3完全免疫（此处不应执行，因上面已 continue）
        if (!player.isCreative() && !player.isSpectator()) {
            float collapseDamage = 16.0F * gentleDamageScale(gentleLevel);
            player.hurt(level.damageSources().source(ModDamageTypes.ROCK_BURST_STILL), collapseDamage);
        }

        // 100% 触发：从水平四周抛射方块压向玩家
        // 轻柔等级降低抛射方块数量
        if (gentleLevel < 3) {
            int cornerCount = gentleLevel == 2 ? 2 : (gentleLevel == 1 ? 3 : 4);
            int cornerIdx = 0;
            for (int corner : new int[]{-1, 1}) {
                for (int corner2 : new int[]{-1, 1}) {
                    if (cornerIdx >= cornerCount) break;
                    cornerIdx++;
                    BlockPos from = player.blockPosition().offset(corner * 3, 1, corner2 * 3);
                    if (level.getBlockState(from).isAir()) {
                        BlockState rock = (RANDOM.nextBoolean() ? Blocks.COBBLED_DEEPSLATE : Blocks.COBBLESTONE).defaultBlockState();
                        FallingBlockEntity fb = FallingBlockEntity.fall(level, from, rock);
                        // 将落石朝玩家所在方向抛射（带高初速）
                        double mx = -corner * 0.4;
                        double mz = -corner2 * 0.4;
                        fb.setDeltaMovement(mx, RANDOM.nextDouble() * 0.3 + 0.1, mz);
                    }
                }
                if (cornerIdx >= cornerCount) break;
            }
        }
    }

    /** 找出该方块 6 个相邻面中，哪个面是空气（即“塌陷空隙”） */
    private static Direction findExposedDirection(ServerLevel level, BlockPos pos, ChunkStressData data) {
        for (Direction dir : Direction.values()) {
            BlockPos neighbor = pos.relative(dir);
            if (!data.getPlayerPlacedBlocks().contains(neighbor.asLong()) && level.getBlockState(neighbor).isAir()) {
                return dir;
            }
        }
        return null;
    }

    /** 统计某位置周围有几个面是空气（用于判断空间类型） */
    private static int countExposedFaces(ServerLevel level, BlockPos pos, ChunkStressData data) {
        int count = 0;
        for (Direction dir : Direction.values()) {
            BlockPos neighbor = pos.relative(dir);
            if (!data.getPlayerPlacedBlocks().contains(neighbor.asLong()) && level.getBlockState(neighbor).isAir()) {
                count++;
            }
        }
        return count;
    }

    /**
     * 判断方块是否应被岩爆抛射。
     * <p>
     * 只有"拥有完整一格碰撞箱"的方块才会被抛出/破坏（例如整块石头、泥土、木头、箱子、熔炉等 Full Block）。
     * 半格、台阶、栅栏、火把、作物等非完整方块不会被抛出。
     * <p>
     * 额外排除（即便有完整碰撞箱也绝不被抛出）：
     * <ul>
     *   <li>基岩 / 强化深板岩 — 不可破坏</li>
     *   <li>黑曜石 / 末地传送门框架</li>
     *   <li>下界合金块 — 高价值方块</li>
     *   <li>树叶 — 虽有碰撞箱但属装饰/有机方块，不应被大块抛出</li>
     * </ul>
     */
    private static boolean shouldEject(BlockState state, BlockGetter level, BlockPos pos) {
        // 必须拥有完整碰撞箱（isSolidRender == 完整的一格形状）
        if (!state.isSolidRender(level, pos)) {
            return false;
        }
        Block block = state.getBlock();
        // 额外不可破坏/不可抛出的高价值方块
        return block != Blocks.BEDROCK
                && block != Blocks.REINFORCED_DEEPSLATE
                && block != Blocks.OBSIDIAN
                && block != Blocks.END_PORTAL_FRAME
                && block != Blocks.NETHERITE_BLOCK
                && !(block instanceof net.minecraft.world.level.block.LeavesBlock)
                && !(block instanceof net.minecraft.world.level.block.MushroomBlock);
    }

    /**
     * 播放矿道塌方特效。粉尘量随应力缩放。
     */
    private static void spawnCollapseEffects(ServerLevel level, BlockPos center, float stressScale) {
        double x = center.getX() + 0.5;
        double y = center.getY() + 0.5;
        double z = center.getZ() + 0.5;

        // 石块粉尘粒子随应力增加，数量大幅提升
        int count = (int) (300 * stressScale);
        level.sendParticles(
                ParticleTypes.POOF,
                x, y, z,
                count,
                2.5, 2.5, 2.5,
                0.15
        );
        
        // 增加真实的碎石颗粒喷射
        level.sendParticles(
                new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, Blocks.COBBLED_DEEPSLATE.defaultBlockState()),
                x, y, z,
                (int) (100 * stressScale),
                1.5, 1.5, 1.5,
                0.2
        );

        // 沉闷的巨响
        level.playSound(
                null,
                center,
                SoundEvents.STONE_BREAK,
                SoundSource.BLOCKS,
                2.0F * stressScale,
                0.5F + RANDOM.nextFloat() * 0.2F
        );
    }

    /**
     * 播放岩爆特效 + 真实爆炸伤害（开放空间/地表用）。
     */
    private static void spawnExplosionEffects(ServerLevel level, BlockPos center, float stressScale) {
        double x = center.getX() + 0.5;
        double y = center.getY() + 0.5;
        double z = center.getZ() + 0.5;

        // 大量飞溅的石块粉尘粒子
        level.sendParticles(
                ParticleTypes.POOF,
                x, y, z,
                (int) (200 * stressScale),
                3.0, 3.0, 3.0,
                0.2
        );

        // 强烈的碎石块粒子喷发
        level.sendParticles(
                new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, Blocks.COBBLESTONE.defaultBlockState()),
                x, y, z,
                (int) (150 * stressScale),
                2.0, 2.0, 2.0,
                0.4 // 高速度抛出
        );

        // 产生真实的爆炸伤害
        level.explode(
                null,
                x, y, z,
                (float) BURST_RADIUS * stressScale,
                Level.ExplosionInteraction.NONE
        );
    }
}
