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
 * Phase 4 rock burst event manager.
 * Triggers when stress > stability && disturbance >= threshold.
 */
public class RockBurstManager {

    private static final Random RANDOM = new Random();
    private static final int BURST_RADIUS = 3;
    public static final float DEFAULT_STABILITY = 40.0F;
    public static final float BURST_DISTURBANCE_THRESHOLD = 1.0F;

    private RockBurstManager() {}

    public static boolean tryTrigger(Level level, LevelChunk chunk, BlockPos center, ChunkStressData data) {
        if (data.getStability() <= 0.0F) {
            data.setStability(DEFAULT_STABILITY);
        }

        if (hasWaterNeighbor(level, center)) {
            data.setHasTouchedWater(true);
        }

        float stress = data.getStress();
        float stability = data.getStability();
        float disturbance = data.getDisturbance();

        if (stress > stability && disturbance >= BURST_DISTURBANCE_THRESHOLD) {
            if (level instanceof ServerLevel serverLevel0) {
                AABB checkArea = new AABB(center).inflate(BURST_RADIUS + 1);
                for (ServerPlayer p : serverLevel0.getEntitiesOfClass(ServerPlayer.class, checkArea)) {
                    if (!p.isSpectator() && getGentleArmorLevel(p) >= 3) {
                        return false;
                    }
                }
            }

            float baseProb = (float) Config.rockBurstProbability;

            if (data.hasTouchedWater()) {
                baseProb = baseProb * 0.05F;
            }

            if (RANDOM.nextFloat() > baseProb) {
                data.setDisturbance(0.0F);
                data.setStress(0.0F);
                return false;
            }

            data.setDisturbance(0.0F);
            data.setStress(0.0F);

            Strata.LOGGER.info("[Strata] ROCK BURST triggered at chunk {}: stress={}, stability={}, disturbance={}",
                    chunk.getPos(), stress, stability, disturbance);

            burst(level, chunk, center, data, stress);

            if (RANDOM.nextFloat() < 0.05F) {
                ChunkPos burstPos = chunk.getPos();
                Direction[] dirs = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
                Direction adj = dirs[RANDOM.nextInt(dirs.length)];
                ChunkPos nextChunk = new ChunkPos(burstPos.x + adj.getStepX(), burstPos.z + adj.getStepZ());
                if (level.hasChunk(nextChunk.x, nextChunk.z)) {
                    LevelChunk adjChunk = level.getChunk(nextChunk.x, nextChunk.z);
                    ChunkStressData adjData = ChunkStressStorage.getChunkData((ServerLevel) level, nextChunk);
                    if (adjData != null) {
                        adjData.addDisturbance(BURST_DISTURBANCE_THRESHOLD);
                        BlockPos adjCenter = nextChunk.getWorldPosition();
                        float adjStress = StressManager.calculate(level, adjChunk, adjCenter, adjData);
                        adjData.setStress(adjStress);
                        if (adjStress > adjData.getStability()) {
                            float adjProb = (float) Config.rockBurstProbability;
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

    private static boolean hasWaterNeighbor(Level level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
            if (!level.getFluidState(p).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static void burst(Level level, LevelChunk chunk, BlockPos center, ChunkStressData data, float stressAtTrigger) {
        if (!(level instanceof ServerLevel serverLevel)) return;

        float stressScale = Math.max(1.0F, stressAtTrigger / DEFAULT_STABILITY);
        stressScale = Math.min(3.0F, stressScale);

        AABB burstArea = new AABB(center).inflate(BURST_RADIUS + 1);
        var nearbyPlayers = level.getEntitiesOfClass(ServerPlayer.class, burstArea);
        int maxGentleLevel = 0;
        for (ServerPlayer p : nearbyPlayers) {
            int lvl = getGentleArmorLevel(p);
            if (lvl > maxGentleLevel) maxGentleLevel = lvl;
        }
        float blockScale = gentleBlockScale(maxGentleLevel);

        int exposedFacesCenter = countExposedFaces(serverLevel, center, data);
        boolean isNarrowMine = exposedFacesCenter <= 2;

        boolean anyDestroyed = false;
        int cx = center.getX();
        int cy = center.getY();
        int cz = center.getZ();
        final int r2 = BURST_RADIUS * BURST_RADIUS;

        for (int dx = -BURST_RADIUS; dx <= BURST_RADIUS; dx++) {
            for (int dy = -BURST_RADIUS; dy <= BURST_RADIUS; dy++) {
                for (int dz = -BURST_RADIUS; dz <= BURST_RADIUS; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r2) continue;

                    BlockPos pos = new BlockPos(cx + dx, cy + dy, cz + dz);
                    if (data.getPlayerPlacedBlocks().contains(pos.asLong())) continue;

                    BlockState state = level.getBlockState(pos);
                    if (!shouldEject(state, level, pos)) continue;

                    if (blockScale <= 0.0F) continue;
                    if (RANDOM.nextFloat() > blockScale) continue;

                    anyDestroyed = true;

                    if (isNarrowMine) {
                        Direction exposedDir = findExposedDirection(serverLevel, pos, data);
                        if (exposedDir != null) {
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                            FallingBlockEntity fallingBlock = FallingBlockEntity.fall(serverLevel, pos, state);
                            double motionX = exposedDir.getStepX() * 0.3 * stressScale;
                            double motionY = 0.1 + RANDOM.nextDouble() * 0.3;
                            double motionZ = exposedDir.getStepZ() * 0.3 * stressScale;
                            fallingBlock.setDeltaMovement(motionX, motionY, motionZ);
                        } else {
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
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

        if (anyDestroyed) {
            if (isNarrowMine) {
                spawnCollapseEffects(serverLevel, center, stressScale);
            } else {
                spawnExplosionEffects(serverLevel, center, stressScale);
            }
            damageAndBuryPlayers(serverLevel, center, isNarrowMine, stressScale, data, maxGentleLevel);
        }
    }

    static int getGentleArmorLevel(ServerPlayer player) {
        var lookup = player.level().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        var gentle = lookup.get(ModEnchantments.GENTLE).orElse(null);
        if (gentle == null) return 0;
        return net.minecraft.world.item.enchantment.EnchantmentHelper.getEnchantmentLevel(gentle, player);
    }

    private static float gentleBlockScale(int gentleLevel) {
        return switch (gentleLevel) {
            case 0 -> 1.0F;
            case 1 -> 0.75F;
            case 2 -> 0.50F;
            default -> 0.0F;
        };
    }

    private static float gentleDamageScale(int gentleLevel) {
        return switch (gentleLevel) {
            case 0 -> 1.0F;
            case 1 -> 0.50F;
            case 2 -> 0.25F;
            default -> 0.0F;
        };
    }

    private static void damageAndBuryPlayers(ServerLevel level, BlockPos center, boolean isNarrowMine, float stressScale, ChunkStressData data, int maxGentleLevel) {
        AABB area = new AABB(center).inflate(BURST_RADIUS + 1);
        for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, area)) {
            if (player.isSpectator()) continue;

            int gentleLevel = getGentleArmorLevel(player);
            if (gentleLevel >= 3) continue;

            if (!isNarrowMine && isOpenCeilingAbove(level, player)) {
                collapseUnderPlayer(level, player, data, gentleLevel);
                continue;
            }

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

            float damage = 16.0F * stressScale;
            damage = Math.min(40.0F, damage);
            damage *= gentleDamageScale(gentleLevel);
            player.hurt(customSource, damage);

            if (!player.isAlive() || player.getHealth() <= 0.0F) {
                BlockPos pPos = player.blockPosition();
                int baseBuryCount = 50 + RANDOM.nextInt(30);
                int buryCount = (int) (baseBuryCount * gentleBlockScale(gentleLevel));
                buryCount = Math.max(0, buryCount);
                for (int i = 0; i < buryCount; i++) {
                    BlockPos dropPos = pPos.offset(
                            RANDOM.nextInt(6) - 2,
                            1 + RANDOM.nextInt(6),
                            RANDOM.nextInt(6) - 2);
                    if (level.getBlockState(dropPos).isAir()) {
                        BlockState rock = (RANDOM.nextBoolean() ? Blocks.COBBLED_DEEPSLATE : Blocks.COBBLESTONE).defaultBlockState();
                        FallingBlockEntity fb = FallingBlockEntity.fall(level, dropPos, rock);
                    }
                }
            }
        }
    }

    private static boolean isOpenCeilingAbove(ServerLevel level, ServerPlayer player) {
        BlockPos base = player.blockPosition();
        int minX = base.getX() - 2, maxX = base.getX() + 2;
        int minZ = base.getZ() - 2, maxZ = base.getZ() + 2;
        int topY = base.getY() + 10;

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = base.getY(); y <= topY; y++) {
                    BlockState state = level.getBlockState(new BlockPos(x, y, z));
                    if (shouldEject(state, level, new BlockPos(x, y, z))) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static void collapseUnderPlayer(ServerLevel level, ServerPlayer player, ChunkStressData data, int gentleLevel) {
        float baseProb = (float) Config.narrowCollapseProbability;
        if (data != null && data.hasTouchedWater()) {
            baseProb = baseProb * 0.05F;
        }

        if (RANDOM.nextFloat() < baseProb) {
            BlockPos feet = player.blockPosition().below();
            int depth = 1 + RANDOM.nextInt(3);
            int actualDepth = (int) Math.ceil(depth * gentleBlockScale(gentleLevel));
            actualDepth = Math.max(1, actualDepth);

            for (int i = 0; i < actualDepth; i++) {
                BlockPos below = feet.below(i);
                BlockState state = level.getBlockState(below);
                if (!shouldEject(state, level, below)) continue;
                level.setBlock(below, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }

        if (!player.isCreative() && !player.isSpectator()) {
            float collapseDamage = 16.0F * gentleDamageScale(gentleLevel);
            player.hurt(level.damageSources().source(ModDamageTypes.ROCK_BURST_STILL), collapseDamage);
        }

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
                        double mx = -corner * 0.4;
                        double mz = -corner2 * 0.4;
                        fb.setDeltaMovement(mx, RANDOM.nextDouble() * 0.3 + 0.1, mz);
                    }
                }
                if (cornerIdx >= cornerCount) break;
            }
        }
    }

    private static Direction findExposedDirection(ServerLevel level, BlockPos pos, ChunkStressData data) {
        for (Direction dir : Direction.values()) {
            BlockPos neighbor = pos.relative(dir);
            if (!data.getPlayerPlacedBlocks().contains(neighbor.asLong()) && level.getBlockState(neighbor).isAir()) {
                return dir;
            }
        }
        return null;
    }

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

    private static boolean shouldEject(BlockState state, BlockGetter level, BlockPos pos) {
        if (!state.isSolidRender(level, pos)) return false;
        Block block = state.getBlock();
        return block != Blocks.BEDROCK
                && block != Blocks.REINFORCED_DEEPSLATE
                && block != Blocks.OBSIDIAN
                && block != Blocks.END_PORTAL_FRAME
                && block != Blocks.NETHERITE_BLOCK
                && !(block instanceof net.minecraft.world.level.block.LeavesBlock)
                && !(block instanceof net.minecraft.world.level.block.MushroomBlock);
    }

    private static void spawnCollapseEffects(ServerLevel level, BlockPos center, float stressScale) {
        double x = center.getX() + 0.5;
        double y = center.getY() + 0.5;
        double z = center.getZ() + 0.5;

        int count = (int) (300 * stressScale);
        level.sendParticles(ParticleTypes.POOF, x, y, z, count, 2.5, 2.5, 2.5, 0.15);

        level.sendParticles(
                new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, Blocks.COBBLED_DEEPSLATE.defaultBlockState()),
                x, y, z, (int) (100 * stressScale), 1.5, 1.5, 1.5, 0.2);

        level.playSound(null, center, SoundEvents.STONE_BREAK, SoundSource.BLOCKS,
                2.0F * stressScale, 0.5F + RANDOM.nextFloat() * 0.2F);
    }

    private static void spawnExplosionEffects(ServerLevel level, BlockPos center, float stressScale) {
        double x = center.getX() + 0.5;
        double y = center.getY() + 0.5;
        double z = center.getZ() + 0.5;

        level.sendParticles(ParticleTypes.POOF, x, y, z, (int) (200 * stressScale), 3.0, 3.0, 3.0, 0.2);

        level.sendParticles(
                new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, Blocks.COBBLESTONE.defaultBlockState()),
                x, y, z, (int) (150 * stressScale), 2.0, 2.0, 2.0, 0.4);

        level.explode(null, x, y, z, (float) BURST_RADIUS * stressScale, Level.ExplosionInteraction.NONE);
    }
}
