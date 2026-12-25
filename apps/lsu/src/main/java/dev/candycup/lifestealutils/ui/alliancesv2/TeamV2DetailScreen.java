package dev.candycup.lifestealutils.ui.alliancesv2;

import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.BulkInviteResult;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.Result;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.Team;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.TeamPlayerInvite;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Service;
import dev.candycup.lifestealutils.features.alliances.v2.TeamInfoChatCapture;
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
//? if <26.3 {
import org.lwjgl.glfw.GLFW;
        //?} else {
/*import com.mojang.blaze3d.platform.InputConstants;
 *///?}

import java.util.ArrayList;
import java.util.List;

import static dev.candycup.lifestealutils.ui.alliancesv2.AllianceV2UiUtils.positionButtonRow;
import static dev.candycup.lifestealutils.ui.alliancesv2.AllianceV2UiUtils.setControlVisible;

public class TeamV2DetailScreen extends Screen {
    private static final int ROW_HEIGHT = 30;
    private static final int ROW_WIDTH = 460;
    private static final int OVERVIEW_RESERVED = 58;
    private static final int ROSTER_RESERVED = 64;

    private final Screen lastScreen;
    private final String teamId;
    private final int initialTabIndex;
    private final HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this);
    private final TabManager tabManager;
    private TabNavigationBar tabNavigationBar;

    private V2Tab overviewTab;
    private V2Tab rosterTab;
    private V2ListWidget overviewList;
    private V2ListWidget rosterList;

    private int activeTabIndex = 0;
    private String selectedRosterKey = "";
    private String selectedOverviewKey = "";

    private EditBox fieldEdit;
    private Button fieldActionButton;

    private EditBox invitePlayerEdit;
    private Button invitePlayerButton;
    private Button inviteAllFromTeamInfoButton;
    private boolean pendingTeamInfoInvite = false;
    private int pendingTeamInfoInviteTicks = 0;
    private Button kickMemberButton;
    private Button cancelInviteButton;
    private Button transferLeadershipButton;

    private Button disbandOrLeaveButton;
    private V2ConfirmationDialog confirmation;

    private int panelY = 0;
    private int inputY = 0;
    private long lastProfileRevision = -1L;
    private boolean tabSelectionReady = false;

    public TeamV2DetailScreen(Screen lastScreen, String teamId) {
        this(lastScreen, teamId, 0);
    }

    public TeamV2DetailScreen(Screen lastScreen, String teamId, int initialTabIndex) {
        super(Component.translatable("lsu.alliances2.detail.team.title"));
        this.lastScreen = lastScreen;
        this.teamId = teamId;
        this.initialTabIndex = Math.max(0, Math.min(1, initialTabIndex));
        this.tabManager = new TabManager(this::addRenderableWidget, this::removeWidget, this::onTabSelected, tab -> {
        });
    }

    @Override
    protected void init() {
        if (!hasTeamAccess()) {
            onClose();
            return;
        }
        AllianceV2Service.refreshKnownPlayers();
        lastProfileRevision = AllianceV2Service.getProfileRevision();

        overviewList = new V2ListWidget(this.minecraft, this.font, this.width, 200, ROW_HEIGHT, ROW_WIDTH);
        rosterList = new V2ListWidget(this.minecraft, this.font, this.width, 200, ROW_HEIGHT, ROW_WIDTH);

        overviewList.setOnSelect(key -> {
            selectedOverviewKey = key == null ? "" : key;
            syncFieldEditorFromSelection();
            updateActionButtons();
        });
        rosterList.setOnSelect(key -> {
            selectedRosterKey = key == null ? "" : key;
            updateActionButtons();
        });

        overviewTab = new V2Tab(Component.translatable("lsu.alliances2.detail.tab.overview"), overviewList, OVERVIEW_RESERVED);
        rosterTab = new V2Tab(Component.translatable("lsu.alliances2.detail.tab.roster"), rosterList, ROSTER_RESERVED);

        this.tabNavigationBar = TabNavigationBar.builder(this.tabManager, this.width)
                .addTabs(overviewTab, rosterTab)
                .build();
        addRenderableWidget(this.tabNavigationBar);

        Button doneButton = Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .width(80)
                .build();
        disbandOrLeaveButton = Button.builder(Component.translatable("lsu.alliances2.button.disband_team"), button -> handleDisbandOrLeave())
                .width(120)
                .build();
        LinearLayout footerRow = LinearLayout.horizontal().spacing(8);
        footerRow.addChild(disbandOrLeaveButton);
        footerRow.addChild(doneButton);
        this.layout.addToFooter((LayoutElement) footerRow);
        this.layout.visitWidgets(widget -> {
            widget.setTabOrderGroup(1);
            addRenderableWidget(widget);
        });

        fieldEdit = new EditBox(this.font, 0, 0, 260, 20, Component.translatable("lsu.alliances2.edit.hint"));
        fieldEdit.setMaxLength(AllianceV2Models.TEAM_NAME_MAX_LENGTH);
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

        invitePlayerEdit = new EditBox(this.font, 0, 0, 150, 20, Component.translatable("lsu.alliances2.invite.player_hint"));
        invitePlayerEdit.setMaxLength(36);
        invitePlayerEdit.setHint(Component.translatable("lsu.alliances2.invite.player_hint"));
        addRenderableWidget(invitePlayerEdit);
        invitePlayerButton = Button.builder(Component.translatable("lsu.alliances2.button.invite_player"), button -> invitePlayer())
                .width(100)
                .build();
        addRenderableWidget(invitePlayerButton);
        inviteAllFromTeamInfoButton = Button.builder(Component.translatable("lsu.alliances2.button.invite_all_team_info"), button -> inviteAllFromTeamInfo())
                .width(135)
                .build();
        addRenderableWidget(inviteAllFromTeamInfoButton);

        kickMemberButton = Button.builder(Component.translatable("lsu.alliances2.button.kick_member"), button -> kickSelectedMember())
                .width(90)
                .build();
        addRenderableWidget(kickMemberButton);
        cancelInviteButton = Button.builder(Component.translatable("lsu.alliances2.button.cancel_invite"), button -> cancelSelectedInvite())
                .width(100)
                .build();
        addRenderableWidget(cancelInviteButton);
        transferLeadershipButton = Button.builder(Component.translatable("lsu.alliances2.button.transfer_leadership"), button -> transferLeadershipToSelected())
                .width(140)
                .build();
        addRenderableWidget(transferLeadershipButton);

        fieldEdit.setResponder(value -> updateInputStates());
        invitePlayerEdit.setResponder(value -> updateInputStates());
        confirmation = new V2ConfirmationDialog(this, button -> addRenderableWidget(button));

        refreshAllLists();
        activeTabIndex = initialTabIndex;
        this.tabNavigationBar.selectTab(initialTabIndex, false);
        repositionElements();
        tabSelectionReady = true;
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

        if (invitePlayerEdit != null && invitePlayerButton != null && inviteAllFromTeamInfoButton != null) {
            int spacing = 6;
            int totalWidth = invitePlayerEdit.getWidth() + spacing + invitePlayerButton.getWidth()
                    + spacing + inviteAllFromTeamInfoButton.getWidth();
            int x = (this.width - totalWidth) / 2;
            invitePlayerEdit.setX(x);
            invitePlayerEdit.setY(inputY);
            x += invitePlayerEdit.getWidth() + spacing;
            invitePlayerButton.setX(x);
            invitePlayerButton.setY(inputY);
            x += invitePlayerButton.getWidth() + spacing;
            inviteAllFromTeamInfoButton.setX(x);
            inviteAllFromTeamInfoButton.setY(inputY);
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
            if (event.key() ==
                    //? if <26.3 {
                        GLFW.GLFW_KEY_ESCAPE
                    //?} else {
                    /*InputConstants.KEY_ESCAPE
                    *///?}
            ) {
                confirmation.cancel();
            } else if (event.key() ==
                    //? if <26.3 {
                    GLFW.GLFW_KEY_ENTER
                //?} else {
                /*InputConstants.KEY_RETURN
                 *///?}
            ) {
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
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                confirmation.cancel();
            } else if (keyCode == GLFW.GLFW_KEY_ENTER
                    || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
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
    public void tick() {
        super.tick();
        if (!hasTeamAccess()) {
            onClose();
            return;
        }
        AllianceV2Service.refreshKnownPlayers();
        long revision = AllianceV2Service.getProfileRevision();
        if (revision != lastProfileRevision) {
            refreshAllLists();
            lastProfileRevision = AllianceV2Service.getProfileRevision();
        }
        if (!pendingTeamInfoInvite) {
            return;
        }
        if (TeamInfoChatCapture.isRequestComplete()) {
            pendingTeamInfoInvite = false;
            finishTeamInfoInvite();
            return;
        }
        if (--pendingTeamInfoInviteTicks <= 0) {
            pendingTeamInfoInvite = false;
            TeamInfoChatCapture.cancelRequest();
            if (TeamInfoChatCapture.getLastMemberNames().isEmpty()) {
                MessagingUtils.showTranslated("lsu.alliances2.error.team_info_failed");
            } else {
                finishTeamInfoInvite();
            }
        }
    }

    @Override
    public void added() {
        super.added();
        if (overviewList != null) {
            refreshAllLists();
        }
        AllianceV2Service.requestRefresh();
    }

    @Override
    public void onClose() {
        if (confirmation != null) {
            confirmation.cancel();
        }
        if (pendingTeamInfoInvite) {
            pendingTeamInfoInvite = false;
            TeamInfoChatCapture.cancelRequest();
        }
        this.minecraft.setScreen(this.lastScreen);
    }

    private Team team() {
        return AllianceV2Service.findTeamById(teamId);
    }

    private boolean hasTeamAccess() {
        if (team() == null) {
            return false;
        }
        String actor = AllianceV2Service.getActingPlayerUuid();
        return AllianceV2Service.isTeamLeader(teamId, actor) || AllianceV2Service.isTeamMember(teamId, actor);
    }

    private void onTabSelected(net.minecraft.client.gui.components.tabs.Tab tab) {
        if (tab == rosterTab) {
            activeTabIndex = 1;
        } else {
            activeTabIndex = 0;
            syncFieldEditorFromSelection();
        }
        refreshAllLists();
        if (tabSelectionReady) {
            AllianceV2Service.requestRefresh();
        }
    }

    private String overviewFieldTitle(String key) {
        String translationKey;
        switch (key == null ? "" : key) {
            case "team_name" -> translationKey = "lsu.alliances2.field.team_name";
            case "id" -> translationKey = "lsu.alliances2.field.id";
            case "leader" -> translationKey = "lsu.alliances2.field.leader";
            case "members_count" -> translationKey = "lsu.alliances2.field.members_count";
            case "pending_invites_count" -> translationKey = "lsu.alliances2.field.pending_invites_count";
            case "created" -> translationKey = "lsu.alliances2.field.created";
            case "alliances_count" -> translationKey = "lsu.alliances2.field.alliances_count";
            default -> translationKey = "lsu.alliances2.field.team_name";
        }
        return Component.translatable(translationKey).getString();
    }

    private String overviewFieldValue(String key) {
        Team team = team();
        if (team == null || key == null) {
            return "";
        }
        return switch (key) {
            case "team_name" -> team.name == null ? "" : team.name;
            case "id" -> team.id == null ? "" : team.id;
            case "leader" -> AllianceV2Service.playerName(team.leaderUuid);
            case "members_count" -> String.valueOf(AllianceV2Service.teamMemberCount(team.id));
            case "pending_invites_count" -> String.valueOf(team.pendingPlayerInvites.size());
            case "created" -> AllianceV2UiUtils.formatTimestamp(team.createdAt);
            case "alliances_count" -> String.valueOf(AllianceV2Service.listAlliancesForTeam(team.id).size());
            default -> "";
        };
    }

    private boolean isEditableOverviewField(String key) {
        Team team = team();
        if (team == null || key == null) {
            return false;
        }
        return "team_name".equals(key) && team.leaderUuid.equals(AllianceV2Service.getActingPlayerUuid());
    }

    private boolean isOverviewFieldInputValid(String key, String rawValue) {
        if (!"team_name".equals(key)) {
            return false;
        }
        String value = rawValue == null ? "" : rawValue;
        return AllianceV2Service.validateTeamName(value, teamId) == AllianceV2Models.Error.NONE;
    }

    private void syncFieldEditorFromSelection() {
        if (fieldEdit == null) {
            return;
        }
        if (selectedOverviewKey == null || selectedOverviewKey.isBlank()) {
            fieldEdit.setValue("");
            return;
        }
        fieldEdit.setMaxLength(AllianceV2Models.TEAM_NAME_MAX_LENGTH);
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
        refreshRosterList();
        updateActionButtons();
    }

    private void refreshOverviewList() {
        if (overviewList == null) {
            return;
        }
        Team team = team();
        if (team == null) {
            return;
        }
        ArrayList<V2ListWidget.Row> rows = new ArrayList<>();
        rows.add(V2ListWidget.Row.field("team_name",
                Component.translatable("lsu.alliances2.field.team_name").getString(),
                overviewFieldValue("team_name")));
        rows.add(V2ListWidget.Row.field("id",
                Component.translatable("lsu.alliances2.field.id").getString(),
                overviewFieldValue("id")));
        rows.add(V2ListWidget.Row.field("leader",
                Component.translatable("lsu.alliances2.field.leader").getString(),
                overviewFieldValue("leader"))
                .withHead(team.leaderUuid, AllianceV2Service.playerName(team.leaderUuid)));
        rows.add(V2ListWidget.Row.field("members_count",
                Component.translatable("lsu.alliances2.field.members_count").getString(),
                overviewFieldValue("members_count")));
        rows.add(V2ListWidget.Row.field("pending_invites_count",
                Component.translatable("lsu.alliances2.field.pending_invites_count").getString(),
                overviewFieldValue("pending_invites_count")));
        rows.add(V2ListWidget.Row.field("created",
                Component.translatable("lsu.alliances2.field.created").getString(),
                overviewFieldValue("created")));
        rows.add(V2ListWidget.Row.field("alliances_count",
                Component.translatable("lsu.alliances2.field.alliances_count").getString(),
                overviewFieldValue("alliances_count")));
        overviewList.setRows(rows, selectedOverviewKey);
        selectedOverviewKey = overviewList.getSelectedKey();
    }

    private void refreshRosterList() {
        if (rosterList == null) {
            return;
        }
        Team team = team();
        if (team == null) {
            return;
        }
        ArrayList<V2ListWidget.Row> rows = new ArrayList<>();
        for (String uuid : team.memberUuids) {
            boolean isLeader = uuid.equals(team.leaderUuid);
            String title = AllianceV2Service.playerName(uuid);
            String subtitle = Component.translatable(isLeader
                    ? "lsu.alliances2.detail.member_leader_subtitle"
                    : "lsu.alliances2.detail.member_subtitle").getString();
            rows.add(V2ListWidget.Row.item("member:" + uuid, title, subtitle).withHead(uuid, title));
        }
        for (TeamPlayerInvite invite : team.pendingPlayerInvites) {
            String subtitle = Component.translatable("lsu.alliances2.detail.pending_invite_subtitle",
                    Component.translatable("lsu.alliances2.detail.member_subtitle")).getString();
            String playerName = AllianceV2Service.playerName(invite.playerUuid);
            rows.add(V2ListWidget.Row.item("invite:" + invite.playerUuid,
                    playerName, subtitle, AllianceV2UiUtils.COLOR_WARNING)
                    .withHead(invite.playerUuid, playerName));
        }
        if (rows.isEmpty()) {
            rows.add(V2ListWidget.Row.message(Component.translatable("lsu.alliances2.detail.roster.empty").getString()));
        }
        rosterList.setRows(rows, selectedRosterKey);
        selectedRosterKey = rosterList.getSelectedKey();
    }

    private void updateActionButtons() {
        Team team = team();
        if (team == null) {
            return;
        }
        String actor = AllianceV2Service.getActingPlayerUuid();
        boolean leader = team.leaderUuid.equals(actor);
        boolean member = team.memberUuids.contains(actor);

        boolean rosterActive = activeTabIndex == 1;

        setControlVisible(invitePlayerEdit, rosterActive && leader);
        setControlVisible(invitePlayerButton, rosterActive && leader);
        setControlVisible(inviteAllFromTeamInfoButton, rosterActive && leader);
        setControlVisible(kickMemberButton, false);
        setControlVisible(cancelInviteButton, false);
        setControlVisible(transferLeadershipButton, false);

        if (rosterActive && leader && selectedRosterKey != null && !selectedRosterKey.isBlank()) {
            if (selectedRosterKey.startsWith("member:")) {
                String uuid = selectedRosterKey.substring("member:".length());
                boolean isMember = team.memberUuids.contains(uuid);
                boolean isSelf = uuid.equals(team.leaderUuid);
                setControlVisible(kickMemberButton, isMember && !isSelf);
                setControlVisible(transferLeadershipButton, isMember && !isSelf);
            } else if (selectedRosterKey.startsWith("invite:")) {
                String uuid = selectedRosterKey.substring("invite:".length());
                boolean hasInvite = AllianceV2Service.findTeamPlayerInvite(team.id, uuid) != null;
                setControlVisible(cancelInviteButton, hasInvite);
            }
        }

        positionButtonRow(this.width, List.of(kickMemberButton, cancelInviteButton, transferLeadershipButton), panelY);

        boolean showDisband = leader;
        boolean showLeave = !leader && member;
        setControlVisible(disbandOrLeaveButton, showDisband || showLeave);
        if (disbandOrLeaveButton != null) {
            disbandOrLeaveButton.setMessage(Component.translatable(showDisband
                    ? "lsu.alliances2.button.disband_team"
                    : "lsu.alliances2.button.leave_team"));
        }
        updateInputStates();
    }

    private void updateInputStates() {
        boolean rosterActive = activeTabIndex == 1;
        if (invitePlayerButton != null && invitePlayerEdit != null) {
            invitePlayerButton.active = rosterActive && invitePlayerButton.visible
                    && AllianceV2Service.isValidPlayerInput(invitePlayerEdit.getValue());
        }
        if (inviteAllFromTeamInfoButton != null) {
            inviteAllFromTeamInfoButton.active = rosterActive && inviteAllFromTeamInfoButton.visible
                    && !pendingTeamInfoInvite;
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
        if (!"team_name".equals(selectedOverviewKey)) {
            return;
        }
        Result result = AllianceV2Service.renameTeam(teamId, fieldEdit == null ? "" : fieldEdit.getValue());
        if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.team_renamed")) {
            refreshAllLists();
            syncFieldEditorFromSelection();
        }
    }

    private void invitePlayer() {
        Result result = AllianceV2Service.invitePlayerToTeam(teamId, invitePlayerEdit == null ? "" : invitePlayerEdit.getValue());
        if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.invite_sent")) {
            if (invitePlayerEdit != null) {
                invitePlayerEdit.setValue("");
            }
            refreshAllLists();
        }
    }

    private void inviteAllFromTeamInfo() {
        if (pendingTeamInfoInvite) {
            return;
        }
        if (this.minecraft == null || this.minecraft.player == null || this.minecraft.player.connection == null) {
            MessagingUtils.showTranslated("lsu.alliances2.error.team_info_failed");
            return;
        }
        TeamInfoChatCapture.beginRequest();
        pendingTeamInfoInvite = true;
        pendingTeamInfoInviteTicks = 120;
        updateActionButtons();
        this.minecraft.player.connection.sendCommand("team info");
    }

    private void finishTeamInfoInvite() {
        List<String> names = TeamInfoChatCapture.getLastMemberNames();
        if (names.isEmpty()) {
            MessagingUtils.showTranslated("lsu.alliances2.error.team_info_failed");
            return;
        }
        BulkInviteResult result = AllianceV2Service.invitePlayersToTeam(teamId, names);
        if (!result.success()) {
            MessagingUtils.showTranslated(AllianceV2UiUtils.errorTranslationKey(result.error()));
            return;
        }
        MessagingUtils.showTranslated("lsu.alliances2.success.team_info_invites_sent",
                MessagingUtils.arg(result.invited()),
                MessagingUtils.arg(result.skipped()));
        refreshAllLists();
    }

    private void kickSelectedMember() {
        if (selectedRosterKey == null || !selectedRosterKey.startsWith("member:")) {
            return;
        }
        String uuid = selectedRosterKey.substring("member:".length());
        String playerName = AllianceV2Service.playerName(uuid);
        confirmation.request(Component.translatable("lsu.alliances2.confirm.kick_member", playerName), () -> {
            Result result = AllianceV2Service.kickTeamMember(teamId, uuid);
            if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.team_member_kicked")) {
                selectedRosterKey = "";
                refreshAllLists();
            }
        });
    }

    private void cancelSelectedInvite() {
        if (selectedRosterKey == null || !selectedRosterKey.startsWith("invite:")) {
            return;
        }
        String uuid = selectedRosterKey.substring("invite:".length());
        Result result = AllianceV2Service.cancelTeamInvite(teamId, uuid);
        if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.invite_cancelled")) {
            selectedRosterKey = "";
            refreshAllLists();
        }
    }

    private void transferLeadershipToSelected() {
        if (selectedRosterKey == null || !selectedRosterKey.startsWith("member:")) {
            return;
        }
        String uuid = selectedRosterKey.substring("member:".length());
        Team team = team();
        String teamName = team == null || team.name == null || team.name.isBlank() ? teamId : team.name;
        String playerName = AllianceV2Service.playerName(uuid);
        confirmation.request(Component.translatable("lsu.alliances2.confirm.transfer_leadership", teamName, playerName), () -> {
            Result result = AllianceV2Service.transferTeamLeadership(teamId, uuid);
            if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.team_leadership_transferred")) {
                selectedRosterKey = "";
                refreshAllLists();
            }
        });
    }

    private void handleDisbandOrLeave() {
        Team team = team();
        if (team == null) {
            return;
        }
        String actor = AllianceV2Service.getActingPlayerUuid();
        String teamName = team.name == null || team.name.isBlank() ? teamId : team.name;
        if (team.leaderUuid.equals(actor)) {
            confirmation.request(Component.translatable("lsu.alliances2.confirm.disband_team", teamName), () -> {
                Result result = AllianceV2Service.disbandTeam(teamId);
                if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.team_disbanded")) {
                    onClose();
                }
            });
            return;
        }
        confirmation.request(Component.translatable("lsu.alliances2.confirm.leave_team", teamName), () -> {
            Result result = AllianceV2Service.leaveTeam(teamId);
            if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.team_left")) {
                onClose();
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
            int tabBottom = TeamV2DetailScreen.this.tabNavigationBar.getRectangle().bottom();
            int contentBottom = TeamV2DetailScreen.this.height - TeamV2DetailScreen.this.layout.getFooterHeight() - reservedBottom;
            int listHeight = Math.max(40, contentBottom - tabBottom);
            this.list.updateSizeAndPosition(TeamV2DetailScreen.this.width, listHeight, tabBottom);
            super.doLayout(screenRectangle);
        }
    }
}
