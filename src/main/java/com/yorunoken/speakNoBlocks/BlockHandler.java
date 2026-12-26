package com.yorunoken.speakNoBlocks;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Breaks the target blocks in the chunks that were around each player when this was created,
 * so that players can still get out of there before {@link #breakBlocks()} is called.
 */
public class BlockHandler {
    // 1 means the player's chunk and the 8 around it (3x3)
    private static final int CHUNK_RADIUS = 1;

    private record TargetChunk(ServerWorld world, ChunkPos pos) {}

    private final Set<TargetChunk> targetChunks = new LinkedHashSet<>();
    private final Set<Block> targetBlocks;

    public BlockHandler(MinecraftServer server, Set<Block> targetBlocks) {
        this.targetBlocks = targetBlocks;

        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            ChunkPos center = player.getChunkPos();

            for (int x = center.x - CHUNK_RADIUS; x <= center.x + CHUNK_RADIUS; x++) {
                for (int z = center.z - CHUNK_RADIUS; z <= center.z + CHUNK_RADIUS; z++) {
                    targetChunks.add(new TargetChunk(player.getServerWorld(), new ChunkPos(x, z)));
                }
            }
        }
    }

    public void breakBlocks() {
        for (TargetChunk chunk : targetChunks) {
            // Skip chunks that aren't loaded, as loading or generating them would freeze the server
            if (chunk.world.getChunkManager().getWorldChunk(chunk.pos.x, chunk.pos.z) != null) {
                breakBlocksInChunk(chunk.world, chunk.pos);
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
