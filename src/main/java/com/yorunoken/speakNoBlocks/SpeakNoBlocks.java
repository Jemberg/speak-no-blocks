package com.yorunoken.speakNoBlocks;

import com.yorunoken.speakNoBlocks.config.ModConfig;
import com.yorunoken.speakNoBlocks.network.VoicePacketPayload;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Block;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.HashSet;
import java.util.Set;

public class SpeakNoBlocks implements ModInitializer {
    public static final String MOD_ID = "speak-no-blocks";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private final TriggerCooldown cooldown = new TriggerCooldown();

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

                new BlockHandler(server, targetBlocks).breakBlocks();
            });
        }));

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                server.execute(() -> cooldown.forget(handler.getPlayer().getUuid())));
    }
}
