package dev.candycup.lifestealutils.ui.alliancesv2;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

final class V2ConfirmationDialog {
    private static final int PANEL_WIDTH = 320;
    private static final int PANEL_HEIGHT = 76;
    private static final int BUTTON_WIDTH = 100;
    private static final int BUTTON_SPACING = 12;

    private final Screen screen;
    private final Button confirmButton;
    private final Button cancelButton;

    private Component message = Component.empty();
    private Runnable action;

    V2ConfirmationDialog(Screen screen, Consumer<Button> widgetAdder) {
        this.screen = screen;
        this.confirmButton = Button.builder(Component.translatable("lsu.alliances2.button.confirm"), button -> confirm())
                .width(BUTTON_WIDTH)
                .build();
        this.cancelButton = Button.builder(Component.translatable("lsu.alliances2.button.cancel"), button -> cancel())
                .width(BUTTON_WIDTH)
                .build();
        hideButtons();
        widgetAdder.accept(confirmButton);
        widgetAdder.accept(cancelButton);
    }

    boolean isActive() {
        return action != null;
    }

    void request(Component message, Runnable action) {
        if (action == null) {
            return;
        }
        this.message = message == null ? Component.empty() : message;
        this.action = action;
        confirmButton.visible = true;
        confirmButton.active = true;
        cancelButton.visible = true;
        cancelButton.active = true;
        screen.clearFocus();
        reposition();
    }

    void confirm() {
        Runnable toRun = action;
        reset();
        if (toRun != null) {
            toRun.run();
        }
    }

    void cancel() {
        reset();
    }

    private void reset() {
        action = null;
        message = Component.empty();
        hideButtons();
    }

    private void hideButtons() {
        confirmButton.visible = false;
        confirmButton.active = false;
        cancelButton.visible = false;
        cancelButton.active = false;
    }

    void reposition() {
        int panelTop = (screen.height - PANEL_HEIGHT) / 2;
        int buttonY = panelTop + PANEL_HEIGHT - 12 - 20;
        int totalWidth = BUTTON_WIDTH * 2 + BUTTON_SPACING;
        int startX = (screen.width - totalWidth) / 2;
        cancelButton.setX(startX);
        cancelButton.setY(buttonY);
        confirmButton.setX(startX + BUTTON_WIDTH + BUTTON_SPACING);
        confirmButton.setY(buttonY);
    }

    void renderBackdrop(GuiGraphics guiGraphics) {
        if (!isActive()) {
            return;
        }
        guiGraphics.fill(0, 0, screen.width, screen.height, 0x99000000);
        int left = (screen.width - PANEL_WIDTH) / 2;
        int top = (screen.height - PANEL_HEIGHT) / 2;
        guiGraphics.fill(left - 1, top - 1, left + PANEL_WIDTH + 1, top + PANEL_HEIGHT + 1, 0xFF555555);
        guiGraphics.fill(left, top, left + PANEL_WIDTH, top + PANEL_HEIGHT, 0xF0101010);
    }

    void renderMessage(GuiGraphics guiGraphics, Font font) {
        if (!isActive()) {
            return;
        }
        int panelTop = (screen.height - PANEL_HEIGHT) / 2;
        guiGraphics.drawCenteredString(font, message, screen.width / 2, panelTop + 14, 0xFFFFFFFF);
    }

    boolean isOverConfirm(double mouseX, double mouseY) {
        return isActive() && confirmButton.isMouseOver(mouseX, mouseY);
    }

    boolean isOverCancel(double mouseX, double mouseY) {
        return isActive() && cancelButton.isMouseOver(mouseX, mouseY);
    }
}
