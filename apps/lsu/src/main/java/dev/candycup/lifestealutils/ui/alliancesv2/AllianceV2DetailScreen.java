package dev.candycup.lifestealutils.ui.alliancesv2;

import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.Alliance;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.AlliancePlayerInvite;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.AllianceTeamInvite;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.Result;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.Team;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.TeamPlayerInvite;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Service;
import dev.candycup.lifestealutils.interapi.MessagingUtils;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.tabs.GridLayoutTab;
import net.minecraft.client.gui.components.tabs.TabManager;
import net.minecraft.client.gui.components.tabs.TabNavigationBar;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static dev.candycup.lifestealutils.ui.alliancesv2.AllianceV2UiUtils.positionButtonRow;
import static dev.candycup.lifestealutils.ui.alliancesv2.AllianceV2UiUtils.setControlVisible;

public class AllianceV2DetailScreen extends Screen {
    private static final int ROW_HEIGHT = 30;
    private static final int ROW_WIDTH = 460;
    private static final int OVERVIEW_RESERVED = 58;
    private static final int ACTION_TABS_RESERVED = 88;

    private final Screen lastScreen;
    private final String allianceId;
    private final HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this);
    private final TabManager tabManager;
    private TabNavigationBar tabNavigationBar;

    private V2Tab overviewTab;
    private V2Tab membersTab;
    private V2ListWidget overviewList;
    private V2ListWidget membersList;

    private int activeTabIndex = 0;
    private String selectedOverviewKey = "";
    private String selectedMemberKey = "";
    private final Set<String> expandedTeamIds = new HashSet<>();

    private EditBox fieldEdit;
    private Button fieldActionButton;

    private EditBox inviteTeamEdit;
    private Button inviteTeamButton;
    private Button removeTeamButton;
    private Button cancelTeamInviteButton;
    private Button acceptTeamInviteButton;
    private Button denyTeamInviteButton;
    private Button withdrawTeamButton;

    private EditBox invitePlayerEdit;
    private Button invitePlayerButton;
    private Button removePlayerButton;
    private Button cancelPlayerInviteButton;
    private Button acceptPlayerInviteButton;
    private Button denyPlayerInviteButton;

    private Button deleteOrLeaveButton;
    private V2ConfirmationDialog confirmation;

    private int panelY = 0;
    private int inputY = 0;
    private int teamInputY = 0;
    private long lastProfileRevision = -1L;

    public AllianceV2DetailScreen(Screen lastScreen, String allianceId) {
        super(Component.translatable("lsu.alliances2.detail.alliance.title"));
        this.lastScreen = lastScreen;
        this.allianceId = allianceId;
        this.tabManager = new TabManager(this::addRenderableWidget, this::removeWidget, this::onTabSelected, tab -> {
        });
    }

    @Override
    protected void init() {
        if (alliance() == null) {
            onClose();
            return;
        }
        AllianceV2Service.refreshKnownPlayers();
        lastProfileRevision = AllianceV2Service.getProfileRevision();

        overviewList = new V2ListWidget(this.minecraft, this.font, this.width, 200, ROW_HEIGHT, ROW_WIDTH);
        membersList = new V2ListWidget(this.minecraft, this.font, this.width, 200, ROW_HEIGHT, ROW_WIDTH);

        overviewList.setOnSelect(key -> {
            selectedOverviewKey = key == null ? "" : key;
            syncFieldEditorFromSelection();
            updateActionButtons();
        });
        membersList.setOnSelect(key -> {
            String next = key == null ? "" : key;
            selectedMemberKey = next;
            if (next.startsWith("team:")) {
                String teamId = next.substring("team:".length());
                if (!expandedTeamIds.remove(teamId)) {
                    expandedTeamIds.add(teamId);
                }
                refreshMembersList();
            }
            updateActionButtons();
        });

        overviewTab = new V2Tab(Component.translatable("lsu.alliances2.detail.tab.overview"), overviewList, OVERVIEW_RESERVED);
        membersTab = new V2Tab(Component.translatable("lsu.alliances2.detail.tab.teams_players"), membersList, ACTION_TABS_RESERVED);

        this.tabNavigationBar = TabNavigationBar.builder(this.tabManager, this.width)
                .addTabs(overviewTab, membersTab)
                .build();
        addRenderableWidget(this.tabNavigationBar);

        Button doneButton = Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .width(80)
                .build();
        deleteOrLeaveButton = Button.builder(Component.translatable("lsu.alliances2.button.delete_alliance"), button -> handleDeleteOrLeave())
                .width(130)
                .build();
        LinearLayout footerRow = LinearLayout.horizontal().spacing(8);
        footerRow.addChild(deleteOrLeaveButton);
        footerRow.addChild(doneButton);
        this.layout.addToFooter((LayoutElement) footerRow);
        this.layout.visitWidgets(widget -> {
            widget.setTabOrderGroup(1);
            addRenderableWidget(widget);
        });

        fieldEdit = new EditBox(this.font, 0, 0, 260, 20, Component.translatable("lsu.alliances2.edit.hint"));
        fieldEdit.setMaxLength(AllianceV2Models.ALLIANCE_DESCRIPTION_MAX_LENGTH);
        fieldEdit.setHint(Component.translatable("lsu.alliances2.edit.hint"));
        fieldEdit.visible = false;
        fieldEdit.active = false;
        addRenderableWidget(fieldEdit);
        fieldActionButton = Button.builder(Component.translatable("lsu.alliances2.button.apply"), button -> handleFieldAction())
                .width(70)
                .build();
        fieldActionButton.visible = false;
        fieldActionButton.active = false;
        addRenderableWidget(fieldActionButton);

        inviteTeamEdit = new EditBox(this.font, 0, 0, 180, 20, Component.translatable("lsu.alliances2.invite.team_hint"));
        inviteTeamEdit.setMaxLength(AllianceV2Models.TEAM_NAME_MAX_LENGTH);
        inviteTeamEdit.setHint(Component.translatable("lsu.alliances2.invite.team_hint"));
        addRenderableWidget(inviteTeamEdit);
        inviteTeamEdit.setResponder(value -> updateInputStates());
        inviteTeamButton = Button.builder(Component.translatable("lsu.alliances2.button.invite_team"), button -> inviteTeam())
                .width(100)
                .build();
        addRenderableWidget(inviteTeamButton);

        removeTeamButton = Button.builder(Component.translatable("lsu.alliances2.button.remove_team"), button -> removeSelectedTeam())
                .width(110)
                .build();
        addRenderableWidget(removeTeamButton);
        cancelTeamInviteButton = Button.builder(Component.translatable("lsu.alliances2.button.cancel_invite"), button -> cancelSelectedTeamInvite())
                .width(100)
                .build();
        addRenderableWidget(cancelTeamInviteButton);
        acceptTeamInviteButton = Button.builder(Component.translatable("lsu.alliances2.button.accept"), button -> acceptSelectedTeamInvite())
                .width(80)
                .build();
        addRenderableWidget(acceptTeamInviteButton);
        denyTeamInviteButton = Button.builder(Component.translatable("lsu.alliances2.button.deny"), button -> denySelectedTeamInvite())
                .width(80)
                .build();
        addRenderableWidget(denyTeamInviteButton);
        withdrawTeamButton = Button.builder(Component.translatable("lsu.alliances2.button.withdraw_team"), button -> withdrawSelectedTeam())
                .width(110)
                .build();
        addRenderableWidget(withdrawTeamButton);

        invitePlayerEdit = new EditBox(this.font, 0, 0, 150, 20, Component.translatable("lsu.alliances2.invite.player_hint"));
        invitePlayerEdit.setMaxLength(36);
        invitePlayerEdit.setHint(Component.translatable("lsu.alliances2.invite.player_hint"));
        addRenderableWidget(invitePlayerEdit);
        invitePlayerEdit.setResponder(value -> updateInputStates());
        invitePlayerButton = Button.builder(Component.translatable("lsu.alliances2.button.invite_player"), button -> invitePlayer())
                .width(100)
                .build();
        addRenderableWidget(invitePlayerButton);

        removePlayerButton = Button.builder(Component.translatable("lsu.alliances2.button.remove_player"), button -> removeSelectedPlayer())
                .width(120)
                .build();
        addRenderableWidget(removePlayerButton);
        cancelPlayerInviteButton = Button.builder(Component.translatable("lsu.alliances2.button.cancel_invite"), button -> cancelSelectedPlayerInvite())
                .width(100)
                .build();
        addRenderableWidget(cancelPlayerInviteButton);
        acceptPlayerInviteButton = Button.builder(Component.translatable("lsu.alliances2.button.accept"), button -> acceptSelectedPlayerInvite())
                .width(80)
                .build();
        addRenderableWidget(acceptPlayerInviteButton);
        denyPlayerInviteButton = Button.builder(Component.translatable("lsu.alliances2.button.deny"), button -> denySelectedPlayerInvite())
                .width(80)
                .build();
        addRenderableWidget(denyPlayerInviteButton);

        fieldEdit.setResponder(value -> updateInputStates());
        confirmation = new V2ConfirmationDialog(this, button -> addRenderableWidget(button));

        refreshAllLists();
        this.tabNavigationBar.selectTab(0, false);
        repositionElements();
    }

    @Override
    protected void repositionElements() {
        if (this.tabNavigationBar == null) {
            return;
        }
        //? if >=26.2 {
        /*this.tabNavigationBar.arrangeElements(this.width);
         *///?} else {
        this.tabNavigationBar.setWidth(this.width);
        this.tabNavigationBar.arrangeElements();
        //?}
        int tabBottom = this.tabNavigationBar.getRectangle().bottom();
        ScreenRectangle tabArea = new ScreenRectangle(0, tabBottom, this.width, this.height - this.layout.getFooterHeight() - tabBottom);
        this.tabManager.setTabArea(tabArea);
        this.layout.setHeaderHeight(tabBottom);
        this.layout.arrangeElements();

        panelY = this.height - this.layout.getFooterHeight() - 28;
        inputY = panelY - 26;
        teamInputY = inputY - 24;

        if (inviteTeamEdit != null && inviteTeamButton != null) {
            int totalWidth = inviteTeamEdit.getWidth() + 6 + inviteTeamButton.getWidth();
            int startX = (this.width - totalWidth) / 2;
            inviteTeamEdit.setX(startX);
            inviteTeamEdit.setY(teamInputY);
            inviteTeamButton.setX(startX + inviteTeamEdit.getWidth() + 6);
            inviteTeamButton.setY(teamInputY);
        }
        if (invitePlayerEdit != null && invitePlayerButton != null) {
            int spacing = 6;
            int totalWidth = invitePlayerEdit.getWidth() + spacing + invitePlayerButton.getWidth();
            int x = (this.width - totalWidth) / 2;
            invitePlayerEdit.setX(x);
            invitePlayerEdit.setY(inputY);
            invitePlayerButton.setX(x + invitePlayerEdit.getWidth() + spacing);
            invitePlayerButton.setY(inputY);
        }

        if (confirmation != null) {
            confirmation.reposition();
        }
        updateActionButtons();
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(guiGraphics, mouseX, mouseY, partialTick);
        if (confirmation != null) {
            confirmation.renderBackdrop(guiGraphics);
        }
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        if (fieldEdit != null && fieldEdit.visible && selectedOverviewKey != null && !selectedOverviewKey.isBlank()) {
            Component title = Component.translatable("lsu.alliances2.edit.title", overviewFieldTitle(selectedOverviewKey));
            int titleX = (this.width - this.font.width(title)) / 2;
            guiGraphics.drawString(this.font, title, titleX, fieldEdit.getY() - 11, 0xFFDDDDDD);
        }
        if (confirmation != null) {
            confirmation.renderMessage(guiGraphics, this.font);
        }
        guiGraphics.blit(RenderPipelines.GUI_TEXTURED, Screen.FOOTER_SEPARATOR, 0, this.height - this.layout.getFooterHeight(), 0.0F, 0.0F, this.width, 2, 32, 2);
    }

    //? if >1.21.8 {
    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (confirmation != null && confirmation.isActive()) {
            double mouseX = event.x();
            double mouseY = event.y();
            if (confirmation.isOverConfirm(mouseX, mouseY)) {
                confirmation.confirm();
            } else if (confirmation.isOverCancel(mouseX, mouseY)) {
                confirmation.cancel();
            }
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }
    //?} else {
    /*@Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (confirmation != null && confirmation.isActive()) {
            if (confirmation.isOverConfirm(mouseX, mouseY)) {
                confirmation.confirm();
            } else if (confirmation.isOverCancel(mouseX, mouseY)) {
                confirmation.cancel();
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
    *///?}

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (confirmation != null && confirmation.isActive()) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    //? if >1.21.8 {
    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (confirmation != null && confirmation.isActive()) {
            if (event.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
                confirmation.cancel();
            } else if (event.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER
                    || event.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
                confirmation.confirm();
            }
            return true;
        }
        return super.keyPressed(event);
    }
    //?} else {
    /*@Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (confirmation != null && confirmation.isActive()) {
            if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
                confirmation.cancel();
            } else if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER
                    || keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
                confirmation.confirm();
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
    *///?}

    @Override
    protected void renderMenuBackground(GuiGraphics guiGraphics) {
        guiGraphics.blit(RenderPipelines.GUI_TEXTURED, CreateWorldScreen.TAB_HEADER_BACKGROUND, 0, 0, 0.0F, 0.0F, this.width, this.layout.getHeaderHeight(), 16, 16);
        renderMenuBackground(guiGraphics, 0, this.layout.getHeaderHeight(), this.width, this.height);
    }

    @Override
    public void added() {
        super.added();
        if (overviewList != null) {
            refreshAllLists();
        }
    }

    @Override
    public void tick() {
        super.tick();
        AllianceV2Service.refreshKnownPlayers();
        long revision = AllianceV2Service.getProfileRevision();
        if (revision != lastProfileRevision) {
            refreshAllLists();
            lastProfileRevision = AllianceV2Service.getProfileRevision();
        }
    }

    @Override
    public void onClose() {
        if (confirmation != null) {
            confirmation.cancel();
        }
        this.minecraft.setScreen(this.lastScreen);
    }

    private Alliance alliance() {
        return AllianceV2Service.findAllianceById(allianceId);
    }

    private void onTabSelected(net.minecraft.client.gui.components.tabs.Tab tab) {
        if (tab == membersTab) {
            activeTabIndex = 1;
        } else {
            activeTabIndex = 0;
            syncFieldEditorFromSelection();
        }
        refreshAllLists();
    }

    private String overviewFieldTitle(String key) {
        String translationKey;
        switch (key == null ? "" : key) {
            case "name" -> translationKey = "lsu.alliances2.field.name";
            case "id" -> translationKey = "lsu.alliances2.field.id";
            case "description" -> translationKey = "lsu.alliances2.field.description";
            case "color" -> translationKey = "lsu.alliances2.field.color";
            case "owner" -> translationKey = "lsu.alliances2.field.owner";
            case "created" -> translationKey = "lsu.alliances2.field.created";
            case "teams_count" -> translationKey = "lsu.alliances2.field.teams_count";
            case "individual_count" -> translationKey = "lsu.alliances2.field.individual_count";
            case "unique_players_count" -> translationKey = "lsu.alliances2.field.unique_players_count";
            default -> translationKey = "lsu.alliances2.field.name";
        }
        return Component.translatable(translationKey).getString();
    }

    private String overviewFieldValue(String key) {
        Alliance alliance = alliance();
        if (alliance == null || key == null) {
            return "";
        }
        return switch (key) {
            case "name" -> alliance.name == null ? "" : alliance.name;
            case "id" -> alliance.id == null ? "" : alliance.id;
            case "description" -> alliance.description == null ? "" : alliance.description;
            case "color" -> AllianceV2UiUtils.formatColor(alliance.color);
            case "owner" -> AllianceV2Service.playerName(alliance.ownerUuid);
            case "created" -> AllianceV2UiUtils.formatTimestamp(alliance.createdAt);
            case "teams_count" -> String.valueOf(alliance.memberTeamIds.size());
            case "individual_count" -> String.valueOf(AllianceV2Service.allianceIndividualMemberCount(alliance.id));
            case "unique_players_count" -> String.valueOf(AllianceV2Service.allianceUniquePlayerCount(alliance.id));
            default -> "";
        };
    }

    private boolean isEditableOverviewField(String key) {
        Alliance alliance = alliance();
        if (alliance == null || key == null) {
            return false;
        }
        if (!alliance.ownerUuid.equals(AllianceV2Service.getActingPlayerUuid())) {
            return false;
        }
        return "name".equals(key) || "description".equals(key) || "color".equals(key);
    }

    private boolean isOverviewFieldInputValid(String key, String rawValue) {
        String value = rawValue == null ? "" : rawValue;
        return switch (key == null ? "" : key) {
            case "name" -> AllianceV2Service.validateAllianceName(value, allianceId) == AllianceV2Models.Error.NONE;
            case "description" -> AllianceV2Service.validateAllianceDescription(value) == AllianceV2Models.Error.NONE;
            case "color" -> AllianceV2UiUtils.parseColor(value) != null;
            default -> false;
        };
    }

    private int overviewFieldMaxLength(String key) {
        return switch (key == null ? "" : key) {
            case "name" -> AllianceV2Models.ALLIANCE_NAME_MAX_LENGTH;
            case "color" -> 7;
            default -> AllianceV2Models.ALLIANCE_DESCRIPTION_MAX_LENGTH;
        };
    }

    private void syncFieldEditorFromSelection() {
        if (fieldEdit == null) {
            return;
        }
        if (selectedOverviewKey == null || selectedOverviewKey.isBlank()) {
            fieldEdit.setValue("");
            return;
        }
        fieldEdit.setMaxLength(overviewFieldMaxLength(selectedOverviewKey));
        fieldEdit.setValue(overviewFieldValue(selectedOverviewKey));
    }

    private void positionFieldControls() {
        if (fieldEdit == null || fieldActionButton == null) {
            return;
        }
        boolean editable = isEditableOverviewField(selectedOverviewKey);
        if (editable) {
            int spacing = 6;
            int totalWidth = fieldEdit.getWidth() + spacing + fieldActionButton.getWidth();
            int startX = (this.width - totalWidth) / 2;
            fieldEdit.setX(startX);
            fieldEdit.setY(panelY);
            fieldActionButton.setX(startX + fieldEdit.getWidth() + spacing);
            fieldActionButton.setY(panelY);
        } else {
            fieldActionButton.setX((this.width - fieldActionButton.getWidth()) / 2);
            fieldActionButton.setY(panelY);
        }
    }

    private void refreshAllLists() {
        refreshOverviewList();
        refreshMembersList();
        updateActionButtons();
    }

    private void refreshOverviewList() {
        if (overviewList == null) {
            return;
        }
        Alliance alliance = alliance();
        if (alliance == null) {
            return;
        }
        ArrayList<V2ListWidget.Row> rows = new ArrayList<>();
        rows.add(V2ListWidget.Row.field("name",
                Component.translatable("lsu.alliances2.field.name").getString(),
                overviewFieldValue("name")));
        rows.add(V2ListWidget.Row.field("id",
                Component.translatable("lsu.alliances2.field.id").getString(),
                overviewFieldValue("id")));
        String descriptionValue = overviewFieldValue("description");
        rows.add(V2ListWidget.Row.field("description",
                Component.translatable("lsu.alliances2.field.description").getString(),
                descriptionValue.isBlank() ? "-" : descriptionValue));
        rows.add(V2ListWidget.Row.field("color",
                Component.translatable("lsu.alliances2.field.color").getString(),
                overviewFieldValue("color"), AllianceV2UiUtils.visibleColorOrWhite(alliance.color)));
        rows.add(V2ListWidget.Row.field("owner",
                Component.translatable("lsu.alliances2.field.owner").getString(),
                overviewFieldValue("owner"))
                .withHead(alliance.ownerUuid, AllianceV2Service.playerName(alliance.ownerUuid)));
        rows.add(V2ListWidget.Row.field("created",
                Component.translatable("lsu.alliances2.field.created").getString(),
                overviewFieldValue("created")));
        rows.add(V2ListWidget.Row.field("teams_count",
                Component.translatable("lsu.alliances2.field.teams_count").getString(),
                overviewFieldValue("teams_count")));
        rows.add(V2ListWidget.Row.field("individual_count",
                Component.translatable("lsu.alliances2.field.individual_count").getString(),
                overviewFieldValue("individual_count")));
        rows.add(V2ListWidget.Row.field("unique_players_count",
                Component.translatable("lsu.alliances2.field.unique_players_count").getString(),
                overviewFieldValue("unique_players_count")));
        overviewList.setRows(rows, selectedOverviewKey);
        selectedOverviewKey = overviewList.getSelectedKey();
    }

    private void refreshMembersList() {
        if (membersList == null) {
            return;
        }
        Alliance alliance = alliance();
        if (alliance == null) {
            return;
        }
        expandedTeamIds.retainAll(alliance.memberTeamIds);
        ArrayList<V2ListWidget.Row> rows = new ArrayList<>();

        for (String teamId : alliance.memberTeamIds) {
            Team team = AllianceV2Service.findTeamById(teamId);
            if (team == null) {
                continue;
            }
            boolean expanded = expandedTeamIds.contains(team.id);
            String title = (expanded ? "\u25BC " : "\u25B6 ") + team.name;
            String leaderName = AllianceV2Service.playerName(team.leaderUuid);
            String subtitle = Component.translatable("lsu.alliances2.detail.team_member_subtitle",
                    AllianceV2Service.teamMemberCount(team.id)).getString();
            rows.add(V2ListWidget.Row.item("team:" + team.id, title, subtitle)
                    .withHead(team.leaderUuid, leaderName));
            if (expanded) {
                for (String memberUuid : team.memberUuids) {
                    String memberName = AllianceV2Service.playerName(memberUuid);
                    String role = memberUuid.equals(team.leaderUuid)
                            ? Component.translatable("lsu.alliances2.detail.member_leader_subtitle").getString()
                            : Component.translatable("lsu.alliances2.detail.member_subtitle").getString();
                    rows.add(V2ListWidget.Row.nested(memberName, role)
                            .withHead(memberUuid, memberName)
                            .withIndent(18));
                }
                for (TeamPlayerInvite invite : team.pendingPlayerInvites) {
                    String inviteeName = AllianceV2Service.playerName(invite.playerUuid);
                    String inviteSubtitle = Component.translatable("lsu.alliances2.detail.pending_invite_subtitle",
                            Component.translatable("lsu.alliances2.detail.member_subtitle")).getString();
                    rows.add(V2ListWidget.Row.nested(inviteeName, inviteSubtitle, AllianceV2UiUtils.COLOR_WARNING)
                            .withHead(invite.playerUuid, inviteeName)
                            .withIndent(18));
                }
            }
        }

        for (String uuid : alliance.individualMemberUuids) {
            String subtitle = uuid.equals(alliance.ownerUuid)
                    ? Component.translatable("lsu.alliances2.detail.player_owner_subtitle").getString()
                    : Component.translatable("lsu.alliances2.detail.player_member_subtitle").getString();
            String playerName = AllianceV2Service.playerName(uuid);
            rows.add(V2ListWidget.Row.item("player:" + uuid, playerName, subtitle).withHead(uuid, playerName));
        }

        for (AllianceTeamInvite invite : alliance.pendingTeamInvites) {
            Team team = AllianceV2Service.findTeamById(invite.teamId);
            if (team == null) {
                continue;
            }
            String subtitle = Component.translatable("lsu.alliances2.detail.team_invite_subtitle").getString();
            rows.add(V2ListWidget.Row.item("team_invite:" + team.id, team.name, subtitle, AllianceV2UiUtils.COLOR_WARNING)
                    .withHead(team.leaderUuid, AllianceV2Service.playerName(team.leaderUuid)));
        }

        for (AlliancePlayerInvite invite : alliance.pendingPlayerInvites) {
            String subtitle = Component.translatable("lsu.alliances2.detail.pending_invite_subtitle",
                    Component.translatable("lsu.alliances2.detail.player_member_subtitle")).getString();
            String playerName = AllianceV2Service.playerName(invite.playerUuid);
            rows.add(V2ListWidget.Row.item("player_invite:" + invite.playerUuid,
                    playerName, subtitle, AllianceV2UiUtils.COLOR_WARNING)
                    .withHead(invite.playerUuid, playerName));
        }

        if (rows.isEmpty()) {
            rows.add(V2ListWidget.Row.message(Component.translatable("lsu.alliances2.detail.members.empty").getString()));
        }
        membersList.setRows(rows, selectedMemberKey);
        selectedMemberKey = membersList.getSelectedKey();
    }

    private void updateActionButtons() {
        Alliance alliance = alliance();
        if (alliance == null) {
            return;
        }
        String actor = AllianceV2Service.getActingPlayerUuid();
        boolean owner = alliance.ownerUuid.equals(actor);

        boolean membersActive = activeTabIndex == 1;

        setControlVisible(inviteTeamEdit, membersActive && owner);
        setControlVisible(inviteTeamButton, membersActive && owner);
        setControlVisible(removeTeamButton, false);
        setControlVisible(cancelTeamInviteButton, false);
        setControlVisible(acceptTeamInviteButton, false);
        setControlVisible(denyTeamInviteButton, false);
        setControlVisible(withdrawTeamButton, false);

        setControlVisible(invitePlayerEdit, membersActive && owner);
        setControlVisible(invitePlayerButton, membersActive && owner);
        setControlVisible(removePlayerButton, false);
        setControlVisible(cancelPlayerInviteButton, false);
        setControlVisible(acceptPlayerInviteButton, false);
        setControlVisible(denyPlayerInviteButton, false);

        if (membersActive && selectedMemberKey != null && !selectedMemberKey.isBlank()) {
            if (selectedMemberKey.startsWith("team:")) {
                String teamId = selectedMemberId("team:");
                boolean isMember = alliance.memberTeamIds.contains(teamId);
                setControlVisible(removeTeamButton, owner && isMember);
                setControlVisible(withdrawTeamButton, !owner && isMember && AllianceV2Service.isTeamLeader(teamId, actor));
            } else if (selectedMemberKey.startsWith("team_invite:")) {
                String teamId = selectedMemberId("team_invite:");
                boolean hasInvite = AllianceV2Service.findAllianceTeamInvite(alliance.id, teamId) != null;
                setControlVisible(cancelTeamInviteButton, owner && hasInvite);
                boolean canRespond = !owner && hasInvite && AllianceV2Service.isTeamLeader(teamId, actor);
                setControlVisible(acceptTeamInviteButton, canRespond);
                setControlVisible(denyTeamInviteButton, canRespond);
            } else if (selectedMemberKey.startsWith("player:")) {
                String uuid = selectedMemberId("player:");
                boolean isMember = alliance.individualMemberUuids.contains(uuid);
                boolean isOwner = uuid.equals(alliance.ownerUuid);
                setControlVisible(removePlayerButton, owner && isMember && !isOwner);
            } else if (selectedMemberKey.startsWith("player_invite:")) {
                String uuid = selectedMemberId("player_invite:");
                boolean hasInvite = AllianceV2Service.findAlliancePlayerInvite(alliance.id, uuid) != null;
                setControlVisible(cancelPlayerInviteButton, owner && hasInvite);
                boolean canRespond = !owner && hasInvite && actor.equals(uuid);
                setControlVisible(acceptPlayerInviteButton, canRespond);
                setControlVisible(denyPlayerInviteButton, canRespond);
            }
        }

        positionButtonRow(this.width, List.of(removeTeamButton, cancelTeamInviteButton,
                acceptTeamInviteButton, denyTeamInviteButton, withdrawTeamButton,
                removePlayerButton, cancelPlayerInviteButton, acceptPlayerInviteButton, denyPlayerInviteButton), panelY);

        boolean isIndividualMember = alliance.individualMemberUuids.contains(actor);
        boolean showDelete = owner;
        boolean showLeave = !owner && isIndividualMember;
        setControlVisible(deleteOrLeaveButton, showDelete || showLeave);
        if (deleteOrLeaveButton != null) {
            deleteOrLeaveButton.setMessage(Component.translatable(showDelete
                    ? "lsu.alliances2.button.delete_alliance"
                    : "lsu.alliances2.button.leave_alliance"));
        }
        updateInputStates();
    }

    private void updateInputStates() {
        boolean membersActive = activeTabIndex == 1;
        if (inviteTeamButton != null && inviteTeamEdit != null) {
            inviteTeamButton.active = membersActive && inviteTeamButton.visible
                    && isTeamInviteInputValid(inviteTeamEdit.getValue());
        }
        if (invitePlayerButton != null && invitePlayerEdit != null) {
            invitePlayerButton.active = membersActive && invitePlayerButton.visible
                    && AllianceV2Service.isValidPlayerInput(invitePlayerEdit.getValue());
        }
        if (fieldEdit != null && fieldActionButton != null) {
            boolean visible = activeTabIndex == 0 && selectedOverviewKey != null && !selectedOverviewKey.isBlank();
            boolean editable = visible && isEditableOverviewField(selectedOverviewKey);
            setControlVisible(fieldEdit, visible && editable);
            setControlVisible(fieldActionButton, visible);
            if (visible) {
                fieldActionButton.setMessage(Component.translatable(editable
                        ? "lsu.alliances2.button.apply"
                        : "lsu.alliances2.button.copy"));
                fieldActionButton.active = editable
                        ? isOverviewFieldInputValid(selectedOverviewKey, fieldEdit.getValue())
                        : true;
            }
            positionFieldControls();
        }
    }

    private boolean isTeamInviteInputValid(String rawValue) {
        if (rawValue == null) {
            return false;
        }
        String trimmed = rawValue.trim();
        return !trimmed.isBlank() && trimmed.length() <= AllianceV2Models.TEAM_NAME_MAX_LENGTH;
    }

    private void handleFieldAction() {
        if (selectedOverviewKey == null || selectedOverviewKey.isBlank()) {
            return;
        }
        if (!isEditableOverviewField(selectedOverviewKey)) {
            String value = overviewFieldValue(selectedOverviewKey);
            if (this.minecraft != null && this.minecraft.keyboardHandler != null) {
                this.minecraft.keyboardHandler.setClipboard(value == null ? "" : value);
                MessagingUtils.showTranslated("lsu.alliances2.success.copied");
            }
            return;
        }
        Alliance alliance = alliance();
        if (alliance == null) {
            return;
        }
        String value = fieldEdit == null || fieldEdit.getValue() == null ? "" : fieldEdit.getValue();
        Result result;
        switch (selectedOverviewKey) {
            case "name" -> result = AllianceV2Service.updateAllianceInfo(allianceId, value, alliance.description, alliance.color);
            case "description" -> result = AllianceV2Service.updateAllianceInfo(allianceId, alliance.name, value, alliance.color);
            case "color" -> {
                Integer color = AllianceV2UiUtils.parseColor(value);
                if (color == null) {
                    MessagingUtils.showTranslated("lsu.alliances2.error.invalid_color");
                    return;
                }
                result = AllianceV2Service.updateAllianceInfo(allianceId, alliance.name, alliance.description, color);
            }
            default -> {
                return;
            }
        }
        if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.alliance_updated")) {
            refreshAllLists();
            syncFieldEditorFromSelection();
        }
    }

    private void inviteTeam() {
        Result result = AllianceV2Service.inviteTeamToAlliance(allianceId, inviteTeamEdit == null ? "" : inviteTeamEdit.getValue());
        if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.invite_sent")) {
            if (inviteTeamEdit != null) {
                inviteTeamEdit.setValue("");
            }
            refreshAllLists();
        }
    }

    private String selectedMemberId(String prefix) {
        if (selectedMemberKey == null || !selectedMemberKey.startsWith(prefix)) {
            return "";
        }
        return selectedMemberKey.substring(prefix.length());
    }

    private void removeSelectedTeam() {
        String teamId = selectedMemberId("team:");
        if (teamId.isEmpty()) {
            return;
        }
        Team team = AllianceV2Service.findTeamById(teamId);
        String teamName = team == null ? teamId : team.name;
        confirmation.request(Component.translatable("lsu.alliances2.confirm.remove_team", teamName), () -> {
            Result result = AllianceV2Service.removeTeamFromAlliance(allianceId, teamId);
            if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.alliance_team_removed")) {
                selectedMemberKey = "";
                refreshAllLists();
            }
        });
    }

    private void cancelSelectedTeamInvite() {
        String teamId = selectedMemberId("team_invite:");
        if (teamId.isEmpty()) {
            return;
        }
        Result result = AllianceV2Service.cancelAllianceTeamInvite(allianceId, teamId);
        if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.invite_cancelled")) {
            selectedMemberKey = "";
            refreshAllLists();
        }
    }

    private void acceptSelectedTeamInvite() {
        String teamId = selectedMemberId("team_invite:");
        if (teamId.isEmpty()) {
            return;
        }
        Result result = AllianceV2Service.acceptAllianceTeamInvite(allianceId, teamId);
        if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.invite_accepted")) {
            selectedMemberKey = "";
            refreshAllLists();
        }
    }

    private void denySelectedTeamInvite() {
        String teamId = selectedMemberId("team_invite:");
        if (teamId.isEmpty()) {
            return;
        }
        Result result = AllianceV2Service.denyAllianceTeamInvite(allianceId, teamId);
        if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.invite_denied")) {
            selectedMemberKey = "";
            refreshAllLists();
        }
    }

    private void withdrawSelectedTeam() {
        String teamId = selectedMemberId("team:");
        if (teamId.isEmpty()) {
            return;
        }
        Team team = AllianceV2Service.findTeamById(teamId);
        String teamName = team == null ? teamId : team.name;
        confirmation.request(Component.translatable("lsu.alliances2.confirm.withdraw_team", teamName), () -> {
            Result result = AllianceV2Service.leaveAllianceAsTeam(allianceId, teamId);
            if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.alliance_team_left")) {
                selectedMemberKey = "";
                refreshAllLists();
            }
        });
    }

    private void invitePlayer() {
        Result result = AllianceV2Service.invitePlayerToAlliance(allianceId, invitePlayerEdit == null ? "" : invitePlayerEdit.getValue());
        if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.invite_sent")) {
            if (invitePlayerEdit != null) {
                invitePlayerEdit.setValue("");
            }
            refreshAllLists();
        }
    }

    private void removeSelectedPlayer() {
        String uuid = selectedMemberId("player:");
        if (uuid.isEmpty()) {
            return;
        }
        String playerName = AllianceV2Service.playerName(uuid);
        confirmation.request(Component.translatable("lsu.alliances2.confirm.remove_player", playerName), () -> {
            Result result = AllianceV2Service.removeIndividualMember(allianceId, uuid);
            if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.alliance_player_removed")) {
                selectedMemberKey = "";
                refreshAllLists();
            }
        });
    }

    private void cancelSelectedPlayerInvite() {
        String uuid = selectedMemberId("player_invite:");
        if (uuid.isEmpty()) {
            return;
        }
        Result result = AllianceV2Service.cancelAlliancePlayerInvite(allianceId, uuid);
        if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.invite_cancelled")) {
            selectedMemberKey = "";
            refreshAllLists();
        }
    }

    private void acceptSelectedPlayerInvite() {
        if (selectedMemberId("player_invite:").isEmpty()) {
            return;
        }
        Result result = AllianceV2Service.acceptAlliancePlayerInvite(allianceId);
        if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.invite_accepted")) {
            selectedMemberKey = "";
            refreshAllLists();
        }
    }

    private void denySelectedPlayerInvite() {
        String uuid = selectedMemberId("player_invite:");
        if (uuid.isEmpty()) {
            return;
        }
        Result result = AllianceV2Service.denyAlliancePlayerInvite(allianceId);
        if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.invite_denied")) {
            selectedMemberKey = "";
            refreshAllLists();
        }
    }

    private void handleDeleteOrLeave() {
        Alliance alliance = alliance();
        if (alliance == null) {
            return;
        }
        String actor = AllianceV2Service.getActingPlayerUuid();
        String allianceName = alliance.name == null || alliance.name.isBlank() ? allianceId : alliance.name;
        if (alliance.ownerUuid.equals(actor)) {
            confirmation.request(Component.translatable("lsu.alliances2.confirm.delete_alliance", allianceName), () -> {
                Result result = AllianceV2Service.deleteAlliance(allianceId);
                if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.alliance_deleted")) {
                    this.minecraft.setScreen(this.lastScreen);
                }
            });
            return;
        }
        confirmation.request(Component.translatable("lsu.alliances2.confirm.leave_alliance", allianceName), () -> {
            Result result = AllianceV2Service.leaveAllianceAsPlayer(allianceId);
            if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.alliance_left")) {
                refreshAllLists();
            }
        });
    }

    private class V2Tab extends GridLayoutTab {
        private final V2ListWidget list;
        private final int reservedBottom;

        public V2Tab(Component title, V2ListWidget list, int reservedBottom) {
            super(title);
            this.layout.addChild((LayoutElement) list, 1, 1);
            this.list = list;
            this.reservedBottom = reservedBottom;
        }

        @Override
        public void doLayout(ScreenRectangle screenRectangle) {
            int tabBottom = AllianceV2DetailScreen.this.tabNavigationBar.getRectangle().bottom();
            int contentBottom = AllianceV2DetailScreen.this.height - AllianceV2DetailScreen.this.layout.getFooterHeight() - reservedBottom;
            int listHeight = Math.max(40, contentBottom - tabBottom);
            this.list.updateSizeAndPosition(AllianceV2DetailScreen.this.width, listHeight, tabBottom);
            super.doLayout(screenRectangle);
        }
    }
}
