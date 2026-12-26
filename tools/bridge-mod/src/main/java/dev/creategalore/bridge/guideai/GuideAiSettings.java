package dev.creategalore.bridge.guideai;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import org.slf4j.Logger;

/**
 * Where the Field Guide's voice keeps its settings and the server owner's Anthropic API key: a folder in the user
 * account that runs the server (%APPDATA%\create-galore on Windows, ~/.config/create-galore elsewhere), outside the
 * server folder, so the key is never in a world backup, a pack update, a crash report or a config that syncs to
 * clients. The updater's start prompt (tools/updater) writes both files; this reads them, and once moves a settings
 * file from before {@link #SETTINGS_VERSION} on to the newer defaults.
 */
public final class GuideAiSettings {
    private static final Logger LOG = LogUtils.getLogger();
    static final String PROPERTIES = "field-guide-ai.properties";
    static final String KEY_FILE = "anthropic.key";

    static final String MODEL = "claude-opus-5-6";
    static final int MAX_TOKENS = 64000;
    /**
     * The settings file's version. A file without one was written while Opus 5.5 was the default, so its model line says
     * claude-opus-5-5 whether or not anyone chose it. Such a file moves to the new default once and gets this version;
     * from then on whatever it says is the owner's choice. The updater writes the same number.
     */
    static final int SETTINGS_VERSION = 2;
    private static final String OLD_MODEL = "claude-opus-5-5";
    /** The max_tokens the updater used to write. */
    private static final String OLD_MAX_TOKENS = "16000";

    final String model;
    final String effort;
    final int maxTokens;
    final int dailyQuestions;
    final int cooldownSeconds;
    /** Questions all players together may ask per day: each can cost several API calls on the owner's key. */
    final int serverDailyQuestions;
    /** Permission level needed to ask (0: every player, 2: operators only). */
    final int minPermission;
    final boolean webSearch;
    final String apiUrl;
    /** Never logged, never sent anywhere but the x-api-key header to {@link #apiUrl}. */
    private final String key;

    private GuideAiSettings(Properties p, String key) {
        this.model = p.getProperty("model", MODEL).trim();
        this.effort = p.getProperty("effort", "medium").trim().toLowerCase(Locale.ROOT);
        this.maxTokens = intProperty(p, "max_tokens", MAX_TOKENS, 1024, 128000);
        this.dailyQuestions = intProperty(p, "daily_questions", 100, 1, 10000);
        this.cooldownSeconds = intProperty(p, "cooldown_seconds", 10, 0, 3600);
        this.serverDailyQuestions = intProperty(p, "server_daily_questions", 300, 1, 1_000_000);
        this.minPermission = intProperty(p, "min_permission", 0, 0, 4);
        this.webSearch = !"false".equalsIgnoreCase(p.getProperty("web_search", "true").trim());
        String url = p.getProperty("api_url", "https://api.anthropic.com").trim();
        this.apiUrl = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        this.key = key;
    }

    /** The settings a server without a properties file gets, with no key (the casebook's replay of the loop). */
    static GuideAiSettings defaults() {
        return new GuideAiSettings(new Properties(), "");
    }

    String key() {
        return key;
    }

    /** The settings folder; CREATE_GALORE_HOME overrides it (tests). The updater uses the same rule. */
    public static Path folder() {
        String home = System.getenv("CREATE_GALORE_HOME");
        if (home != null && !home.isBlank()) return Path.of(home);
        String appData = System.getenv("APPDATA");
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows") && appData != null && !appData.isBlank())
            return Path.of(appData, "create-galore");
        String xdg = System.getenv("XDG_CONFIG_HOME");
        Path base = xdg != null && !xdg.isBlank() ? Path.of(xdg) : Path.of(System.getProperty("user.home"), ".config");
        return base.resolve("create-galore");
    }

