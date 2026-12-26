package com.yorunoken.speakNoBlocks.network;

import com.yorunoken.speakNoBlocks.SpeakNoBlocks;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

import java.util.List;

/**
 * @param word     the trigger word that was detected
 * @param sentence what the player said up to and including that word
 * @param blockIds the blocks to break
 */
public record VoicePacketPayload(String word, String sentence, List<String> blockIds) implements CustomPayload {
    // Not "block_ids" as in v1.0, whose packets had no word and sentence and can't be read anymore
    public static final CustomPayload.Id<VoicePacketPayload> ID = new CustomPayload.Id<>(Identifier.of(SpeakNoBlocks.MOD_ID, "voice_trigger"));

    public static final PacketCodec<RegistryByteBuf, VoicePacketPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.STRING, VoicePacketPayload::word,
            PacketCodecs.STRING, VoicePacketPayload::sentence,
            PacketCodecs.STRING.collect(PacketCodecs.toList()), VoicePacketPayload::blockIds,
            VoicePacketPayload::new);

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
