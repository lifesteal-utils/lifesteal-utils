package dev.candycup.lifestealutils.ui.alliances;

import dev.candycup.lifestealutils.features.alliances.AllianceModels;
import dev.candycup.lifestealutils.features.alliances.AllianceModels.Alliance;
import dev.candycup.lifestealutils.features.alliances.AllianceModels.Result;
import dev.candycup.lifestealutils.features.alliances.AllianceModels.Team;
import dev.candycup.lifestealutils.features.alliances.AllianceService;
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

import static dev.candycup.lifestealutils.ui.alliances.AllianceUiUtils.setControlVisible;

public class AlliancesScreen extends Screen {
    private static final int ROW_HEIGHT = 30;
    private static final int ROW_WIDTH = 440;
    private static final int ALLIANCES_RESERVED = 38;
    private static final int TEAMS_RESERVED = 38;
    private static final int INVITES_RESERVED = 34;

    private final Screen lastScreen;
    private final HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this);
    private final TabManager tabManager;
    private TabNavigationBar tabNavigationBar;

    private DetailTab alliancesTab;
    private DetailTab teamsTab;
    private DetailTab invitesTab;
    private AllianceListWidget alliancesList;
    private AllianceListWidget teamsList;
    private AllianceListWidget invitesList;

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

    public AlliancesScreen(Screen lastScreen) {
        super(Component.translatable("lsu.alliances.screen.title"));
        this.lastScreen = lastScreen;
        this.tabManager = new TabManager(this::addRenderableWidget, this::removeWidget, this::onTabSelected, tab -> {
        });
    }

    @Override
    protected void init() {
        AllianceService.refreshKnownPlayers();
        lastProfileRevision = AllianceService.getProfileRevision();

        alliancesList = new AllianceListWidget(this.minecraft, this.font, this.width, 200, ROW_HEIGHT, ROW_WIDTH);
        teamsList = new AllianceListWidget(this.minecraft, this.font, this.width, 200, ROW_HEIGHT, ROW_WIDTH);
        invitesList = new AllianceListWidget(this.minecraft, this.font, this.width, 200, ROW_HEIGHT, ROW_WIDTH);

        alliancesList.setOnSelect(key -> {
            if (!key.isEmpty() && AllianceService.findAllianceById(key) != null) {
                this.minecraft.setScreen(new AllianceDetailScreen(this, key));
            }
        });
        teamsList.setOnSelect(key -> {
            if (!key.isEmpty() && AllianceService.findTeamById(key) != null) {
                this.minecraft.setScreen(new TeamDetailScreen(this, key));
            }
        });
        invitesList.setOnSelect(key -> {
            selectedInviteKey = key == null ? "" : key;
            updateActionButtons();
        });

        alliancesTab = new DetailTab(Component.translatable("lsu.alliances.tab.alliances"), alliancesList, ALLIANCES_RESERVED);
        teamsTab = new DetailTab(Component.translatable("lsu.alliances.tab.teams"), teamsList, TEAMS_RESERVED);
        invitesTab = new DetailTab(Component.translatable("lsu.alliances.tab.invites"), invitesList, INVITES_RESERVED);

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

        teamNameEdit = new EditBox(this.font, 0, 0, 200, 20, Component.translatable("lsu.alliances.create.team_name"));
        teamNameEdit.setMaxLength(AllianceModels.TEAM_NAME_MAX_LENGTH);
        teamNameEdit.setHint(Component.translatable("lsu.alliances.create.team_name"));
        addRenderableWidget(teamNameEdit);
        createTeamButton = Button.builder(Component.translatable("lsu.alliances.button.create_team"), button -> createTeam())
                .width(110)
                .build();
        addRenderableWidget(createTeamButton);

        allianceNameEdit = new EditBox(this.font, 0, 0, 220, 20, Component.translatable("lsu.alliances.create.alliance_name"));
        allianceNameEdit.setMaxLength(AllianceModels.ALLIANCE_NAME_MAX_LENGTH);
        allianceNameEdit.setHint(Component.translatable("lsu.alliances.create.alliance_name"));
        addRenderableWidget(allianceNameEdit);

        createAllianceButton = Button.builder(Component.translatable("lsu.alliances.button.create_alliance"), button -> createAlliance())
                .width(120)
                .build();
        addRenderableWidget(createAllianceButton);

        acceptInviteButton = Button.builder(Component.translatable("lsu.alliances.button.accept"), button -> handleSelectedInvite(true))
                .width(90)
                .build();
        addRenderableWidget(acceptInviteButton);
        denyInviteButton = Button.builder(Component.translatable("lsu.alliances.button.deny"), button -> handleSelectedInvite(false))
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
        AllianceService.requestRefresh();
    }

    @Override
    public void tick() {
        super.tick();
        AllianceService.refreshKnownPlayers();
        long revision = AllianceService.getProfileRevision();
        if (revision != lastProfileRevision) {
            refreshAllLists();
            lastProfileRevision = AllianceService.getProfileRevision();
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
            AllianceService.requestRefresh();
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
        ArrayList<AllianceListWidget.Row> rows = new ArrayList<>();
        for (Alliance alliance : AllianceService.listAlliancesForPlayer(AllianceService.getActingPlayerUuid())) {
            String owner = AllianceService.playerName(alliance.ownerUuid);
            String subtitle = Component.translatable("lsu.alliances.summary.alliance", owner,
                    AllianceService.allianceUniquePlayerCount(alliance.id)).getString();
            rows.add(AllianceListWidget.Row.item(alliance.id, alliance.name, subtitle,
                    AllianceUiUtils.visibleColorOrWhite(alliance.color)));
        }
        if (rows.isEmpty()) {
            rows.add(AllianceListWidget.Row.message(Component.translatable("lsu.alliances.alliances.empty").getString()));
        }
        alliancesList.setRows(rows, "");
    }

    private void refreshTeamsList() {
        if (teamsList == null) {
            return;
        }
        ArrayList<AllianceListWidget.Row> rows = new ArrayList<>();
        for (Team team : AllianceService.listTeamsForPlayer(AllianceService.getActingPlayerUuid())) {
            String leader = AllianceService.playerName(team.leaderUuid);
            String subtitle = Component.translatable("lsu.alliances.summary.team", leader,
                    AllianceService.teamMemberCount(team.id)).getString();
            rows.add(AllianceListWidget.Row.item(team.id, team.name, subtitle).withHead(team.leaderUuid, leader));
        }
        if (rows.isEmpty()) {
            rows.add(AllianceListWidget.Row.message(Component.translatable("lsu.alliances.teams.empty").getString()));
        }
        teamsList.setRows(rows, "");
    }

    private void refreshInvitesList() {
        if (invitesList == null) {
            return;
        }
        String actor = AllianceService.getActingPlayerUuid();
        ArrayList<AllianceListWidget.Row> rows = new ArrayList<>();

        for (Team team : AllianceService.listTeamsInvitingPlayer(actor)) {
            String title = Component.translatable("lsu.alliances.invite.team_title", team.name).getString();
            String subtitle = Component.translatable("lsu.alliances.invite.team_subtitle",
                    AllianceService.playerName(team.leaderUuid)).getString();
            rows.add(AllianceListWidget.Row.item("team:" + team.id, title, subtitle)
                    .withHead(team.leaderUuid, AllianceService.playerName(team.leaderUuid)));
        }

        for (Team team : AllianceService.listTeamsLedBy(actor)) {
            for (Alliance alliance : AllianceService.listAlliancesInvitingTeam(team.id)) {
                String title = Component.translatable("lsu.alliances.invite.alliance_title", alliance.name).getString();
                String subtitle = Component.translatable("lsu.alliances.invite.alliance_team_subtitle", team.name,
                        AllianceService.playerName(alliance.ownerUuid)).getString();
                rows.add(AllianceListWidget.Row.item("alliance_team:" + alliance.id + ":" + team.id, title, subtitle,
                        AllianceUiUtils.visibleColorOrWhite(alliance.color))
                        .withHead(team.leaderUuid, AllianceService.playerName(team.leaderUuid)));
            }
        }

        for (Alliance alliance : AllianceService.listAlliancesInvitingPlayer(actor)) {
            String title = Component.translatable("lsu.alliances.invite.alliance_title", alliance.name).getString();
            String subtitle = Component.translatable("lsu.alliances.invite.alliance_player_subtitle",
                    AllianceService.playerName(alliance.ownerUuid)).getString();
            rows.add(AllianceListWidget.Row.item("alliance_player:" + alliance.id, title, subtitle,
                    AllianceUiUtils.visibleColorOrWhite(alliance.color))
                    .withHead(actor, AllianceService.playerName(actor)));
        }

        if (rows.isEmpty()) {
            rows.add(AllianceListWidget.Row.message(Component.translatable("lsu.alliances.invites.empty").getString()));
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
                    && AllianceService.validateTeamName(teamNameEdit.getValue(), null) == AllianceModels.Error.NONE;
        }
        if (createAllianceButton != null && allianceNameEdit != null) {
            createAllianceButton.active = activeTabIndex == 0 && allianceNameEdit.visible
                    && AllianceService.validateAllianceName(allianceNameEdit.getValue(), null) == AllianceModels.Error.NONE;
        }
    }

    private void createTeam() {
        Result result = AllianceService.createTeam(teamNameEdit == null ? "" : teamNameEdit.getValue());
        if (AllianceUiUtils.showResult(result, "lsu.alliances.success.team_created")) {
            teamNameEdit.setValue("");
            refreshAllLists();
        }
    }

    private void createAlliance() {
        String name = allianceNameEdit == null ? "" : allianceNameEdit.getValue();
        Result result = AllianceService.createAlliance(name);
        if (AllianceUiUtils.showResult(result, "lsu.alliances.success.alliance_created")) {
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
            result = accept ? AllianceService.acceptTeamInvite(teamId) : AllianceService.denyTeamInvite(teamId);
            successKey = accept ? "lsu.alliances.success.invite_accepted" : "lsu.alliances.success.invite_denied";
        } else if (key.startsWith("alliance_team:")) {
            String rest = key.substring("alliance_team:".length());
            int split = rest.indexOf(':');
            if (split <= 0 || split >= rest.length() - 1) {
                return;
            }
            String allianceId = rest.substring(0, split);
            String teamId = rest.substring(split + 1);
            result = accept
                    ? AllianceService.acceptAllianceTeamInvite(allianceId, teamId)
                    : AllianceService.denyAllianceTeamInvite(allianceId, teamId);
            successKey = accept ? "lsu.alliances.success.invite_accepted" : "lsu.alliances.success.invite_denied";
        } else if (key.startsWith("alliance_player:")) {
            String allianceId = key.substring("alliance_player:".length());
            result = accept
                    ? AllianceService.acceptAlliancePlayerInvite(allianceId)
                    : AllianceService.denyAlliancePlayerInvite(allianceId);
            successKey = accept ? "lsu.alliances.success.invite_accepted" : "lsu.alliances.success.invite_denied";
        } else {
            return;
        }
        AllianceUiUtils.showResult(result, successKey);
        selectedInviteKey = "";
        refreshAllLists();
    }

    private class DetailTab extends GridLayoutTab {
        private final AllianceListWidget list;
        private final int reservedBottom;

        public DetailTab(Component title, AllianceListWidget list, int reservedBottom) {
            super(title);
            this.layout.addChild((LayoutElement) list, 1, 1);
            this.list = list;
            this.reservedBottom = reservedBottom;
        }

        @Override
        public void doLayout(ScreenRectangle screenRectangle) {
            int contentTop = AlliancesScreen.this.tabNavigationBar.getRectangle().bottom();
            int contentBottom = AlliancesScreen.this.height - AlliancesScreen.this.layout.getFooterHeight() - reservedBottom;
            int listHeight = Math.max(40, contentBottom - contentTop);
            this.list.updateSizeAndPosition(AlliancesScreen.this.width, listHeight, contentTop);
            super.doLayout(screenRectangle);
        }
    }
}