    /** The settings if the owner turned the voice on and saved a key, else null (the voice stays off). */
    static GuideAiSettings load() {
        Path dir = folder();
        Path props = dir.resolve(PROPERTIES);
        Path keyFile = dir.resolve(KEY_FILE);
        Properties p = new Properties();
        if (Files.isRegularFile(props)) {
            try (Reader r = Files.newBufferedReader(props, StandardCharsets.UTF_8)) {
                p.load(r);
            } catch (IOException e) {
                LOG.warn("Field Guide voice: couldn't read {} ({}), staying off", props, e.toString());
                return null;
            }
        }
        if (!"true".equalsIgnoreCase(p.getProperty("enabled", "false").trim())) return null;
        moveOn(p, props);
        String key;
        try {
            key = Files.isRegularFile(keyFile) ? Files.readString(keyFile, StandardCharsets.UTF_8).trim() : "";
        } catch (IOException e) {
            LOG.warn("Field Guide voice: couldn't read the key file ({}), staying off", e.getClass().getSimpleName());
            return null;
        }
        if (key.isEmpty() || key.contains("\n") || key.contains(" ")) {
            LOG.warn("Field Guide voice is turned on but {} is missing or not a single key; staying off", keyFile);
            return null;
        }
        warnIfShared(keyFile);
        GuideAiSettings settings = new GuideAiSettings(p, key);
        if (!keySafe(settings.apiUrl)) {
            LOG.warn("Field Guide voice: api_url in {} isn't an https:// address, so the key would travel unencrypted; staying off", props);
            return null;
        }
        return settings;
    }

    /** Takes a settings file from before {@link #SETTINGS_VERSION} on to the newer defaults, where it still has the old ones. */
    static void moveOn(Properties p, Path props) {
        if (p.containsKey("settings_version")) return;
        boolean model = OLD_MODEL.equals(p.getProperty("model", "").trim());
        boolean tokens = OLD_MAX_TOKENS.equals(p.getProperty("max_tokens", "").trim());
        if (model) p.setProperty("model", MODEL);
        if (tokens) p.setProperty("max_tokens", Integer.toString(MAX_TOKENS));
        if (model) LOG.info("Field Guide voice: the default model is now {} (it was {}). To go back, set model={} in {}",
                MODEL, OLD_MODEL, OLD_MODEL, props);
        try {
            List<String> lines = new ArrayList<>();
            for (String line : Files.readAllLines(props, StandardCharsets.UTF_8)) {
                String name = line.split("[=:]", 2)[0].trim();
                if (model && name.equals("model")) lines.add("model=" + MODEL);
                else if (tokens && name.equals("max_tokens")) lines.add("max_tokens=" + MAX_TOKENS);
                else lines.add(line.startsWith("#") ? line.replace("claude-sonnet-5-5", "claude-sonnet-5-6") : line);
            }
            lines.add("# Which defaults this file was written with. Leave it here: without it the model can move to a newer default.");
            lines.add("settings_version=" + SETTINGS_VERSION);
            // In place, so the file keeps its owner-only access list.
            Files.write(props, lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOG.warn("Field Guide voice: couldn't update {} ({}); using the new defaults from memory", props, e.toString());
        }
    }

    /** True for https://, or plain http:// only to this computer (a local proxy). Same rule as the updater's Net.keySafe. */
    static boolean keySafe(String base) {
        try {
            java.net.URI u = new java.net.URI(base);
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
            String host = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
            if (scheme.equals("https")) return !host.isEmpty();
            return scheme.equals("http") && (host.equals("localhost") || host.equals("127.0.0.1") || host.equals("[::1]") || host.equals("::1"));
        } catch (java.net.URISyntaxException e) {
            return false;
        }
    }

    private static void warnIfShared(Path keyFile) {
        try {
            Set<PosixFilePermission> perms = Files.getPosixFilePermissions(keyFile);
            if (perms.contains(PosixFilePermission.GROUP_READ) || perms.contains(PosixFilePermission.OTHERS_READ))
                LOG.warn("Field Guide voice: {} can be read by other accounts on this computer; run chmod 600 on it", keyFile);
        } catch (UnsupportedOperationException | IOException ignored) {
            // Windows: the updater gives the file an owner-only access list when it saves it.
        }
    }

    private static int intProperty(Properties p, String name, int fallback, int min, int max) {
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(p.getProperty(name, "").trim())));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    @Override
    public String toString() {
        return "GuideAiSettings[model=" + model + ", effort=" + effort + "]";
    }
}
