package burp.techstackrecorder.settings;

import burp.api.montoya.persistence.Preferences;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Wraps Burp's global Java preference store so the Wappalyzer API key and
 * storage file location are configured by the user in the extension's UI
 * tab, and survive across Burp Suite restarts
 * and across different Burp projects.
 */
public final class Settings {

    private static final String KEY_API_KEY = "techStackRecorder.wappalyzer.apiKey";
    private static final String KEY_STORAGE_PATH = "techStackRecorder.storage.filePath";
    private static final String KEY_LIVE_LOOKUP = "techStackRecorder.wappalyzer.liveLookup";

    private final Preferences preferences;

    public Settings(Preferences preferences) {
        this.preferences = preferences;
    }

    public String getApiKey() {
        String value = preferences.getString(KEY_API_KEY);
        return value == null ? "" : value;
    }

    public void setApiKey(String apiKey) {
        preferences.setString(KEY_API_KEY, apiKey == null ? "" : apiKey.trim());
    }

    public boolean hasApiKey() {
        return !getApiKey().isBlank();
    }

    public boolean isLiveLookupEnabled() {
        Boolean value = preferences.getBoolean(KEY_LIVE_LOOKUP);
        return value != null && value;
    }

    public void setLiveLookupEnabled(boolean enabled) {
        preferences.setBoolean(KEY_LIVE_LOOKUP, enabled);
    }

    /**
     * Where the tech-stack records are persisted as a local JSON file.
     * Defaults to a file in the user's home directory so it survives
     * across Burp projects unless the user points it elsewhere.
     */
    public Path getStorageFilePath() {
        String value = preferences.getString(KEY_STORAGE_PATH);
        if (value == null || value.isBlank()) {
            return defaultStorageFilePath();
        }
        return Paths.get(value);
    }

    public void setStorageFilePath(Path path) {
        preferences.setString(KEY_STORAGE_PATH, path.toAbsolutePath().toString());
    }

    public static Path defaultStorageFilePath() {
        String home = System.getProperty("user.home", ".");
        return Paths.get(home, ".burp-tech-stack-recorder", "tech-stack-records.json");
    }
}
