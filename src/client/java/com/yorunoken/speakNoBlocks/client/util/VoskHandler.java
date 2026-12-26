package com.yorunoken.speakNoBlocks.client.util;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yorunoken.speakNoBlocks.SpeakNoBlocks;
import com.yorunoken.speakNoBlocks.config.ModConfig;
import com.yorunoken.speakNoBlocks.network.VoicePacketPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import org.vosk.LibVosk;
import org.vosk.LogLevel;
import org.vosk.Model;
import org.vosk.Recognizer;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.TargetDataLine;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class VoskHandler {
    public enum State {
        STOPPED,
        LOADING,
        LISTENING,
        /** Asked to stop, but the model and microphone are not released yet. */
        STOPPING,
        ERROR
    }

    private static final float SAMPLE_RATE = 16000.0f;

    // Only changed while holding the lock on this object
    private volatile State state = State.STOPPED;
    private volatile String error = "";
    private Thread listenerThread;

    public State getState() {
        return state;
    }

    /** Whether the voice model is loaded, being loaded or being released. */
    public boolean isActive() {
        return state != State.STOPPED && state != State.ERROR;
    }

    public String getStatus() {
        return switch (state) {
            case STOPPED -> "Stopped";
            case LOADING -> "Loading model...";
            case LISTENING -> "Listening";
            case STOPPING -> "Stopping...";
            case ERROR -> "Error: " + error;
        };
    }

    public synchronized void start() {
        // Also refuses while stopping, as the previous model is still in memory
        if (isActive()) return;

        state = State.LOADING;
        listenerThread = new Thread(this::run, "Vosk Listener thread");
        listenerThread.start();
    }

    public synchronized void stop() {
        if (isActive()) state = State.STOPPING;
    }

    /** Stops listening and waits until the model and microphone are released. Don't call this from the render thread. */
    public void stopAndWait() throws InterruptedException {
        Thread thread;
        synchronized (this) {
            stop();
            thread = listenerThread;
        }
        if (thread != null) thread.join();
    }

    private void run() {
        String failure = null;
        try {
            listen();
        } catch (LinkageError e) {
            // Vosk's native library is missing or can't run on this system
            SpeakNoBlocks.LOGGER.error("Could not load the Vosk native library", e);
            failure = "voice recognition is not supported on this computer";
        } catch (Throwable e) {
            SpeakNoBlocks.LOGGER.error("Voice recognition failed", e);
            failure = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        }

        // Everything is released by now, so it's safe to start again
        synchronized (this) {
            error = failure;
            state = failure == null ? State.STOPPED : State.ERROR;
        }
    }

    private void listen() throws Exception {
        Path modelPath = MinecraftClient.getInstance().runDirectory.toPath().toAbsolutePath().resolve("vosk-model");
        if (!Files.isDirectory(modelPath)) {
            throw new IOException("no voice model found, download it first");
        }

        // Checked before loading the model, which is slow and needs a lot of memory
        AudioFormat format = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);
        if (!AudioSystem.isLineSupported(info)) {
            throw new IOException("no supported microphone found");
        }

        LibVosk.setLogLevel(LogLevel.DEBUG);
        SpeakNoBlocks.LOGGER.info("Loading the voice model from {}", modelPath);

        try (Model model = new Model(modelPath.toString());
             Recognizer recognizer = new Recognizer(model, SAMPLE_RATE);
             TargetDataLine microphone = (TargetDataLine) AudioSystem.getLine(info)) {

            microphone.open(format);
            microphone.start();

            synchronized (this) {
                if (state != State.LOADING) return; // stopped while loading
                state = State.LISTENING;
            }
            SpeakNoBlocks.LOGGER.info("Listening for voice commands");

            byte[] buffer = new byte[2000];
            while (state == State.LISTENING) {
                int bytesRead = microphone.read(buffer, 0, buffer.length);
                if (bytesRead <= 0) {
                    throw new IOException("the microphone stopped working");
                }

                String json = recognizer.acceptWaveForm(buffer, bytesRead)
                        ? recognizer.getResult()
                        : recognizer.getPartialResult();
                processVoiceCommand(recognizer, json);
            }
        }
    }

    private void processVoiceCommand(Recognizer recognizer, String json) {
        if (json == null || json.isEmpty()) return;

        try {
            JsonObject obj = JsonParser.parseString(json).getAsJsonObject();
            String text = "";

            // Handle for complete sentences *and* partial sentences
            if (obj.has("text")) text = obj.get("text").getAsString();
            else if (obj.has("partial")) text = obj.get("partial").getAsString();

            if (text.isEmpty()) return;

            Map<String, List<String>> commands = ModConfig.get().getCommandMap();

            Optional<String> match = commands.keySet().stream()
                    .filter(text::contains)
                    .max(Comparator.comparingInt(String::length));

            if (match.isPresent()) {
                String keyword = match.get();
                List<String> blocks = commands.get(keyword);
                System.out.println("Matched: " + keyword);
                System.out.println("Blocks to destroy: " + blocks);

                ClientPlayNetworking.send(new VoicePacketPayload(keyword, text, blocks));
                recognizer.reset();
            }

        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
