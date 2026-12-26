package com.yorunoken.speakNoBlocks.client.util;

import com.yorunoken.speakNoBlocks.SpeakNoBlocks;
import net.minecraft.client.MinecraftClient;
import org.apache.commons.io.FileUtils;

import java.io.*;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class VoskDownloader {

    private static final String MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-en-us-0.22.zip";
    // Has to be updated together with MODEL_URL
    private static final String MODEL_SHA256 = "47f9a81ebb039dbb0bd319175c36ac393c0893b796c2b6303e64cf58c27b69f6";

    private static final int TIMEOUT_MS = 30_000;

    private static final String MODEL_DIR = "vosk-model";

    // null until a download is started
    private static volatile String status = null;
    public static volatile boolean isDownloading = false;
    public static volatile float progress = 0.0f;

    public static String getStatus() {
        String current = status;
        if (current != null) return current;
        return isInstalled() ? "Installed" : "Not installed";
    }

    public static boolean isInstalled() {
        return isModel(gameDir().resolve(MODEL_DIR));
    }

    private static Path gameDir() {
        return MinecraftClient.getInstance().runDirectory.toPath();
    }

    public static void startDownload(VoskHandler handler) {
        if (isDownloading) return;
        isDownloading = true;
        progress = 0.0f;
        status = "Starting Download...";
        handler.stop();

        new Thread(() -> {
            try {
                downloadAndInstall(gameDir(), URI.create(MODEL_URL).toURL(), MODEL_SHA256, handler);

                status = "Done! Start the model";
                progress = 1.0f;
            } catch (Exception e) {
                SpeakNoBlocks.LOGGER.error("Could not download the voice model", e);
                status = "Error: " + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
                progress = 0.0f;
            } finally {
                isDownloading = false;
            }
        }, "Vosk Downloader thread").start();
    }

    // The installed model is only touched once the new one is downloaded, verified and unzipped
    static void downloadAndInstall(Path gameDir, URL url, String sha256, VoskHandler handler) throws Exception {
        Path finalDest = gameDir.resolve(MODEL_DIR);
        Path oldModel = gameDir.resolve("vosk-model-old");
        Path tempZip = gameDir.resolve("vosk_temp.zip");
        Path tempExtractDir = gameDir.resolve("vosk_temp_extract");

        try {
            // Left behind if the game was closed halfway through
            deletePath(tempZip);
            deletePath(tempExtractDir);

            String actualSha256 = download(url, tempZip);

            if (!actualSha256.equalsIgnoreCase(sha256)) {
                SpeakNoBlocks.LOGGER.error("Expected the model's SHA-256 to be {}, but it was {}", sha256, actualSha256);
                throw new IOException("the download is corrupted, please try again");
            }

            status = "Unzipping (this may take a moment)...";
            unzip(tempZip, tempExtractDir);

            Path modelRoot = findModelRoot(tempExtractDir);
            if (modelRoot == null) {
                throw new IOException("Downloaded zip does not contain a valid model structure!");
            }

            status = "Installing...";
            handler.stopAndWait();
            replaceModel(modelRoot, finalDest, oldModel);
        } finally {
            deletePath(tempZip);
            deletePath(tempExtractDir);
        }
    }

    /** Downloads the file and returns its SHA-256 hash. */
    private static String download(URL url, Path dest) throws IOException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");

        URLConnection connection = url.openConnection();
        connection.setConnectTimeout(TIMEOUT_MS);
        connection.setReadTimeout(TIMEOUT_MS);
        long fileSize = connection.getContentLengthLong();

        try (InputStream in = new BufferedInputStream(connection.getInputStream());
             OutputStream out = Files.newOutputStream(dest)) {

            byte[] dataBuffer = new byte[8192]; // 8KB buffer
            int bytesRead;
            long totalRead = 0;

            while ((bytesRead = in.read(dataBuffer)) != -1) {
                out.write(dataBuffer, 0, bytesRead);
                digest.update(dataBuffer, 0, bytesRead);
                totalRead += bytesRead;

                if (fileSize > 0) {
                    progress = (float) totalRead / fileSize;
                    int percent = (int) (progress * 100);
                    status = "Downloading: " + percent + "%";
                }
            }
        }

        return HexFormat.of().formatHex(digest.digest());
    }

    /** Swaps in the new model, and puts the old one back if that fails. */
    private static void replaceModel(Path newModel, Path finalDest, Path oldModel) throws IOException {
        if (Files.exists(finalDest)) {
            deletePath(oldModel);
            Files.move(finalDest, oldModel);
        }

        try {
            Files.move(newModel, finalDest);
        } catch (IOException e) {
            if (Files.exists(oldModel)) Files.move(oldModel, finalDest);
            throw e;
        }

        deletePath(oldModel);
    }

    private static Path findModelRoot(Path startDir) throws IOException {
        try (Stream<Path> walk = Files.walk(startDir, 2)) { // Search depth of 2 is enough
            return walk.filter(VoskDownloader::isModel)
                    .findFirst()
                    .orElse(null);
        }
    }

    private static boolean isModel(Path dir) {
        return Files.isDirectory(dir) && (Files.exists(dir.resolve("conf")) || Files.exists(dir.resolve("final.mdl")));
    }

    private static void unzip(Path zipFile, Path destDir) throws IOException {
        try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(zipFile))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                Path newPath = destDir.resolve(entry.getName()).normalize();
                if (entry.isDirectory()) {
                    Files.createDirectories(newPath);
                } else {
                    Files.createDirectories(newPath.getParent());
                    try (OutputStream os = Files.newOutputStream(newPath)) {
                        zis.transferTo(os);
                    }
                }
            }
        }
    }

    private static void deletePath(Path path) {
        try {
            if (Files.exists(path)) {
                if (Files.isDirectory(path)) {
                    FileUtils.deleteDirectory(path.toFile());
                } else {
                    Files.delete(path);
                }
            }
        } catch (IOException e) {
            System.err.println("Failed to delete: " + path);
            e.printStackTrace();
        }
    }
}