package com.yorunoken.speakNoBlocks;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import java.util.Set;

public class BlockHandler {
    // 1 means the player's chunk and the 8 around it (3x3)
    private static final int CHUNK_RADIUS = 1;

    private final MinecraftServer server;
    private final Set<Block> targetBlocks;

    public BlockHandler(MinecraftServer server, Set<Block> targetBlocks) {
        this.server = server;
        this.targetBlocks = targetBlocks;
    }

    public void breakBlocks() {
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            ServerWorld world = player.getServerWorld();
            ChunkPos center = player.getChunkPos();

            for (int x = center.x - CHUNK_RADIUS; x <= center.x + CHUNK_RADIUS; x++) {
                for (int z = center.z - CHUNK_RADIUS; z <= center.z + CHUNK_RADIUS; z++) {
                    // Skip chunks that aren't loaded, as loading or generating them would freeze the server
                    if (world.getChunkManager().getWorldChunk(x, z) != null) {
                        breakBlocksInChunk(world, new ChunkPos(x, z));
                    }
                }
            }
        }
    }

    private void breakBlocksInChunk(ServerWorld world, ChunkPos chunk) {
        // hard-coded limits of Minecraft
        int minY = -64;
        int maxY = 319;

        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int x = chunk.getStartX(); x <= chunk.getEndX(); x++) {
            for (int z = chunk.getStartZ(); z <= chunk.getEndZ(); z++) {
                for (int y = minY; y <= maxY; y++) {
                    pos.set(x, y, z);

                    BlockState state = world.getBlockState(pos);

                    if (targetBlocks.contains(state.getBlock())) {
                        // world.addBlockBreakParticles(pos, state);
                        world.setBlockState(pos, Blocks.AIR.getDefaultState(), 3);
                    }
                }
            }
        }
    }
}
