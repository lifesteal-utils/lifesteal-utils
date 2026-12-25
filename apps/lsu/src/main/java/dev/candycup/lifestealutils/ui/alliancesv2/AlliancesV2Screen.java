package dev.candycup.lifestealutils.ui.alliancesv2;

import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.Alliance;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.Result;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.Team;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Service;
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

import static dev.candycup.lifestealutils.ui.alliancesv2.AllianceV2UiUtils.setControlVisible;

public class AlliancesV2Screen extends Screen {
    private static final int ROW_HEIGHT = 30;
    private static final int ROW_WIDTH = 440;
    private static final int ALLIANCES_RESERVED = 38;
    private static final int TEAMS_RESERVED = 38;
    private static final int INVITES_RESERVED = 34;

    private final Screen lastScreen;
    private final HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this);
    private final TabManager tabManager;
    private TabNavigationBar tabNavigationBar;

    private V2Tab alliancesTab;
    private V2Tab teamsTab;
    private V2Tab invitesTab;
    private V2ListWidget alliancesList;
    private V2ListWidget teamsList;
    private V2ListWidget invitesList;

    private EditBox teamNameEdit;
    private Button createTeamButton;
    private EditBox allianceNameEdit;
    private Button createAllianceButton;
    private Button acceptInviteButton;
    private Button denyInviteButton;

    private int activeTabIndex = 0;
    private String selectedInviteKey = "";
    private long lastProfileRevision = -1L;
    private boolean tabSelectionReady = false;

    public AlliancesV2Screen(Screen lastScreen) {
        super(Component.translatable("lsu.alliances2.screen.title"));
        this.lastScreen = lastScreen;
        this.tabManager = new TabManager(this::addRenderableWidget, this::removeWidget, this::onTabSelected, tab -> {
        });
    }

    @Override
    protected void init() {
        AllianceV2Service.refreshKnownPlayers();
        lastProfileRevision = AllianceV2Service.getProfileRevision();

        alliancesList = new V2ListWidget(this.minecraft, this.font, this.width, 200, ROW_HEIGHT, ROW_WIDTH);
        teamsList = new V2ListWidget(this.minecraft, this.font, this.width, 200, ROW_HEIGHT, ROW_WIDTH);
        invitesList = new V2ListWidget(this.minecraft, this.font, this.width, 200, ROW_HEIGHT, ROW_WIDTH);

        alliancesList.setOnSelect(key -> {
            if (!key.isEmpty() && AllianceV2Service.findAllianceById(key) != null) {
                this.minecraft.setScreen(new AllianceV2DetailScreen(this, key));
            }
        });
        teamsList.setOnSelect(key -> {
            if (!key.isEmpty() && AllianceV2Service.findTeamById(key) != null) {
                this.minecraft.setScreen(new TeamV2DetailScreen(this, key));
            }
        });
        invitesList.setOnSelect(key -> {
            selectedInviteKey = key == null ? "" : key;
            updateActionButtons();
        });

        alliancesTab = new V2Tab(Component.translatable("lsu.alliances2.tab.alliances"), alliancesList, ALLIANCES_RESERVED);
        teamsTab = new V2Tab(Component.translatable("lsu.alliances2.tab.teams"), teamsList, TEAMS_RESERVED);
        invitesTab = new V2Tab(Component.translatable("lsu.alliances2.tab.invites"), invitesList, INVITES_RESERVED);

        this.tabNavigationBar = TabNavigationBar.builder(this.tabManager, this.width)
                .addTabs(alliancesTab, teamsTab, invitesTab)
                .build();
        addRenderableWidget(this.tabNavigationBar);

        Button doneButton = Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .width(80)
                .build();
        LinearLayout footerRow = LinearLayout.horizontal().spacing(8);
        footerRow.addChild(doneButton);
        this.layout.addToFooter((LayoutElement) footerRow);
        this.layout.visitWidgets(widget -> {
            widget.setTabOrderGroup(1);
            addRenderableWidget(widget);
        });

        teamNameEdit = new EditBox(this.font, 0, 0, 200, 20, Component.translatable("lsu.alliances2.create.team_name"));
        teamNameEdit.setMaxLength(AllianceV2Models.TEAM_NAME_MAX_LENGTH);
        teamNameEdit.setHint(Component.translatable("lsu.alliances2.create.team_name"));
        addRenderableWidget(teamNameEdit);
        createTeamButton = Button.builder(Component.translatable("lsu.alliances2.button.create_team"), button -> createTeam())
                .width(110)
                .build();
        addRenderableWidget(createTeamButton);

        allianceNameEdit = new EditBox(this.font, 0, 0, 220, 20, Component.translatable("lsu.alliances2.create.alliance_name"));
        allianceNameEdit.setMaxLength(AllianceV2Models.ALLIANCE_NAME_MAX_LENGTH);
        allianceNameEdit.setHint(Component.translatable("lsu.alliances2.create.alliance_name"));
        addRenderableWidget(allianceNameEdit);

        createAllianceButton = Button.builder(Component.translatable("lsu.alliances2.button.create_alliance"), button -> createAlliance())
                .width(120)
                .build();
        addRenderableWidget(createAllianceButton);

        acceptInviteButton = Button.builder(Component.translatable("lsu.alliances2.button.accept"), button -> handleSelectedInvite(true))
                .width(90)
                .build();
        addRenderableWidget(acceptInviteButton);
        denyInviteButton = Button.builder(Component.translatable("lsu.alliances2.button.deny"), button -> handleSelectedInvite(false))
                .width(90)
                .build();
        addRenderableWidget(denyInviteButton);

        teamNameEdit.setResponder(value -> updateInputStates());
        allianceNameEdit.setResponder(value -> updateInputStates());

        this.tabNavigationBar.selectTab(0, false);
        refreshAllLists();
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
        int contentTop = tabBottom;
        ScreenRectangle tabArea = new ScreenRectangle(0, contentTop, this.width, this.height - this.layout.getFooterHeight() - contentTop);
        this.tabManager.setTabArea(tabArea);
        this.layout.setHeaderHeight(contentTop);
        this.layout.arrangeElements();

        int panelY = this.height - this.layout.getFooterHeight() - 28;
        if (teamNameEdit != null && createTeamButton != null) {
            int totalWidth = teamNameEdit.getWidth() + 6 + createTeamButton.getWidth();
            int startX = (this.width - totalWidth) / 2;
            teamNameEdit.setX(startX);
            teamNameEdit.setY(panelY);
            createTeamButton.setX(startX + teamNameEdit.getWidth() + 6);
            createTeamButton.setY(panelY);
        }
        if (allianceNameEdit != null && createAllianceButton != null) {
            int totalWidth = allianceNameEdit.getWidth() + 6 + createAllianceButton.getWidth();
            int startX = (this.width - totalWidth) / 2;
            allianceNameEdit.setX(startX);
            allianceNameEdit.setY(panelY);
            createAllianceButton.setX(startX + allianceNameEdit.getWidth() + 6);
            createAllianceButton.setY(panelY);
        }
        if (acceptInviteButton != null && denyInviteButton != null) {
            int spacing = 6;
            int totalWidth = acceptInviteButton.getWidth() + spacing + denyInviteButton.getWidth();
            int startX = (this.width - totalWidth) / 2;
            acceptInviteButton.setX(startX);
            acceptInviteButton.setY(panelY);
            denyInviteButton.setX(startX + acceptInviteButton.getWidth() + spacing);
            denyInviteButton.setY(panelY);
        }

        updateActionButtons();
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        guiGraphics.blit(RenderPipelines.GUI_TEXTURED, Screen.FOOTER_SEPARATOR, 0, this.height - this.layout.getFooterHeight(), 0.0F, 0.0F, this.width, 2, 32, 2);
    }

    @Override
    protected void renderMenuBackground(GuiGraphics guiGraphics) {
        guiGraphics.blit(RenderPipelines.GUI_TEXTURED, CreateWorldScreen.TAB_HEADER_BACKGROUND, 0, 0, 0.0F, 0.0F, this.width, this.layout.getHeaderHeight(), 16, 16);
        renderMenuBackground(guiGraphics, 0, this.layout.getHeaderHeight(), this.width, this.height);
    }

    @Override
    public void added() {
        super.added();
        if (alliancesList != null) {
            refreshAllLists();
        }
        AllianceV2Service.requestRefresh();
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
        this.minecraft.setScreen(this.lastScreen);
    }

    private void onTabSelected(net.minecraft.client.gui.components.tabs.Tab tab) {
        if (tab == teamsTab) {
            activeTabIndex = 1;
        } else if (tab == invitesTab) {
            activeTabIndex = 2;
        } else {
            activeTabIndex = 0;
        }
        refreshActiveList();
        updateActionButtons();
        if (tabSelectionReady) {
            AllianceV2Service.requestRefresh();
        }
    }

    private void refreshAllLists() {
        refreshAlliancesList();
        refreshTeamsList();
        refreshInvitesList();
        updateActionButtons();
    }

    private void refreshActiveList() {
        if (activeTabIndex == 0) {
            refreshAlliancesList();
        } else if (activeTabIndex == 1) {
            refreshTeamsList();
        } else {
            refreshInvitesList();
        }
    }

    private void refreshAlliancesList() {
        if (alliancesList == null) {
            return;
        }
        ArrayList<V2ListWidget.Row> rows = new ArrayList<>();
        for (Alliance alliance : AllianceV2Service.listAlliancesForPlayer(AllianceV2Service.getActingPlayerUuid())) {
            String owner = AllianceV2Service.playerName(alliance.ownerUuid);
            String subtitle = Component.translatable("lsu.alliances2.summary.alliance", owner,
                    AllianceV2Service.allianceUniquePlayerCount(alliance.id)).getString();
            rows.add(V2ListWidget.Row.item(alliance.id, alliance.name, subtitle,
                    AllianceV2UiUtils.visibleColorOrWhite(alliance.color)));
        }
        if (rows.isEmpty()) {
            rows.add(V2ListWidget.Row.message(Component.translatable("lsu.alliances2.alliances.empty").getString()));
        }
        alliancesList.setRows(rows, "");
    }

    private void refreshTeamsList() {
        if (teamsList == null) {
            return;
        }
        ArrayList<V2ListWidget.Row> rows = new ArrayList<>();
        for (Team team : AllianceV2Service.listTeamsForPlayer(AllianceV2Service.getActingPlayerUuid())) {
            String leader = AllianceV2Service.playerName(team.leaderUuid);
            String subtitle = Component.translatable("lsu.alliances2.summary.team", leader,
                    AllianceV2Service.teamMemberCount(team.id)).getString();
            rows.add(V2ListWidget.Row.item(team.id, team.name, subtitle).withHead(team.leaderUuid, leader));
        }
        if (rows.isEmpty()) {
            rows.add(V2ListWidget.Row.message(Component.translatable("lsu.alliances2.teams.empty").getString()));
        }
        teamsList.setRows(rows, "");
    }

    private void refreshInvitesList() {
        if (invitesList == null) {
            return;
        }
        String actor = AllianceV2Service.getActingPlayerUuid();
        ArrayList<V2ListWidget.Row> rows = new ArrayList<>();

        for (Team team : AllianceV2Service.listTeamsInvitingPlayer(actor)) {
            String title = Component.translatable("lsu.alliances2.invite.team_title", team.name).getString();
            String subtitle = Component.translatable("lsu.alliances2.invite.team_subtitle",
                    AllianceV2Service.playerName(team.leaderUuid)).getString();
            rows.add(V2ListWidget.Row.item("team:" + team.id, title, subtitle)
                    .withHead(team.leaderUuid, AllianceV2Service.playerName(team.leaderUuid)));
        }

        for (Team team : AllianceV2Service.listTeamsLedBy(actor)) {
            for (Alliance alliance : AllianceV2Service.listAlliancesInvitingTeam(team.id)) {
                String title = Component.translatable("lsu.alliances2.invite.alliance_title", alliance.name).getString();
                String subtitle = Component.translatable("lsu.alliances2.invite.alliance_team_subtitle", team.name,
                        AllianceV2Service.playerName(alliance.ownerUuid)).getString();
                rows.add(V2ListWidget.Row.item("alliance_team:" + alliance.id + ":" + team.id, title, subtitle,
                        AllianceV2UiUtils.visibleColorOrWhite(alliance.color))
                        .withHead(team.leaderUuid, AllianceV2Service.playerName(team.leaderUuid)));
            }
        }

        for (Alliance alliance : AllianceV2Service.listAlliancesInvitingPlayer(actor)) {
            String title = Component.translatable("lsu.alliances2.invite.alliance_title", alliance.name).getString();
            String subtitle = Component.translatable("lsu.alliances2.invite.alliance_player_subtitle",
                    AllianceV2Service.playerName(alliance.ownerUuid)).getString();
            rows.add(V2ListWidget.Row.item("alliance_player:" + alliance.id, title, subtitle,
                    AllianceV2UiUtils.visibleColorOrWhite(alliance.color))
                    .withHead(actor, AllianceV2Service.playerName(actor)));
        }

        if (rows.isEmpty()) {
            rows.add(V2ListWidget.Row.message(Component.translatable("lsu.alliances2.invites.empty").getString()));
        }
        invitesList.setRows(rows, selectedInviteKey);
        selectedInviteKey = invitesList.getSelectedKey();
    }

    private void updateActionButtons() {
        boolean showAllianceCreate = activeTabIndex == 0;
        boolean showTeamCreate = activeTabIndex == 1;
        boolean showInviteActions = activeTabIndex == 2;

        setControlVisible(allianceNameEdit, showAllianceCreate);
        setControlVisible(createAllianceButton, showAllianceCreate);
        setControlVisible(teamNameEdit, showTeamCreate);
        setControlVisible(createTeamButton, showTeamCreate);

        setControlVisible(acceptInviteButton, showInviteActions);
        setControlVisible(denyInviteButton, showInviteActions);
        boolean hasInvite = showInviteActions && selectedInviteKey != null && !selectedInviteKey.isBlank();
        if (acceptInviteButton != null) {
            acceptInviteButton.active = hasInvite;
        }
        if (denyInviteButton != null) {
            denyInviteButton.active = hasInvite;
        }
        updateInputStates();
    }

    private void updateInputStates() {
        if (createTeamButton != null && teamNameEdit != null) {
            createTeamButton.active = activeTabIndex == 1 && teamNameEdit.visible
                    && AllianceV2Service.validateTeamName(teamNameEdit.getValue(), null) == AllianceV2Models.Error.NONE;
        }
        if (createAllianceButton != null && allianceNameEdit != null) {
            createAllianceButton.active = activeTabIndex == 0 && allianceNameEdit.visible
                    && AllianceV2Service.validateAllianceName(allianceNameEdit.getValue(), null) == AllianceV2Models.Error.NONE;
        }
    }

    private void createTeam() {
        Result result = AllianceV2Service.createTeam(teamNameEdit == null ? "" : teamNameEdit.getValue());
        if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.team_created")) {
            teamNameEdit.setValue("");
            refreshAllLists();
        }
    }

    private void createAlliance() {
        String name = allianceNameEdit == null ? "" : allianceNameEdit.getValue();
        Result result = AllianceV2Service.createAlliance(name);
        if (AllianceV2UiUtils.showResult(result, "lsu.alliances2.success.alliance_created")) {
            allianceNameEdit.setValue("");
            refreshAllLists();
        }
    }

    private void handleSelectedInvite(boolean accept) {
        String key = selectedInviteKey;
        if (key == null || key.isBlank()) {
            return;
        }
        Result result;
        String successKey;
        if (key.startsWith("team:")) {
            String teamId = key.substring("team:".length());
            result = accept ? AllianceV2Service.acceptTeamInvite(teamId) : AllianceV2Service.denyTeamInvite(teamId);
            successKey = accept ? "lsu.alliances2.success.invite_accepted" : "lsu.alliances2.success.invite_denied";
        } else if (key.startsWith("alliance_team:")) {
            String rest = key.substring("alliance_team:".length());
            int split = rest.indexOf(':');
            if (split <= 0 || split >= rest.length() - 1) {
                return;
            }
            String allianceId = rest.substring(0, split);
            String teamId = rest.substring(split + 1);
            result = accept
                    ? AllianceV2Service.acceptAllianceTeamInvite(allianceId, teamId)
                    : AllianceV2Service.denyAllianceTeamInvite(allianceId, teamId);
            successKey = accept ? "lsu.alliances2.success.invite_accepted" : "lsu.alliances2.success.invite_denied";
        } else if (key.startsWith("alliance_player:")) {
            String allianceId = key.substring("alliance_player:".length());
            result = accept
                    ? AllianceV2Service.acceptAlliancePlayerInvite(allianceId)
                    : AllianceV2Service.denyAlliancePlayerInvite(allianceId);
            successKey = accept ? "lsu.alliances2.success.invite_accepted" : "lsu.alliances2.success.invite_denied";
        } else {
            return;
        }
        AllianceV2UiUtils.showResult(result, successKey);
        selectedInviteKey = "";
        refreshAllLists();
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
            int contentTop = AlliancesV2Screen.this.tabNavigationBar.getRectangle().bottom();
            int contentBottom = AlliancesV2Screen.this.height - AlliancesV2Screen.this.layout.getFooterHeight() - reservedBottom;
            int listHeight = Math.max(40, contentBottom - contentTop);
            this.list.updateSizeAndPosition(AlliancesV2Screen.this.width, listHeight, contentTop);
            super.doLayout(screenRectangle);
        }
    }
}
