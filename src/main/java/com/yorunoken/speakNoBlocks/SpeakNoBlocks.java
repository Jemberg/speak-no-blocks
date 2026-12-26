package com.yorunoken.speakNoBlocks;

import com.yorunoken.speakNoBlocks.config.ModConfig;
import com.yorunoken.speakNoBlocks.network.VoicePacketPayload;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Block;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class SpeakNoBlocks implements ModInitializer {
    public static final String MOD_ID = "speak-no-blocks";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    // time for players to get away before the blocks around them break
    private static final int BREAK_DELAY_SECONDS = 5;
    private static final int TICKS_PER_SECOND = 20;

    private record PendingBreak(BlockHandler blockHandler, int dueTick) {}

    private final TriggerCooldown cooldown = new TriggerCooldown();
    private final List<PendingBreak> pendingBreaks = new ArrayList<>();

    @Override
    public void onInitialize() {
        // load config
        ModConfig.load();

        // register the bridge
        PayloadTypeRegistry.playC2S().register(VoicePacketPayload.ID, VoicePacketPayload.CODEC);


        ServerPlayNetworking.registerGlobalReceiver(VoicePacketPayload.ID, ((payload, context) -> {
            MinecraftServer server = context.server();

            server.execute(() -> {
                ServerPlayerEntity player = context.player();
                double cooldownSeconds = ModConfig.get().cooldownSeconds;

                TriggerCooldown.Result result = cooldown.tryTrigger(player.getUuid(), System.nanoTime(), cooldownSeconds);
                if (result != TriggerCooldown.Result.ALLOWED) {
                    if (result == TriggerCooldown.Result.FIRST_IGNORED) {
                        LOGGER.info("Ignoring voice triggers from {} during their {}s cooldown", player.getName().getString(), cooldownSeconds);
                    }
                    return;
                }

                Set<Block> targetBlocks = new HashSet<>();

                System.out.println("Received block IDs from " + player.getName().getString());
                for (String blockId : payload.blockIds()) {
                    System.out.println(" - " + blockId);
                    targetBlocks.add(Registries.BLOCK.get(Identifier.tryParse(blockId)));
                }

                server.getPlayerManager().broadcast(createWarning(player, payload), false);
                pendingBreaks.add(new PendingBreak(new BlockHandler(server, targetBlocks), server.getTicks() + BREAK_DELAY_SECONDS * TICKS_PER_SECOND));
            });
        }));

        ServerTickEvents.END_SERVER_TICK.register(server -> pendingBreaks.removeIf(pending -> {
            if (server.getTicks() < pending.dueTick()) return false;
            pending.blockHandler().breakBlocks();
            return true;
        }));

        // In singleplayer, the next world must not inherit these
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> pendingBreaks.clear());

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                server.execute(() -> cooldown.forget(handler.getPlayer().getUuid())));
    }

    private static Text createWarning(ServerPlayerEntity player, VoicePacketPayload payload) {
        return Text.empty()
                .append(player.getDisplayName())
                .append(" said ")
                .append(Text.literal(payload.word()).formatted(Formatting.RED, Formatting.BOLD))
                .append(" in \"" + payload.sentence() + "\". ")
                .append(Text.literal("Run! It breaks in " + BREAK_DELAY_SECONDS + " seconds.").formatted(Formatting.YELLOW));
    }
}
