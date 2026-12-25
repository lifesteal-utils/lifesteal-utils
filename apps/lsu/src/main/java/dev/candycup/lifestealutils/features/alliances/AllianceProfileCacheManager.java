package dev.candycup.lifestealutils.features.alliances;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.candycup.lifestealutils.interapi.NetworkUtilsController;
import dev.candycup.lifestealutils.persistence.PersistentDiskManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class AllianceProfileCacheManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("lifestealutils/alliances/profile-cache");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Duration LOOKUP_TIMEOUT = Duration.ofSeconds(6);
    private static final String CACHE_FILE = "player_profile_cache.json";
    private static final int BULK_LOOKUP_BATCH_SIZE = 10;
    private static final int MAX_ENTRIES = 5_000;
    private static final long MAX_AGE_MS = 30L * 24 * 60 * 60 * 1_000;
    private static final long PERSIST_DELAY_MS = 2_000L;
    private static final long RETRY_DELAY_MS = 60_000L;
    private static final long REQUEST_GAP_MS = 250L;
    private static final long OBSERVE_GAP_MS = 5_000L;

    private static final Map<String, CachedProfile> UUID_TO_PROFILE = new ConcurrentHashMap<>();
    private static final Map<String, String> NAME_TO_UUID = new ConcurrentHashMap<>();
    private static final Set<String> PENDING_UUID_LOOKUPS = ConcurrentHashMap.newKeySet();
    private static final Map<String, Long> UUID_RETRY_AFTER = new ConcurrentHashMap<>();
    private static final Map<String, CompletableFuture<String>> PENDING_NAME_LOOKUPS = new ConcurrentHashMap<>();
    private static final ScheduledExecutorService LOOKUPS = executor("lsu-profile-lookup");
    private static final ScheduledExecutorService DISK = executor("lsu-profile-disk");
    private static final AtomicBoolean PERSIST_SCHEDULED = new AtomicBoolean();
    private static final Object WRITE_LOCK = new Object();

    private static volatile boolean initialized = false;
    private static volatile long lastObservedAt = 0L;

    private AllianceProfileCacheManager() {
    }

    private static ScheduledExecutorService executor(String name) {
        return Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, name);
            thread.setDaemon(true);
            return thread;
        });
    }

    public static synchronized void initialize() {
        if (initialized) {
            return;
        }
        initialized = true;
        loadFromDisk();
        Runtime.getRuntime().addShutdownHook(new Thread(AllianceProfileCacheManager::persistNow));
        observeWorldPlayers();
    }

    public static void observeWorldPlayers() {
        long now = System.currentTimeMillis();
        if (now - lastObservedAt < OBSERVE_GAP_MS) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null) {
            return;
        }
        if (!minecraft.isSameThread()) {
            minecraft.execute(AllianceProfileCacheManager::observeWorldPlayers);
            return;
        }
        if (minecraft.getConnection() == null) {
            return;
        }
        lastObservedAt = now;
        for (PlayerInfo playerInfo : minecraft.getConnection().getOnlinePlayers()) {
            try {
                //? if >1.21.8 {
                String uuid = playerInfo.getProfile().id().toString();
                String name = playerInfo.getProfile().name();
                //?} else {
                /*String uuid = playerInfo.getProfile().getId().toString();
                String name = playerInfo.getProfile().getName();
                 *///?}
                cache(name, uuid);
            } catch (Exception e) {
                LOGGER.debug("could not cache online player", e);
            }
        }
    }

    public static String getCachedNameByUuid(String uuid) {
        String normalized = normalizeUuid(uuid);
        if (normalized == null) {
            return null;
        }
        CachedProfile profile = UUID_TO_PROFILE.get(normalized);
        return profile == null ? null : profile.name;
    }

    public static String getCachedUuidByName(String username) {
        if (username == null || username.isBlank()) {
            return null;
        }
        return NAME_TO_UUID.get(key(username));
    }

    public static synchronized void cache(String username, String uuid) {
        String normalized = normalizeUuid(uuid);
        if (normalized == null || username == null || username.isBlank()) {
            return;
        }
        String name = username.trim();
        CachedProfile previous = UUID_TO_PROFILE.put(normalized,
                new CachedProfile(normalized, name, System.currentTimeMillis()));
        if (previous != null) {
            NAME_TO_UUID.remove(key(previous.name), normalized);
        }
        NAME_TO_UUID.put(key(name), normalized);
        persistSoon();
    }

    public static String resolveUuidFromInput(String usernameOrUuid) {
        if (usernameOrUuid == null || usernameOrUuid.isBlank()) {
            return null;
        }
        String normalized = normalizeUuid(usernameOrUuid);
        if (normalized != null) {
            return normalized;
        }
        resolveUuidsBulk(List.of(usernameOrUuid));
        return getCachedUuidByName(usernameOrUuid);
    }

    public static void resolveUuidsBulk(Collection<String> usernames) {
        if (usernames == null || usernames.isEmpty()) {
            return;
        }
        initialize();
        observeWorldPlayers();
        List<String> unresolved = new ArrayList<>();
        for (String username : usernames) {
            if (username != null && !username.isBlank() && !NAME_TO_UUID.containsKey(key(username))) {
                unresolved.add(username.trim());
            }
        }
        for (int i = 0; i < unresolved.size(); i += BULK_LOOKUP_BATCH_SIZE) {
            lookupUuidsBatch(unresolved.subList(i, Math.min(i + BULK_LOOKUP_BATCH_SIZE, unresolved.size())));
            pause();
        }
    }

    public static CompletableFuture<String> lookupUuidByNameAsync(String username) {
        if (username == null || username.isBlank()) {
            return CompletableFuture.completedFuture(null);
        }
        initialize();
        observeWorldPlayers();
        String key = key(username);
        String cached = NAME_TO_UUID.get(key);
        if (cached != null) {
            return CompletableFuture.completedFuture(cached);
        }
        CompletableFuture<String> future = new CompletableFuture<>();
        CompletableFuture<String> existing = PENDING_NAME_LOOKUPS.putIfAbsent(key, future);
        if (existing != null) {
            return existing;
        }
        LOOKUPS.execute(() -> {
            try {
                resolveUuidsBulk(List.of(username));
            } catch (Throwable e) {
                LOGGER.warn("name lookup failed", e);
            } finally {
                PENDING_NAME_LOOKUPS.remove(key, future);
                future.complete(NAME_TO_UUID.get(key));
            }
        });
        return future;
    }

    public static void queueUuidLookupForName(String username) {
        lookupUuidByNameAsync(username);
    }

    public static void queueNameLookupForUuid(String uuid) {
        String normalized = normalizeUuid(uuid);
        if (normalized == null) {
            return;
        }
        initialize();
        if (UUID_TO_PROFILE.containsKey(normalized)
                || UUID_RETRY_AFTER.getOrDefault(normalized, 0L) > System.currentTimeMillis()
                || !PENDING_UUID_LOOKUPS.add(normalized)) {
            return;
        }
        LOOKUPS.execute(() -> {
            try {
                lookupName(normalized);
            } catch (Throwable e) {
                LOGGER.debug("uuid lookup failed", e);
            } finally {
                if (!UUID_TO_PROFILE.containsKey(normalized)) {
                    UUID_RETRY_AFTER.put(normalized, System.currentTimeMillis() + RETRY_DELAY_MS);
                }
                PENDING_UUID_LOOKUPS.remove(normalized);
                pause();
            }
        });
    }

    private static void lookupName(String uuid) {
        String url = "https://sessionserver.mojang.com/session/minecraft/profile/" + uuid.replace("-", "");
        NetworkUtilsController.HttpResult result = NetworkUtilsController.get(url, LOOKUP_TIMEOUT, 0);
        if (!result.success() || result.body() == null || result.body().isBlank()) {
            return;
        }
        JsonObject root = JsonParser.parseString(result.body()).getAsJsonObject();
        if (root.has("name")) {
            cache(root.get("name").getAsString(), uuid);
        }
    }

    private static void lookupUuidsBatch(List<String> batch) {
        JsonArray payload = new JsonArray();
        batch.forEach(payload::add);
        NetworkUtilsController.HttpResult result = NetworkUtilsController.postJson(
                "https://api.mojang.com/profiles/minecraft", payload.toString(), LOOKUP_TIMEOUT, 0);
        if (!result.success() || result.body() == null || result.body().isBlank()) {
            LOGGER.warn("bulk profile lookup failed ({})", result.statusCode());
            return;
        }
        try {
            JsonElement parsed = JsonParser.parseString(result.body());
            if (!parsed.isJsonArray()) {
                return;
            }
            for (JsonElement element : parsed.getAsJsonArray()) {
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject object = element.getAsJsonObject();
                if (object.has("id") && object.has("name")) {
                    cache(object.get("name").getAsString(), object.get("id").getAsString());
                }
            }
        } catch (Exception e) {
            LOGGER.warn("bulk profile lookup returned bad data", e);
        }
    }

    private static void pause() {
        if (!Thread.currentThread().getName().equals("lsu-profile-lookup")) {
            return;
        }
        try {
            Thread.sleep(REQUEST_GAP_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static synchronized void loadFromDisk() {
        Path path = cacheFilePath();
        if (!Files.exists(path)) {
            return;
        }
        long cutoff = System.currentTimeMillis() - MAX_AGE_MS;
        try (Reader reader = Files.newBufferedReader(path)) {
            CachedProfileFile file = GSON.fromJson(reader, CachedProfileFile.class);
            if (file == null || file.entries == null) {
                return;
            }
            for (CachedProfile entry : file.entries) {
                if (entry == null || entry.name == null || entry.name.isBlank() || entry.lastUpdatedAt < cutoff) {
                    continue;
                }
                String uuid = normalizeUuid(entry.uuid);
                if (uuid != null) {
                    UUID_TO_PROFILE.put(uuid, new CachedProfile(uuid, entry.name, entry.lastUpdatedAt));
                    NAME_TO_UUID.put(key(entry.name), uuid);
                }
            }
        } catch (Exception e) {
            LOGGER.warn("failed to read alliance profile cache", e);
        }
    }

    private static synchronized List<CachedProfile> evictAndSnapshot() {
        long cutoff = System.currentTimeMillis() - MAX_AGE_MS;
        List<CachedProfile> entries = new ArrayList<>(UUID_TO_PROFILE.values());
        entries.sort(Comparator.comparingLong((CachedProfile p) -> p.lastUpdatedAt).reversed());
        List<CachedProfile> kept = new ArrayList<>();
        for (CachedProfile profile : entries) {
            if (kept.size() < MAX_ENTRIES && profile.lastUpdatedAt >= cutoff) {
                kept.add(profile);
            } else {
                UUID_TO_PROFILE.remove(profile.uuid);
                NAME_TO_UUID.values().remove(profile.uuid);
            }
        }
        return kept;
    }

    private static void persistSoon() {
        if (PERSIST_SCHEDULED.compareAndSet(false, true)) {
            DISK.schedule(() -> {
                PERSIST_SCHEDULED.set(false);
                persistNow();
            }, PERSIST_DELAY_MS, TimeUnit.MILLISECONDS);
        }
    }

    private static void persistNow() {
        synchronized (WRITE_LOCK) {
            try {
                CachedProfileFile file = new CachedProfileFile();
                file.entries = evictAndSnapshot();
                PersistentDiskManager.writeAtomic(cacheFilePath(), GSON.toJson(file));
            } catch (Exception e) {
                LOGGER.warn("failed to write alliance profile cache", e);
            }
        }
    }

    private static Path cacheFilePath() {
        return PersistentDiskManager.resolveUserPath(CACHE_FILE);
    }

    private static String key(String username) {
        return username.trim().toLowerCase(Locale.ROOT);
    }

    public static String normalizeUuid(String uuidLike) {
        if (uuidLike == null || uuidLike.isBlank()) {
            return null;
        }
        String compact = uuidLike.trim().replace("-", "");
        if (compact.length() != 32) {
            return null;
        }
        try {
            return UUID.fromString(compact.substring(0, 8) + "-" + compact.substring(8, 12) + "-"
                    + compact.substring(12, 16) + "-" + compact.substring(16, 20) + "-"
                    + compact.substring(20)).toString();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static String displayNameForUuid(String uuid) {
        String normalized = normalizeUuid(uuid);
        if (normalized == null) {
            return uuid;
        }
        observeWorldPlayers();
        String cached = getCachedNameByUuid(normalized);
        if (cached != null) {
            return cached;
        }
        queueNameLookupForUuid(normalized);
        return normalized.substring(0, 8);
    }

    public static Set<String> collectUnknownUuids(Collection<String> uuids) {
        Set<String> out = new HashSet<>();
        for (String uuid : uuids) {
            String normalized = normalizeUuid(uuid);
            if (normalized != null && !UUID_TO_PROFILE.containsKey(normalized)) {
                out.add(normalized);
            }
        }
        return out;
    }

    private static class CachedProfileFile {
        List<CachedProfile> entries = new ArrayList<>();
    }

    public static class CachedProfile {
        public String uuid;
        public String name;
        public long lastUpdatedAt;

        public CachedProfile() {
        }

        public CachedProfile(String uuid, String name, long lastUpdatedAt) {
            this.uuid = uuid;
            this.name = name;
            this.lastUpdatedAt = lastUpdatedAt;
        }
    }
}