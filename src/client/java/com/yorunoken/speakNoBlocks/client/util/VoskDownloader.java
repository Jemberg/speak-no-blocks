package com.yorunoken.speakNoBlocks.client.util;

import com.yorunoken.speakNoBlocks.SpeakNoBlocks;
import net.minecraft.client.MinecraftClient;
import org.apache.commons.io.FileUtils;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class VoskDownloader {

    private static final String MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-en-us-0.22.zip";
    // Has to be updated together with MODEL_URL. Change PARTIAL_DOWNLOAD too then, so that
    // a partial download of the old model isn't continued with the new one.
    private static final String MODEL_SHA256 = "47f9a81ebb039dbb0bd319175c36ac393c0893b796c2b6303e64cf58c27b69f6";

    private static final int TIMEOUT_MS = 30_000;

    private static final String MODEL_DIR = "vosk-model";
    private static final String PARTIAL_DOWNLOAD = "vosk_temp.zip";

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

    /** Whether an interrupted download can be continued. */
    public static boolean hasPartialDownload() {
        return Files.exists(gameDir().resolve(PARTIAL_DOWNLOAD));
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
        Path tempZip = gameDir.resolve(PARTIAL_DOWNLOAD);
        Path tempExtractDir = gameDir.resolve("vosk_temp_extract");

        try {
            // Left behind if the game was closed while unzipping
            deletePath(tempExtractDir);

            download(url, tempZip);

            status = "Verifying...";
            String actualSha256 = sha256(tempZip);
            if (!actualSha256.equalsIgnoreCase(sha256)) {
                deletePath(tempZip); // can't be continued, so start over next time
                SpeakNoBlocks.LOGGER.error("Expected the model's SHA-256 to be {}, but it was {}", sha256, actualSha256);
                throw new IOException("the download is corrupted, please try again");
            }

            status = "Unzipping (this may take a moment)...";
            unzip(tempZip, tempExtractDir);

            Path modelRoot = findModelRoot(tempExtractDir);
            if (modelRoot == null) {
                deletePath(tempZip); // otherwise the next download would continue from it
                throw new IOException("Downloaded zip does not contain a valid model structure!");
            }

            status = "Installing...";
            handler.stopAndWait();
            replaceModel(modelRoot, finalDest, oldModel);
            deletePath(tempZip);
        } finally {
            deletePath(tempExtractDir);
        }
    }

    /** Downloads the file, continuing where an earlier attempt stopped. */
    private static void download(URL url, Path dest) throws IOException {
        while (true) {
            long sizeBefore = sizeOf(dest);
            try {
                downloadRest(url, dest);
                return;
            } catch (IOException e) {
                // The server tends to stall, so reconnect for as long as that gets us further
                if (sizeOf(dest) <= sizeBefore) throw e;
                SpeakNoBlocks.LOGGER.warn("The model download was interrupted at {} bytes, reconnecting: {}", sizeOf(dest), e.toString());
            }
        }
    }

    private static void downloadRest(URL url, Path dest) throws IOException {
        long downloaded = sizeOf(dest);

        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(TIMEOUT_MS);
        connection.setReadTimeout(TIMEOUT_MS);
        if (downloaded > 0) {
            connection.setRequestProperty("Range", "bytes=" + downloaded + "-");
        }

        try {
            int response = connection.getResponseCode();
            if (response == 416) return; // nothing left to download

            boolean resuming = response == HttpURLConnection.HTTP_PARTIAL;
            if (!resuming) downloaded = 0; // the server is sending the whole file

            long remaining = connection.getContentLengthLong();
            long fileSize = remaining < 0 ? -1 : downloaded + remaining;

            try (InputStream in = connection.getInputStream();
                 OutputStream out = Files.newOutputStream(dest, StandardOpenOption.CREATE,
                         resuming ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING)) {

                byte[] dataBuffer = new byte[8192]; // 8KB buffer
                int bytesRead;

                while ((bytesRead = in.read(dataBuffer)) != -1) {
                    out.write(dataBuffer, 0, bytesRead);
                    downloaded += bytesRead;

                    if (fileSize > 0) {
                        progress = (float) downloaded / fileSize;
                        int percent = (int) (progress * 100);
                        status = "Downloading: " + percent + "%";
                    }
                }
            }

            if (downloaded < fileSize) {
                throw new IOException("the connection was closed early");
            }
        } finally {
            connection.disconnect();
        }
    }

    private static long sizeOf(Path file) throws IOException {
        return Files.exists(file) ? Files.size(file) : 0;
    }

    private static String sha256(Path file) throws IOException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[1 << 16];
            int bytesRead;
            while ((bytesRead = in.read(buffer)) != -1) {
                digest.update(buffer, 0, bytesRead);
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