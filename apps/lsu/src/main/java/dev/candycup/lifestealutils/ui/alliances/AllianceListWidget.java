package dev.candycup.lifestealutils.ui.alliances;

import com.mojang.authlib.GameProfile;
import dev.candycup.lifestealutils.features.alliances.AllianceProfileCacheManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
//? if >1.21.8 {
import net.minecraft.core.ClientAsset;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.component.ResolvableProfile;
//?} else {
/*import net.minecraft.client.resources.PlayerSkin;
 *///?}

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class AllianceListWidget extends ObjectSelectionList<AllianceListWidget.RowEntry> {
    private static final int FACE_SIZE = 14;
    private static final Identifier FALLBACK_FACE_TEXTURE =
            Identifier.fromNamespaceAndPath("lifestealutils", "textures/gui/lsu/question_mark_head.png");
    private static final Map<String, FaceState> FACE_STATES = new ConcurrentHashMap<>();

    public record Row(
            String key,
            String title,
            String subtitle,
            int titleColor,
            int subtitleColor,
            boolean selectable,
            int accentColor,
            String headUuid,
            String headName,
            int indent
    ) {
        public static Row item(String key, String title, String subtitle) {
            return new Row(key, title, subtitle, 0xFFFFFFFF, 0xFFAAAAAA, true, 0, null, null, 0);
        }

        public static Row item(String key, String title, String subtitle, int accentColor) {
            return new Row(key, title, subtitle, 0xFFFFFFFF, 0xFFAAAAAA, true, accentColor, null, null, 0);
        }

        public static Row info(String title, String value) {
            return new Row("", title, value, 0xFFFFFFFF, 0xFF88CCFF, false, 0, null, null, 0);
        }

        public static Row field(String key, String title, String value) {
            return new Row(key, title, value, 0xFFFFFFFF, 0xFF88CCFF, true, 0, null, null, 0);
        }

        public static Row field(String key, String title, String value, int accentColor) {
            return new Row(key, title, value, 0xFFFFFFFF, 0xFF88CCFF, true, accentColor, null, null, 0);
        }

        public static Row message(String text) {
            return new Row("", text, "", 0xFFAAAAAA, 0xFFAAAAAA, false, 0, null, null, 0);
        }

        public static Row nested(String title, String subtitle) {
            return new Row("", title, subtitle, 0xFFFFFFFF, 0xFFAAAAAA, false, 0, null, null, 0);
        }

        public static Row nested(String title, String subtitle, int accentColor) {
            return new Row("", title, subtitle, 0xFFFFFFFF, 0xFFAAAAAA, false, accentColor, null, null, 0);
        }

        public Row withHead(String uuid) {
            return withHead(uuid, null);
        }

        public Row withHead(String uuid, String playerName) {
            String nextUuid = uuid == null || uuid.isBlank() ? null : uuid;
            String nextName = playerName == null || playerName.isBlank() ? null : playerName;
            if (nextUuid == null && nextName == null) {
                return this;
            }
            return new Row(key, title, subtitle, titleColor, subtitleColor, selectable, accentColor,
                    nextUuid, nextName, indent);
        }

        public Row withIndent(int indent) {
            return new Row(key, title, subtitle, titleColor, subtitleColor, selectable, accentColor,
                    headUuid, headName, Math.max(0, indent));
        }
    }

    private static final class FaceState {
        private volatile PlayerSkin skin;
    }

    private final Minecraft client;
    private final Font font;
    private final int rowWidth;
    private Consumer<String> onSelect = key -> {
    };
    private String selectedKey = "";

    public AllianceListWidget(Minecraft minecraft, Font font, int width, int height, int rowHeight, int rowWidth) {
        super(minecraft, width, height, 0, rowHeight);
        this.client = minecraft;
        this.font = font;
        this.rowWidth = rowWidth;
    }

    private static String normalizedHeadUuid(Row row) {
        return AllianceProfileCacheManager.normalizeUuid(row.headUuid());
    }

    private static String meaningfulHeadName(Row row, String normalizedUuid) {
        String name = row.headName();
        if (name == null) {
            return null;
        }
        name = name.trim();
        if (name.isEmpty()) {
            return null;
        }
        if (normalizedUuid != null && normalizedUuid.length() >= 8
                && name.equalsIgnoreCase(normalizedUuid.substring(0, 8))) {
            return null;
        }
        return name;
    }

    private static String faceKey(Row row) {
        String uuid = normalizedHeadUuid(row);
        String name = meaningfulHeadName(row, uuid);
        if (uuid != null && AllianceProfileCacheManager.getCachedNameByUuid(uuid) != null) {
            return "u:" + uuid;
        }
        if (name != null) {
            return "n:" + name.toLowerCase(Locale.ROOT);
        }
        if (uuid != null) {
            return "u:" + uuid;
        }
        return null;
    }

    private FaceState faceStateFor(Row row) {
        String key = faceKey(row);
        if (key == null) {
            return null;
        }
        return FACE_STATES.computeIfAbsent(key, ignored -> createFaceState(key, row));
    }

    private FaceState createFaceState(String key, Row row) {
        FaceState state = new FaceState();
        //? if >1.21.8 {
        try {
            ResolvableProfile profile;
            if (key.startsWith("u:")) {
                profile = ResolvableProfile.createUnresolved(UUID.fromString(key.substring(2)));
            } else {
                String name = meaningfulHeadName(row, normalizedHeadUuid(row));
                if (name == null) {
                    return state;
                }
                profile = ResolvableProfile.createUnresolved(name);
            }
            this.client.playerSkinRenderCache().lookup(profile).whenComplete((optional, error) -> {
                if (error != null || optional == null) {
                    return;
                }
                PlayerSkin loaded = optional
                        .map(info -> info.playerSkin())
                        .filter(skin -> skin.body() instanceof ClientAsset.DownloadedTexture)
                        .orElse(null);
                if (loaded != null) {
                    state.skin = loaded;
                }
            });
        } catch (Throwable ignored) {
        }
        //?} else {
        /*
        String normalizedUuid = normalizedHeadUuid(row);
        String name = meaningfulHeadName(row, normalizedUuid);
        boolean knownRealUuid = normalizedUuid != null
                && AllianceProfileCacheManager.getCachedNameByUuid(normalizedUuid) != null;
        CompletableFuture<String> uuidFuture;
        if (knownRealUuid) {
            uuidFuture = CompletableFuture.completedFuture(normalizedUuid);
        } else {
            String cachedByName = name == null ? null
                    : AllianceProfileCacheManager.normalizeUuid(AllianceProfileCacheManager.getCachedUuidByName(name));
            if (cachedByName != null) {
                uuidFuture = CompletableFuture.completedFuture(cachedByName);
            } else if (name != null) {
                uuidFuture = AllianceProfileCacheManager.lookupUuidByNameAsync(name)
                        .thenApply(found -> found != null ? found : normalizedUuid);
            } else {
                uuidFuture = CompletableFuture.completedFuture(normalizedUuid);
            }
        }
        try {
            uuidFuture.thenCompose(resolvedUuid -> {
                if (resolvedUuid == null) {
                    return CompletableFuture.completedFuture((PlayerSkin) null);
                }
                return CompletableFuture.supplyAsync(() -> fetchLegacyProfile(resolvedUuid))
                        .thenCompose(profile -> {
                            if (profile == null) {
                                return CompletableFuture.completedFuture((PlayerSkin) null);
                            }
                            return this.client.getSkinManager().getOrLoad(profile)
                                    .thenApply(optional -> optional
                                            .filter(skin -> skin.textureUrl() != null)
                                            .orElse(null));
                        });
            }).whenComplete((skin, error) -> {
                if (error == null && skin != null) {
                    state.skin = skin;
                }
            });
        } catch (Throwable ignored) {
        }
        *///?}
        return state;
    }

    //? if <=1.21.8 {
    /*private GameProfile fetchLegacyProfile(String uuid) {
        try {
            UUID id = UUID.fromString(uuid);
            var result = this.client.getMinecraftSessionService().fetchProfile(id, false);
            return result == null ? null : result.profile();
        } catch (Throwable ignored) {
            return null;
        }
    }
    *///?}

    private static void renderFace(GuiGraphics guiGraphics, PlayerSkin skin, int x, int y, int size) {
        if (skin != null) {
            PlayerFaceRenderer.draw(guiGraphics, skin, x, y, size);
        } else {
            PlayerFaceRenderer.draw(guiGraphics, FALLBACK_FACE_TEXTURE, x, y, size, false, false, 0xFFFFFFFF);
        }
    }

    public void setOnSelect(Consumer<String> onSelect) {
        this.onSelect = onSelect == null ? key -> {
        } : onSelect;
    }

    public String getSelectedKey() {
        return selectedKey;
    }

    public void setRows(List<Row> rows, String selectedKey) {
        clearEntries();
        setSelected(null);
        this.selectedKey = "";
        RowEntry toSelect = null;
        for (Row row : rows) {
            RowEntry entry = new RowEntry(row);
            addEntry(entry);
            if (toSelect == null && selectedKey != null && !selectedKey.isEmpty()
                    && row.selectable() && selectedKey.equals(row.key())) {
                toSelect = entry;
                this.selectedKey = selectedKey;
            }
        }
        if (toSelect != null) {
            setSelected(toSelect);
        }
    }

    public void clearSelection() {
        setSelected(null);
        selectedKey = "";
    }

    @Override
    public int getRowWidth() {
        return rowWidth;
    }

    @Override
    protected void renderListBackground(GuiGraphics guiGraphics) {
    }

    @Override
    protected void renderListSeparators(GuiGraphics guiGraphics) {
    }

    private void selectRow(RowEntry entry) {
        Row row = entry.row;
        if (!row.selectable()) {
            return;
        }
        setSelected(entry);
        selectedKey = row.key();
        onSelect.accept(row.key());
    }

    public class RowEntry extends ObjectSelectionList.Entry<RowEntry> {
        private final Row row;

        RowEntry(Row row) {
            this.row = row;
        }

        @Override
        public Component getNarration() {
            return Component.literal(row.title());
        }

        //? if >1.21.8 {
        @Override
        public void renderContent(GuiGraphics guiGraphics, int mouseX, int mouseY, boolean hovered, float partialTick) {
            int left = getContentX();
            int top = getContentY();
            int rowWidth = getContentWidth();
            if (AllianceListWidget.this.getSelected() == this) {
                guiGraphics.fill(left, top, left + rowWidth, top + getContentHeight(), 0x40FFFFFF);
            }
            renderRow(guiGraphics, left, top, rowWidth);
        }
        //?} else {
        /*@Override
        public void render(GuiGraphics guiGraphics, int index, int y, int x, int entryWidth, int entryHeight, int mouseX, int mouseY, boolean hovered, float tickDelta) {
            if (AllianceListWidget.this.getSelected() == this) {
                guiGraphics.fill(x, y, x + entryWidth, y + entryHeight, 0x40FFFFFF);
            }
            renderRow(guiGraphics, x, y, entryWidth);
        }
        *///?}

        private void renderRow(GuiGraphics guiGraphics, int left, int top, int rowWidth) {
            int indent = Math.max(0, row.indent());
            int textX = left + 8 + indent;
            boolean hasHead = (row.headUuid() != null && !row.headUuid().isBlank())
                    || (row.headName() != null && !row.headName().isBlank());
            if (hasHead) {
                int faceX = left + 4 + indent;
                int faceY = top + 7;
                FaceState faceState = faceStateFor(row);
                renderFace(guiGraphics, faceState == null ? null : faceState.skin, faceX, faceY, FACE_SIZE);
                textX = faceX + FACE_SIZE + 6;
                if (row.accentColor() != 0) {
                    guiGraphics.fill(left + rowWidth - 5, top + 4, left + rowWidth - 1, top + 24, row.accentColor());
                }
            } else if (row.accentColor() != 0) {
                guiGraphics.fill(left + 2, top + 4, left + 6, top + 24, row.accentColor());
            }
            guiGraphics.drawString(AllianceListWidget.this.font, Component.literal(row.title()), textX, top + 5, row.titleColor());
            if (row.subtitle() != null && !row.subtitle().isEmpty()) {
                guiGraphics.drawString(AllianceListWidget.this.font, Component.literal(row.subtitle()), textX, top + 16, row.subtitleColor());
            }
        }

        //? if >1.21.8 {
        @Override
        public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent mouseButtonEvent, boolean doubleClick) {
            if (mouseButtonEvent.button() != 0) {
                return false;
            }
            selectRow(this);
            return true;
        }
        //?} else {
        /*@Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button != 0) {
                return false;
            }
            selectRow(this);
            return true;
        }
        *///?}
    }
}
