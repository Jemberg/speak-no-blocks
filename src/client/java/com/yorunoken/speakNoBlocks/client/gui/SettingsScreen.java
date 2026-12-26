package com.yorunoken.speakNoBlocks.client.gui;

import com.yorunoken.speakNoBlocks.client.SpeakNoBlocksClient;
import com.yorunoken.speakNoBlocks.client.util.VoskDownloader;
import com.yorunoken.speakNoBlocks.client.util.VoskHandler;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

public class SettingsScreen extends Screen {

    private final Screen parent;
    private ButtonWidget downloadBtn;
    private ButtonWidget toggleBtn;

    public SettingsScreen(Screen parent) {
        super(Text.of("Speak No Blocks Configuration"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int buttonWidth = 200;
        int buttonHeight = 20;
        int centerX = this.width / 2 - buttonWidth / 2;
        int startY = this.height / 4 + 24;

        this.toggleBtn = ButtonWidget.builder(Text.of("Start Voice"), button -> {
                    VoskHandler handler = SpeakNoBlocksClient.speechHandler;
                    if (handler.isActive()) {
                        handler.stop();
                    } else {
                        handler.start();
                    }
                    this.updateButtons();
                })
                .dimensions(centerX, startY, buttonWidth, buttonHeight)
                .build();
        this.addDrawableChild(toggleBtn);

        this.downloadBtn = ButtonWidget.builder(Text.of("Download Model (1.8G)"), button -> {
                    if (VoskDownloader.isInstalled()) {
                        this.confirmReinstall();
                    } else {
                        this.startDownload();
                    }
                })
                .dimensions(centerX, startY + 48, buttonWidth, buttonHeight)
                .build();
        this.addDrawableChild(downloadBtn);

        this.addDrawableChild(ButtonWidget.builder(Text.of("Done"), button -> this.close())
                .dimensions(centerX, this.height - 40, buttonWidth, buttonHeight)
                .build());

        this.updateButtons();
    }

    private void startDownload() {
        VoskDownloader.startDownload(SpeakNoBlocksClient.speechHandler);
        this.updateButtons();
    }

    private void confirmReinstall() {
        if (this.client == null) return;

        this.client.setScreen(new ConfirmScreen(confirmed -> {
            this.client.setScreen(this);
            if (confirmed) this.startDownload();
        }, Text.of("Download the model again?"), Text.of("The voice model is already installed. You only need this if it doesn't work. It's a 1.8 GB download.")));
    }

    private static String getDownloadLabel() {
        if (VoskDownloader.isDownloading) return "Downloading...";
        if (VoskDownloader.isInstalled()) return "Reinstall Model (1.8G)";
        if (VoskDownloader.hasPartialDownload()) return "Resume Download (1.8G)";
        return "Download Model (1.8G)";
    }

    private void updateButtons() {
        VoskHandler handler = SpeakNoBlocksClient.speechHandler;
        boolean downloading = VoskDownloader.isDownloading;

        if (this.toggleBtn != null) {
            this.toggleBtn.setMessage(handler.isActive() ? Text.of("Stop Voice") : Text.of("Start Voice"));
            // The model can't be loaded while it's being replaced
            this.toggleBtn.active = !downloading && handler.getState() != VoskHandler.State.STOPPING;
        }

        if (this.downloadBtn != null) {
            this.downloadBtn.active = !downloading;
            this.downloadBtn.setMessage(Text.of(getDownloadLabel()));
        }
    }

    @Override
    public void tick() {
        this.updateButtons();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);

        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 20, 0xFFFFFFFF);

        VoskHandler handler = SpeakNoBlocksClient.speechHandler;
        int voiceColor = switch (handler.getState()) {
            case LISTENING -> 0xFF55FF55;
            case ERROR -> 0xFFFF5555;
            default -> 0xFFAAAAAA;
        };
        context.drawCenteredTextWithShadow(this.textRenderer, Text.of("Voice Status: " + handler.getStatus()), this.width / 2, this.toggleBtn.getY() - 15, voiceColor);

        String dlStatus = VoskDownloader.getStatus();
        int dlColor = dlStatus.startsWith("Done") || dlStatus.equals("Installed") ? 0xFF55FF55 : (dlStatus.startsWith("Error") ? 0xFFFF5555 : 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(this.textRenderer, Text.of("Model Status: " + dlStatus), this.width / 2, this.downloadBtn.getY() - 15, dlColor);
    }

    @Override
    public void close() {
        if (this.client != null) {
            this.client.setScreen(this.parent);
        }
    }
}