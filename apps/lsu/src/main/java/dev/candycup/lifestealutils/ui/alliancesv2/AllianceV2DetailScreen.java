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
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.tabs.GridLayoutTab;
import net.minecraft.client.gui.components.tabs.Tab;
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import static dev.candycup.lifestealutils.ui.alliancesv2.AllianceV2UiUtils.positionButtonRow;
import static dev.candycup.lifestealutils.ui.alliancesv2.AllianceV2UiUtils.setControlVisible;

public class AllianceV2DetailScreen extends Screen {
    private static final int ROW_HEIGHT = 30;
    private static final int ROW_WIDTH = 460;
    private static final int OVERVIEW_RESERVED = 58;
    private static final int ACTION_TABS_RESERVED = 88;
    private static final int PLAYER_REFRESH_TICKS = 20;
    private static final int PLAYER_INPUT_MAX_LENGTH = 36;
    private static final int TEAM_ID_LENGTH = 3;
    private static final List<String> OVERVIEW_FIELDS = List.of("name", "id", "description", "color", "owner",
            "created", "teams_count", "individual_count", "unique_players_count");

    private final Screen lastScreen;
    private final String allianceId;
    private final HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this);
    private final TabManager tabManager;
    private final Set<String> expandedTeamIds = new HashSet<>();
    private TabNavigationBar tabNavigationBar;

    private V2Tab overviewTab;
    private V2Tab membersTab;
    private V2ListWidget overviewList;
    private V2ListWidget membersList;

    private int activeTabIndex = 0;
    private String selectedOverviewKey = "";
    private String selectedMemberKey = "";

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
    private long lastProfileRevision = -1L;
    private int ticksSincePlayerRefresh = 0;
    private boolean tabSelectionReady = false;
    private boolean busy = false;
    private boolean shown = false;

    public AllianceV2DetailScreen(Screen lastScreen, String allianceId) {
        super(Component.translatable("lsu.alliances2.detail.alliance.title"));
        this.lastScreen = lastScreen;
        this.allianceId = allianceId;
        this.tabManager = new TabManager(this::addRenderableWidget, this::removeWidget, this::onTabSelected, tab -> {
        });
    }

    @Override
    protected void init() {
        if (!hasAllianceAccess()) {
            onClose();
            return;
        }
        int previousTab = activeTabIndex;
        tabSelectionReady = false;
        AllianceV2Service.refreshKnownPlayers();
        lastProfileRevision = AllianceV2Service.getProfileRevision();

        initLists();
        initTabs();
        initFooter();
        initFieldControls();
        initTeamControls();
        initPlayerControls();
        confirmation = new V2ConfirmationDialog(this, button -> addRenderableWidget(button));

        refreshAllLists();
        tabNavigationBar.selectTab(previousTab, false);
        repositionElements();
        tabSelectionReady = true;
    }

    private void initLists() {
        overviewList = new V2ListWidget(this.minecraft, this.font, this.width, 200, ROW_HEIGHT, ROW_WIDTH);
        membersList = new V2ListWidget(this.minecraft, this.font, this.width, 200, ROW_HEIGHT, ROW_WIDTH);

        overviewList.setOnSelect(key -> {
            selectedOverviewKey = key == null ? "" : key;
            syncFieldEditorFromSelection();
            updateActionButtons();
        });
        membersList.setOnSelect(key -> {
            selectedMemberKey = key == null ? "" : key;
            if (selectedMemberKey.startsWith("team:")) {
                String teamId = selectedMemberId("team:");
                if (!expandedTeamIds.remove(teamId)) {
                    expandedTeamIds.add(teamId);
                }
                refreshMembersList();
            }
            updateActionButtons();
        });
    }

    private void initTabs() {
        overviewTab = new V2Tab(translate("detail.tab.overview"), overviewList, OVERVIEW_RESERVED);
        membersTab = new V2Tab(translate("detail.tab.teams_players"), membersList, ACTION_TABS_RESERVED);
        this.tabNavigationBar = TabNavigationBar.builder(this.tabManager, this.width)
                .addTabs(overviewTab, membersTab)
                .build();
        addRenderableWidget(tabNavigationBar);
    }

    private void initFooter() {
        deleteOrLeaveButton = button("button.delete_alliance", 130, this::handleDeleteOrLeave);
        Button doneButton = Button.builder(CommonComponents.GUI_DONE, pressed -> onClose())
                .width(80)
                .build();
        LinearLayout footerRow = LinearLayout.horizontal().spacing(8);
        footerRow.addChild(deleteOrLeaveButton);
        footerRow.addChild(doneButton);
        for (Button footerButton : List.of(deleteOrLeaveButton, doneButton)) {
            footerButton.setTabOrderGroup(1);
            addRenderableWidget(footerButton);
        }
        this.layout.addToFooter((LayoutElement) footerRow);
    }

    private void initFieldControls() {
        fieldEdit = editBox("edit.hint", 260, AllianceV2Models.ALLIANCE_DESCRIPTION_MAX_LENGTH);
        fieldActionButton = addRenderableWidget(button("button.apply", 70, this::handleFieldAction));
        setControlVisible(fieldEdit, false);
        setControlVisible(fieldActionButton, false);
    }

    private void initTeamControls() {
        inviteTeamEdit = editBox("invite.team_hint", 180, TEAM_ID_LENGTH);
        inviteTeamButton = addRenderableWidget(button("button.invite_team", 100, this::inviteTeam));
        removeTeamButton = addRenderableWidget(button("button.remove_team", 110, this::removeSelectedTeam));
        cancelTeamInviteButton = addRenderableWidget(button("button.cancel_invite", 100, this::cancelSelectedTeamInvite));
        acceptTeamInviteButton = addRenderableWidget(button("button.accept", 80, this::acceptSelectedTeamInvite));
        denyTeamInviteButton = addRenderableWidget(button("button.deny", 80, this::denySelectedTeamInvite));
        withdrawTeamButton = addRenderableWidget(button("button.withdraw_team", 110, this::withdrawSelectedTeam));
    }

    private void initPlayerControls() {
        invitePlayerEdit = editBox("invite.player_hint", 150, PLAYER_INPUT_MAX_LENGTH);
        invitePlayerButton = addRenderableWidget(button("button.invite_player", 100, this::invitePlayer));
        removePlayerButton = addRenderableWidget(button("button.remove_player", 120, this::removeSelectedPlayer));
        cancelPlayerInviteButton = addRenderableWidget(button("button.cancel_invite", 100, this::cancelSelectedPlayerInvite));
        acceptPlayerInviteButton = addRenderableWidget(button("button.accept", 80, this::acceptSelectedPlayerInvite));
        denyPlayerInviteButton = addRenderableWidget(button("button.deny", 80, this::denySelectedPlayerInvite));
    }

    private static Component translate(String key, Object... args) {
        return Component.translatable("lsu.alliances2." + key, args);
    }

    private static String text(String key, Object... args) {
        return translate(key, args).getString();
    }

    private static Button button(String key, int width, Runnable action) {
        return Button.builder(translate(key), pressed -> action.run())
                .width(width)
                .build();
    }

    private EditBox editBox(String hintKey, int width, int maxLength) {
        EditBox box = new EditBox(this.font, 0, 0, width, 20, translate(hintKey));
        box.setMaxLength(maxLength);
        box.setHint(translate(hintKey));
        box.setResponder(value -> updateInputStates());
        return addRenderableWidget(box);
    }

    @Override
    protected void repositionElements() {
        if (tabNavigationBar == null) {
            return;
        }
        //? if >=26.2 {
        /*this.tabNavigationBar.arrangeElements(this.width);
        *///?} else {
        this.tabNavigationBar.setWidth(this.width);
        this.tabNavigationBar.arrangeElements();
        //?}
        int tabBottom = tabNavigationBar.getRectangle().bottom();
        tabManager.setTabArea(new ScreenRectangle(0, tabBottom, this.width,
                this.height - layout.getFooterHeight() - tabBottom));
        layout.setHeaderHeight(tabBottom);
        layout.arrangeElements();

        panelY = this.height - layout.getFooterHeight() - 28;
        int playerInputY = panelY - 26;
        centerPair(inviteTeamEdit, inviteTeamButton, playerInputY - 24);
        centerPair(invitePlayerEdit, invitePlayerButton, playerInputY);

        if (confirmation != null) {
            confirmation.reposition();
        }
        updateActionButtons();
    }

    private void centerPair(EditBox box, Button action, int y) {
        if (box == null || action == null) {
            return;
        }
        int x = (this.width - box.getWidth() - 6 - action.getWidth()) / 2;
        box.setX(x);
        box.setY(y);
        action.setX(x + box.getWidth() + 6);
        action.setY(y);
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
        if (fieldEdit != null && fieldEdit.visible && !selectedOverviewKey.isBlank()) {
            Component title = translate("edit.title", text("field." + selectedOverviewKey));
            int titleX = (this.width - this.font.width(title)) / 2;
            guiGraphics.drawString(this.font, title, titleX, fieldEdit.getY() - 11, 0xFFDDDDDD);
        }
        if (confirmation != null) {
            confirmation.renderMessage(guiGraphics, this.font);
        }
        guiGraphics.blit(RenderPipelines.GUI_TEXTURED, Screen.FOOTER_SEPARATOR, 0,
                this.height - layout.getFooterHeight(), 0.0F, 0.0F, this.width, 2, 32, 2);
    }

    //? if >1.21.8 {
    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (isConfirming()) {
            handleConfirmationClick(event.x(), event.y());
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }
    //?} else {
    /*@Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (isConfirming()) {
            handleConfirmationClick(mouseX, mouseY);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
    *///?}

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return isConfirming() || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    //? if >1.21.8 {
    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (isConfirming()) {
            handleConfirmationKey(event.key());
            return true;
        }
        return super.keyPressed(event);
    }
    //?} else {
    /*@Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (isConfirming()) {
            handleConfirmationKey(keyCode);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
    *///?}

    private boolean isConfirming() {
        return confirmation != null && confirmation.isActive();
    }

    private void handleConfirmationClick(double mouseX, double mouseY) {
        if (confirmation.isOverConfirm(mouseX, mouseY)) {
            confirmation.confirm();
        } else if (confirmation.isOverCancel(mouseX, mouseY)) {
            confirmation.cancel();
        }
    }

    private void handleConfirmationKey(int key) {
        if (key ==
                //? if <26.3 {
                GLFW.GLFW_KEY_ESCAPE
            //?} else {
            /*InputConstants.KEY_ESCAPE
             *///?}
        ) {
            confirmation.cancel();
        } else if (key ==
                //? if <26.3 {
                GLFW.GLFW_KEY_ENTER
            //?} else {
            /*InputConstants.KEY_RETURN
             *///?}
        ) {
            confirmation.confirm();
        }
    }

    private void confirm(Component message, Runnable action) {
        setFocused(null);
        confirmation.request(message, action);
    }

    @Override
    protected void renderMenuBackground(GuiGraphics guiGraphics) {
        guiGraphics.blit(RenderPipelines.GUI_TEXTURED, CreateWorldScreen.TAB_HEADER_BACKGROUND, 0, 0, 0.0F, 0.0F,
                this.width, layout.getHeaderHeight(), 16, 16);
        renderMenuBackground(guiGraphics, 0, layout.getHeaderHeight(), this.width, this.height);
    }

    @Override
    public void added() {
        super.added();
        shown = true;
        if (overviewList != null) {
            refreshAllLists();
        }
        AllianceV2Service.requestRefresh();
    }

    @Override
    public void removed() {
        shown = false;
        super.removed();
    }

    @Override
    public void tick() {
        super.tick();
        if (!busy && !hasAllianceAccess()) {
            onClose();
            return;
        }
        if (++ticksSincePlayerRefresh >= PLAYER_REFRESH_TICKS) {
            ticksSincePlayerRefresh = 0;
            AllianceV2Service.refreshKnownPlayers();
        }
        long revision = AllianceV2Service.getProfileRevision();
        if (revision != lastProfileRevision) {
            lastProfileRevision = revision;
            refreshAllLists();
        }
    }

    @Override
    public void onClose() {
        if (confirmation != null) {
            confirmation.cancel();
        }
        this.minecraft.setScreen(lastScreen);
    }

    private Alliance alliance() {
        return AllianceV2Service.findAllianceById(allianceId);
    }

    private boolean hasAllianceAccess() {
        if (alliance() == null) {
            return false;
        }
        String actor = AllianceV2Service.getActingPlayerUuid();
        for (Alliance candidate : AllianceV2Service.listAlliancesForPlayer(actor)) {
            if (allianceId.equals(candidate.id)) {
                return true;
            }
        }
        return false;
    }

    private void onTabSelected(Tab tab) {
        activeTabIndex = tab == membersTab ? 1 : 0;
        if (activeTabIndex == 0) {
            syncFieldEditorFromSelection();
        }
        refreshAllLists();
        if (tabSelectionReady) {
            AllianceV2Service.requestRefresh();
        }
    }

    private String overviewFieldValue(Alliance alliance, String key) {
        return switch (key) {
            case "name" -> alliance.name;
            case "id" -> alliance.id;
            case "description" -> alliance.description;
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
        return alliance != null
                && alliance.ownerUuid.equals(AllianceV2Service.getActingPlayerUuid())
                && ("name".equals(key) || "description".equals(key) || "color".equals(key));
    }

    private boolean isOverviewFieldInputValid(String key, String value) {
        return switch (key) {
            case "name" -> AllianceV2Service.validateAllianceName(value, allianceId) == AllianceV2Models.Error.NONE;
            case "description" -> AllianceV2Service.validateAllianceDescription(value) == AllianceV2Models.Error.NONE;
            case "color" -> AllianceV2UiUtils.parseColor(value) != null;
            default -> false;
        };
    }

    private int overviewFieldMaxLength(String key) {
        return switch (key) {
            case "name" -> AllianceV2Models.ALLIANCE_NAME_MAX_LENGTH;
            case "color" -> 7;
            default -> AllianceV2Models.ALLIANCE_DESCRIPTION_MAX_LENGTH;
        };
    }

    private void syncFieldEditorFromSelection() {
        Alliance alliance = alliance();
        if (fieldEdit == null || alliance == null) {
            return;
        }
        fieldEdit.setMaxLength(overviewFieldMaxLength(selectedOverviewKey));
        fieldEdit.setValue(overviewFieldValue(alliance, selectedOverviewKey));
    }

    private void positionFieldControls() {
        if (isEditableOverviewField(selectedOverviewKey)) {
            centerPair(fieldEdit, fieldActionButton, panelY);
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
        Alliance alliance = alliance();
        if (overviewList == null || alliance == null) {
            return;
        }
        ArrayList<V2ListWidget.Row> rows = new ArrayList<>();
        for (String key : OVERVIEW_FIELDS) {
            String label = text("field." + key);
            String value = overviewFieldValue(alliance, key);
            if (key.equals("description") && value.isBlank()) {
                value = "-";
            }
            V2ListWidget.Row row = key.equals("color")
                    ? V2ListWidget.Row.field(key, label, value, AllianceV2UiUtils.visibleColorOrWhite(alliance.color))
                    : V2ListWidget.Row.field(key, label, value);
            rows.add(key.equals("owner") ? row.withHead(alliance.ownerUuid, value) : row);
        }
        overviewList.setRows(rows, selectedOverviewKey);
        selectedOverviewKey = overviewList.getSelectedKey() == null ? "" : overviewList.getSelectedKey();
    }

    private void refreshMembersList() {
        Alliance alliance = alliance();
        if (membersList == null || alliance == null) {
            return;
        }
        expandedTeamIds.retainAll(alliance.memberTeamIds);
        ArrayList<V2ListWidget.Row> rows = new ArrayList<>();
        addTeamRows(rows, alliance);
        addPlayerRows(rows, alliance);
        addTeamInviteRows(rows, alliance);
        addPlayerInviteRows(rows, alliance);
        if (rows.isEmpty()) {
            rows.add(V2ListWidget.Row.message(text("detail.members.empty")));
        }
        membersList.setRows(rows, selectedMemberKey);
        selectedMemberKey = membersList.getSelectedKey() == null ? "" : membersList.getSelectedKey();
    }

    private void addTeamRows(List<V2ListWidget.Row> rows, Alliance alliance) {
        for (String teamId : alliance.memberTeamIds) {
            Team team = AllianceV2Service.findTeamById(teamId);
            boolean expanded = team != null && expandedTeamIds.contains(teamId);
            String title = (expanded ? "\u25BC " : "\u25B6 ") + (team == null ? teamId : team.name);
            String count = team == null ? "?" : String.valueOf(AllianceV2Service.teamMemberCount(teamId));
            V2ListWidget.Row row = V2ListWidget.Row.item("team:" + teamId, title,
                    text("detail.team_member_subtitle", count));
            if (team == null) {
                rows.add(row);
                continue;
            }
            rows.add(row.withHead(team.leaderUuid, AllianceV2Service.playerName(team.leaderUuid)));
            if (!expanded) {
                continue;
            }
            for (String memberUuid : team.memberUuids) {
                String name = AllianceV2Service.playerName(memberUuid);
                String role = text(memberUuid.equals(team.leaderUuid)
                        ? "detail.member_leader_subtitle"
                        : "detail.member_subtitle");
                rows.add(V2ListWidget.Row.nested(name, role).withHead(memberUuid, name).withIndent(18));
            }
            for (TeamPlayerInvite invite : team.pendingPlayerInvites) {
                String name = AllianceV2Service.playerName(invite.playerUuid);
                String subtitle = text("detail.pending_invite_subtitle", translate("detail.member_subtitle"));
                rows.add(V2ListWidget.Row.nested(name, subtitle, AllianceV2UiUtils.COLOR_WARNING)
                        .withHead(invite.playerUuid, name)
                        .withIndent(18));
            }
        }
    }

    private void addPlayerRows(List<V2ListWidget.Row> rows, Alliance alliance) {
        for (String uuid : alliance.individualMemberUuids) {
            String name = AllianceV2Service.playerName(uuid);
            String subtitle = text(uuid.equals(alliance.ownerUuid)
                    ? "detail.player_owner_subtitle"
                    : "detail.player_member_subtitle");
            rows.add(V2ListWidget.Row.item("player:" + uuid, name, subtitle).withHead(uuid, name));
        }
    }

    private void addTeamInviteRows(List<V2ListWidget.Row> rows, Alliance alliance) {
        for (AllianceTeamInvite invite : alliance.pendingTeamInvites) {
            Team team = AllianceV2Service.findTeamById(invite.teamId);
            V2ListWidget.Row row = V2ListWidget.Row.item("team_invite:" + invite.teamId,
                    team == null ? invite.teamId : team.name,
                    text("detail.team_invite_subtitle"),
                    AllianceV2UiUtils.COLOR_WARNING);
            if (team != null) {
                row = row.withHead(team.leaderUuid, AllianceV2Service.playerName(team.leaderUuid));
            }
            rows.add(row);
        }
    }

    private void addPlayerInviteRows(List<V2ListWidget.Row> rows, Alliance alliance) {
        for (AlliancePlayerInvite invite : alliance.pendingPlayerInvites) {
            String name = AllianceV2Service.playerName(invite.playerUuid);
            String subtitle = text("detail.pending_invite_subtitle", translate("detail.player_member_subtitle"));
            rows.add(V2ListWidget.Row.item("player_invite:" + invite.playerUuid, name, subtitle,
                    AllianceV2UiUtils.COLOR_WARNING).withHead(invite.playerUuid, name));
        }
    }

    private List<Button> selectionButtons() {
        return List.of(removeTeamButton, cancelTeamInviteButton, acceptTeamInviteButton, denyTeamInviteButton,
                withdrawTeamButton, removePlayerButton, cancelPlayerInviteButton, acceptPlayerInviteButton,
                denyPlayerInviteButton);
    }

    private void updateActionButtons() {
        Alliance alliance = alliance();
        if (alliance == null || deleteOrLeaveButton == null || denyPlayerInviteButton == null) {
            return;
        }
        String actor = AllianceV2Service.getActingPlayerUuid();
        boolean owner = alliance.ownerUuid.equals(actor);
        boolean membersActive = activeTabIndex == 1;

        setControlVisible(inviteTeamEdit, membersActive && owner);
        setControlVisible(inviteTeamButton, membersActive && owner);
        setControlVisible(invitePlayerEdit, membersActive && owner);
        setControlVisible(invitePlayerButton, membersActive && owner);
        selectionButtons().forEach(button -> setControlVisible(button, false));

        if (membersActive) {
            showSelectionButtons(alliance, actor, owner);
        }
        positionButtonRow(this.width, selectionButtons(), panelY);

        setControlVisible(deleteOrLeaveButton, owner || alliance.individualMemberUuids.contains(actor));
        deleteOrLeaveButton.setMessage(translate(owner ? "button.delete_alliance" : "button.leave_alliance"));

        if (busy) {
            selectionButtons().forEach(button -> button.active = false);
            deleteOrLeaveButton.active = false;
        }
        updateInputStates();
    }

    private void showSelectionButtons(Alliance alliance, String actor, boolean owner) {
        if (selectedMemberKey.startsWith("team:")) {
            String teamId = selectedMemberId("team:");
            boolean isMember = alliance.memberTeamIds.contains(teamId);
            setControlVisible(removeTeamButton, owner && isMember);
            setControlVisible(withdrawTeamButton,
                    !owner && isMember && AllianceV2Service.isTeamLeader(teamId, actor));
        } else if (selectedMemberKey.startsWith("team_invite:")) {
            String teamId = selectedMemberId("team_invite:");
            boolean hasInvite = AllianceV2Service.findAllianceTeamInvite(allianceId, teamId) != null;
            boolean canRespond = !owner && hasInvite && AllianceV2Service.isTeamLeader(teamId, actor);
            setControlVisible(cancelTeamInviteButton, owner && hasInvite);
            setControlVisible(acceptTeamInviteButton, canRespond);
            setControlVisible(denyTeamInviteButton, canRespond);
        } else if (selectedMemberKey.startsWith("player:")) {
            String uuid = selectedMemberId("player:");
            setControlVisible(removePlayerButton, owner
                    && alliance.individualMemberUuids.contains(uuid)
                    && !uuid.equals(alliance.ownerUuid));
        } else if (selectedMemberKey.startsWith("player_invite:")) {
            String uuid = selectedMemberId("player_invite:");
            boolean hasInvite = AllianceV2Service.findAlliancePlayerInvite(allianceId, uuid) != null;
            boolean canRespond = !owner && hasInvite && actor.equals(uuid);
            setControlVisible(cancelPlayerInviteButton, owner && hasInvite);
            setControlVisible(acceptPlayerInviteButton, canRespond);
            setControlVisible(denyPlayerInviteButton, canRespond);
        }
    }

    private void updateInputStates() {
        boolean membersActive = activeTabIndex == 1;
        if (inviteTeamButton != null && inviteTeamEdit != null) {
            inviteTeamButton.active = !busy && membersActive && inviteTeamButton.visible
                    && isTeamIdValid(inviteTeamEdit.getValue());
        }
        if (invitePlayerButton != null && invitePlayerEdit != null) {
            invitePlayerButton.active = !busy && membersActive && invitePlayerButton.visible
                    && AllianceV2Service.isValidPlayerInput(invitePlayerEdit.getValue());
        }
        if (fieldEdit != null && fieldActionButton != null) {
            boolean visible = activeTabIndex == 0 && !selectedOverviewKey.isBlank();
            boolean editable = visible && isEditableOverviewField(selectedOverviewKey);
            setControlVisible(fieldEdit, editable);
            setControlVisible(fieldActionButton, visible);
            if (visible) {
                fieldActionButton.setMessage(translate(editable ? "button.apply" : "button.copy"));
                fieldActionButton.active = !editable
                        || !busy && isOverviewFieldInputValid(selectedOverviewKey, fieldEdit.getValue());
            }
            positionFieldControls();
        }
    }

    private static boolean isTeamIdValid(String value) {
        return value.trim().matches("[A-Za-z0-9]{" + TEAM_ID_LENGTH + "}");
    }

    private void runAction(Supplier<Result> action, String successKey, Runnable onSuccess) {
        if (busy) {
            return;
        }
        busy = true;
        updateActionButtons();
        Minecraft client = this.minecraft;
        CompletableFuture.supplyAsync(action).whenComplete((result, error) -> client.execute(() -> {
            busy = false;
            Result outcome = error == null ? result : Result.failure(AllianceV2Models.Error.NETWORK_ERROR);
            boolean success = AllianceV2UiUtils.showResult(outcome, "lsu.alliances2.success." + successKey);
            if (!shown) {
                return;
            }
            if (success) {
                onSuccess.run();
            } else {
                updateActionButtons();
            }
        }));
    }

    private void clearSelectionAndRefresh() {
        selectedMemberKey = "";
        refreshAllLists();
    }

    private void refreshAfterMembershipChange() {
        if (!hasAllianceAccess()) {
            onClose();
            return;
        }
        clearSelectionAndRefresh();
    }

    private void handleFieldAction() {
        Alliance alliance = alliance();
        if (alliance == null || selectedOverviewKey.isBlank()) {
            return;
        }
        if (!isEditableOverviewField(selectedOverviewKey)) {
            this.minecraft.keyboardHandler.setClipboard(overviewFieldValue(alliance, selectedOverviewKey));
            MessagingUtils.showTranslated("lsu.alliances2.success.copied");
            return;
        }
        String value = fieldEdit.getValue();
        String name = alliance.name;
        String description = alliance.description;
        int color = alliance.color;
        switch (selectedOverviewKey) {
            case "name" -> name = value;
            case "description" -> description = value;
            case "color" -> {
                Integer parsed = AllianceV2UiUtils.parseColor(value);
                if (parsed == null) {
                    MessagingUtils.showTranslated("lsu.alliances2.error.invalid_color");
                    return;
                }
                color = parsed;
            }
            default -> {
                return;
            }
        }
        String newName = name;
        String newDescription = description;
        int newColor = color;
        runAction(() -> AllianceV2Service.updateAllianceInfo(allianceId, newName, newDescription, newColor),
                "alliance_updated", () -> {
                    refreshAllLists();
                    syncFieldEditorFromSelection();
                });
    }

    private void inviteTeam() {
        String teamId = inviteTeamEdit.getValue().trim();
        runAction(() -> AllianceV2Service.inviteTeamToAlliance(allianceId, teamId), "invite_sent", () -> {
            inviteTeamEdit.setValue("");
            refreshAllLists();
        });
    }

    private void invitePlayer() {
        String player = invitePlayerEdit.getValue().trim();
        runAction(() -> AllianceV2Service.invitePlayerToAlliance(allianceId, player), "invite_sent", () -> {
            invitePlayerEdit.setValue("");
            refreshAllLists();
        });
    }

    private String selectedMemberId(String prefix) {
        return selectedMemberKey.startsWith(prefix) ? selectedMemberKey.substring(prefix.length()) : "";
    }

    private String teamName(String teamId) {
        Team team = AllianceV2Service.findTeamById(teamId);
        return team == null ? teamId : team.name;
    }

    private void removeSelectedTeam() {
        String teamId = selectedMemberId("team:");
        if (teamId.isEmpty()) {
            return;
        }
        confirm(translate("confirm.remove_team", teamName(teamId)), () -> runAction(
                () -> AllianceV2Service.removeTeamFromAlliance(allianceId, teamId),
                "alliance_team_removed", this::clearSelectionAndRefresh));
    }

    private void withdrawSelectedTeam() {
        String teamId = selectedMemberId("team:");
        if (teamId.isEmpty()) {
            return;
        }
        confirm(translate("confirm.withdraw_team", teamName(teamId)), () -> runAction(
                () -> AllianceV2Service.leaveAllianceAsTeam(allianceId, teamId),
                "alliance_team_left", this::refreshAfterMembershipChange));
    }

    private void cancelSelectedTeamInvite() {
        String teamId = selectedMemberId("team_invite:");
        if (!teamId.isEmpty()) {
            runAction(() -> AllianceV2Service.cancelAllianceTeamInvite(allianceId, teamId),
                    "invite_cancelled", this::clearSelectionAndRefresh);
        }
    }

    private void acceptSelectedTeamInvite() {
        String teamId = selectedMemberId("team_invite:");
        if (!teamId.isEmpty()) {
            runAction(() -> AllianceV2Service.acceptAllianceTeamInvite(allianceId, teamId),
                    "invite_accepted", this::clearSelectionAndRefresh);
        }
    }

    private void denySelectedTeamInvite() {
        String teamId = selectedMemberId("team_invite:");
        if (!teamId.isEmpty()) {
            runAction(() -> AllianceV2Service.denyAllianceTeamInvite(allianceId, teamId),
                    "invite_denied", this::refreshAfterMembershipChange);
        }
    }

    private void removeSelectedPlayer() {
        String uuid = selectedMemberId("player:");
        if (uuid.isEmpty()) {
            return;
        }
        confirm(translate("confirm.remove_player", AllianceV2Service.playerName(uuid)), () -> runAction(
                () -> AllianceV2Service.removeIndividualMember(allianceId, uuid),
                "alliance_player_removed", this::clearSelectionAndRefresh));
    }

    private void cancelSelectedPlayerInvite() {
        String uuid = selectedMemberId("player_invite:");
        if (!uuid.isEmpty()) {
            runAction(() -> AllianceV2Service.cancelAlliancePlayerInvite(allianceId, uuid),
                    "invite_cancelled", this::clearSelectionAndRefresh);
        }
    }

    private void acceptSelectedPlayerInvite() {
        if (!selectedMemberId("player_invite:").isEmpty()) {
            runAction(() -> AllianceV2Service.acceptAlliancePlayerInvite(allianceId),
                    "invite_accepted", this::clearSelectionAndRefresh);
        }
    }

    private void denySelectedPlayerInvite() {
        if (!selectedMemberId("player_invite:").isEmpty()) {
            runAction(() -> AllianceV2Service.denyAlliancePlayerInvite(allianceId),
                    "invite_denied", this::refreshAfterMembershipChange);
        }
    }

    private void handleDeleteOrLeave() {
        Alliance alliance = alliance();
        if (alliance == null) {
            return;
        }
        String allianceName = alliance.name.isBlank() ? allianceId : alliance.name;
        boolean owner = alliance.ownerUuid.equals(AllianceV2Service.getActingPlayerUuid());
        Supplier<Result> action = owner
                ? () -> AllianceV2Service.deleteAlliance(allianceId)
                : () -> AllianceV2Service.leaveAllianceAsPlayer(allianceId);
        confirm(translate(owner ? "confirm.delete_alliance" : "confirm.leave_alliance", allianceName),
                () -> runAction(action, owner ? "alliance_deleted" : "alliance_left", this::onClose));
    }

    private class V2Tab extends GridLayoutTab {
        private final V2ListWidget list;
        private final int reservedBottom;

        V2Tab(Component title, V2ListWidget list, int reservedBottom) {
            super(title);
            this.layout.addChild((LayoutElement) list, 1, 1);
            this.list = list;
            this.reservedBottom = reservedBottom;
        }

        @Override
        public void doLayout(ScreenRectangle screenRectangle) {
            AllianceV2DetailScreen screen = AllianceV2DetailScreen.this;
            int tabBottom = screen.tabNavigationBar.getRectangle().bottom();
            int contentBottom = screen.height - screen.layout.getFooterHeight() - reservedBottom;
            list.updateSizeAndPosition(screen.width, Math.max(40, contentBottom - tabBottom), tabBottom);
            super.doLayout(screenRectangle);
        }
    }
}