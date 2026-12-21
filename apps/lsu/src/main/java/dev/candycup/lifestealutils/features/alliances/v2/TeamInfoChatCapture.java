package dev.candycup.lifestealutils.features.alliances.v2;

import dev.candycup.lifestealutils.event.LifestealUtilsEvents;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class TeamInfoChatCapture {
    private static final Pattern MEMBERS_HEADER = Pattern.compile("^Members\\s*:\\s*\\[\\s*\\d+\\s*/\\s*\\d+\\s*].*$");
    private static final Pattern RANK_LINE = Pattern.compile(
            "^(?:[\\u2022\\u00b7\\-*]\\s*)?(Leaders|Co-Leaders|Officers|Members|Limited-Members)\\s*:\\s*(.*)$");
    private static final Pattern PLAYER_NAME = Pattern.compile("^[A-Za-z0-9_]{1,16}$");

    private static boolean registered = false;
    private static boolean awaitingResponse = false;
    private static boolean capturing = false;
    private static boolean requestComplete = false;
    private static final Set<String> capturedNamesByLowercase = new LinkedHashSet<>();
    private static final List<String> lastMemberNames = new ArrayList<>();

    private TeamInfoChatCapture() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        LifestealUtilsEvents.CHAT_MESSAGE_RECEIVED.register(event -> {
            if (event.isCancelled()) {
                return;
            }
            acceptMessage(event.getMessage() == null ? null : event.getMessage().getString());
        });
    }

    public static synchronized void beginRequest() {
        awaitingResponse = true;
        capturing = false;
        requestComplete = false;
        capturedNamesByLowercase.clear();
        lastMemberNames.clear();
    }

    public static synchronized void cancelRequest() {
        awaitingResponse = false;
        capturing = false;
    }

    public static synchronized boolean isRequestComplete() {
        return requestComplete;
    }

    public static synchronized List<String> getLastMemberNames() {
        return Collections.unmodifiableList(new ArrayList<>(lastMemberNames));
    }

    public static synchronized void acceptMessage(String message) {
        if (!awaitingResponse || requestComplete || message == null || message.isBlank()) {
            return;
        }
        String[] lines = message.split("\\r?\\n", -1);
        for (String rawLine : lines) {
            String line = rawLine.replace('\u00A0', ' ').trim();
            if (line.isEmpty()) {
                continue;
            }
            if (MEMBERS_HEADER.matcher(line).matches()) {
                beginCapture();
                continue;
            }
            if (capturing) {
                Matcher rankMatcher = RANK_LINE.matcher(line);
                if (rankMatcher.matches()) {
                    addNames(rankMatcher.group(2));
                    if ("Limited-Members".equalsIgnoreCase(rankMatcher.group(1))) {
                        finishRequest();
                        return;
                    }
                    continue;
                }
                finishRequest();
                return;
            }
        }
    }

    public static synchronized void reset() {
        awaitingResponse = false;
        capturing = false;
        requestComplete = false;
        capturedNamesByLowercase.clear();
        lastMemberNames.clear();
    }

    private static void beginCapture() {
        capturing = true;
        requestComplete = false;
        capturedNamesByLowercase.clear();
        lastMemberNames.clear();
    }

    private static void finishRequest() {
        capturing = false;
        awaitingResponse = false;
        requestComplete = true;
    }

    private static void addNames(String rawList) {
        if (rawList == null || rawList.isBlank()) {
            return;
        }
        for (String rawName : rawList.split(",")) {
            String name = rawName.trim();
            if (name.isEmpty() || name.equalsIgnoreCase("None")) {
                continue;
            }
            if (!PLAYER_NAME.matcher(name).matches()) {
                continue;
            }
            String key = name.toLowerCase(Locale.ROOT);
            if (capturedNamesByLowercase.add(key)) {
                lastMemberNames.add(name);
            }
        }
    }
}
