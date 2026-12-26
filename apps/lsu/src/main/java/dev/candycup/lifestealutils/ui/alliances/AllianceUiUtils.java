package dev.candycup.lifestealutils.ui.alliances;

import dev.candycup.lifestealutils.features.alliances.AllianceModels;
import dev.candycup.lifestealutils.features.alliances.AllianceService;
import dev.candycup.lifestealutils.interapi.MessagingUtils;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

public final class AllianceUiUtils {
    public static final int COLOR_WHITE = 0xFFFFFFFF;
    public static final int COLOR_WARNING = 0xFFFFAA00;

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());

    private AllianceUiUtils() {
    }

    public static Integer parseColor(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        if (value.startsWith("#")) {
            value = value.substring(1);
        }
        if (value.matches("(?i)^[0-9a-f]{6}$")) {
            try {
                return Integer.parseInt(value, 16);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (value.matches("(?i)^[0-9a-f]{3}$")) {
            try {
                String expanded = "" + value.charAt(0) + value.charAt(0)
                        + value.charAt(1) + value.charAt(1)
                        + value.charAt(2) + value.charAt(2);
                return Integer.parseInt(expanded, 16);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        String[] parts = value.split(",");
        if (parts.length != 3) {
            return null;
        }
        try {
            int r = Integer.parseInt(parts[0].trim());
            int g = Integer.parseInt(parts[1].trim());
            int b = Integer.parseInt(parts[2].trim());
            if (r < 0 || r > 255 || g < 0 || g > 255 || b < 0 || b > 255) {
                return null;
            }
            return (r << 16) | (g << 8) | b;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static String formatColor(int color) {
        int safe = (color < 0 || color > 0xFFFFFF) ? 0xFFFFFF : color;
        return String.format("#%06X", safe);
    }

    public static int visibleColorOrWhite(int color) {
        if (color < 0 || color > 0xFFFFFF) {
            return COLOR_WHITE;
        }
        return 0xFF000000 | color;
    }

    public static String formatTimestamp(long millis) {
        if (millis <= 0L) {
            return "-";
        }
        return DATE_FORMATTER.format(Instant.ofEpochMilli(millis));
    }

    public static String errorTranslationKey(AllianceModels.Error error) {
        String name = error == null ? AllianceModels.Error.INVALID_INPUT.name() : error.name();
        return "lsu.alliances.error." + name.toLowerCase(Locale.ROOT);
    }

    public static boolean showResult(AllianceModels.Result result, String successKey) {
        if (result == null) {
            return false;
        }
        if (result.success()) {
            if (successKey != null && !successKey.isBlank()) {
                MessagingUtils.showTranslated(successKey);
            }
            return true;
        }
        MessagingUtils.showTranslated(errorTranslationKey(result.error()));
        return false;
    }

    public static void setControlVisible(AbstractWidget widget, boolean visible) {
        if (widget == null) {
            return;
        }
        widget.visible = visible;
        widget.active = visible;
        if (!visible) {
            widget.setFocused(false);
        }
    }

    public static void positionButtonRow(int screenWidth, List<Button> buttons, int y) {
        int spacing = 6;
        int totalWidth = 0;
        int visibleCount = 0;
        for (Button button : buttons) {
            if (button != null && button.visible) {
                totalWidth += button.getWidth();
                visibleCount++;
            }
        }
        if (visibleCount == 0) {
            return;
        }
        totalWidth += spacing * (visibleCount - 1);
        int x = (screenWidth - totalWidth) / 2;
        for (Button button : buttons) {
            if (button != null && button.visible) {
                button.setX(x);
                button.setY(y);
                x += button.getWidth() + spacing;
            }
        }
    }
}
