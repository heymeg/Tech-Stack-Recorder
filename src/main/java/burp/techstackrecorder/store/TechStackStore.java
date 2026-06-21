package burp.techstackrecorder.store;

import burp.api.montoya.logging.Logging;
import burp.techstackrecorder.json.Json;
import burp.techstackrecorder.model.TargetRecord;
import burp.techstackrecorder.model.Technology;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Loads and saves {@link TargetRecord} entries to a local JSON file.
 *
 * All access to the in-memory map and the backing file goes through a
 * {@link ReentrantReadWriteLock} so that lookups triggered from the GUI
 * thread and writes triggered from background lookup threads never race
 * (BApp Store criterion: protect shared data structures with locks and
 * avoid deadlocks).
 */
public final class TechStackStore {

    private volatile Path filePath;
    private final Logging logging;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final Map<String, TargetRecord> recordsByTarget = new LinkedHashMap<>();

    public TechStackStore(Path filePath, Logging logging) {
        this.filePath = filePath;
        this.logging = logging;
        load();
    }

    public Path getFilePath() {
        return filePath;
    }

    public void upsert(TargetRecord record) {
        lock.writeLock().lock();
        try {
            recordsByTarget.put(normalizeKey(record.getTarget()), record);
            persist();
        } finally {
            lock.writeLock().unlock();
        }
    }

    public List<TargetRecord> getAll() {
        lock.readLock().lock();
        try {
            return new ArrayList<>(recordsByTarget.values());
        } finally {
            lock.readLock().unlock();
        }
    }

    public TargetRecord get(String target) {
        lock.readLock().lock();
        try {
            return recordsByTarget.get(normalizeKey(target));
        } finally {
            lock.readLock().unlock();
        }
    }

    public boolean remove(String target) {
        lock.writeLock().lock();
        try {
            boolean removed = recordsByTarget.remove(normalizeKey(target)) != null;
            if (removed) {
                persist();
            }
            return removed;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Removes a single technology from a target's recorded tech stack,
     * identified by its display label (e.g. "core-js 3.37.1"), without
     * touching the rest of that target's stack. If this was the target's
     * only recorded technology, the whole target record is removed too,
     * since an empty record isn't useful to keep around.
     *
     * @return true if a matching technology was found and removed
     */
    public boolean removeTechnology(String target, String technologyDisplayLabel) {
        lock.writeLock().lock();
        try {
            TargetRecord record = recordsByTarget.get(normalizeKey(target));
            if (record == null) {
                return false;
            }
            List<Technology> remaining = new ArrayList<>(record.getTechnologies());
            boolean removed = remaining.removeIf(t -> t.getDisplayLabel().equals(technologyDisplayLabel));
            if (!removed) {
                return false;
            }
            if (remaining.isEmpty()) {
                recordsByTarget.remove(normalizeKey(target));
            } else {
                record.setTechnologies(remaining);
            }
            persist();
            return true;
        } finally {
            lock.writeLock().unlock();
        }
    }

    public void clearAll() {
        lock.writeLock().lock();
        try {
            recordsByTarget.clear();
            persist();
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Reload from disk, e.g. after the user changes the storage file path. */
    public void reload() {
        lock.writeLock().lock();
        try {
            recordsByTarget.clear();
            load();
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Repoints this store at a different storage file. This is a clean
     * switch, like opening a different database file: whatever was
     * previously loaded in memory is discarded (it's still safely on disk
     * at the old path, untouched) and the new file's contents are loaded
     * in its place. Records are never merged across files, so users can
     * rely on different storage files staying fully independent - e.g. one
     * file per engagement or client.
     */
    public void changeFilePath(Path newFilePath) {
        lock.writeLock().lock();
        try {
            this.filePath = newFilePath;
            recordsByTarget.clear();
            load();
        } finally {
            lock.writeLock().unlock();
        }
    }

    private static String normalizeKey(String target) {
        return target == null ? "" : target.trim().toLowerCase();
    }

    // ---------------------------------------------------------------
    // Persistence
    // ---------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private void load() {
        try {
            if (!Files.exists(filePath)) {
                return;
            }
            String content = Files.readString(filePath, StandardCharsets.UTF_8);
            if (content.isBlank()) {
                return;
            }
            Object parsed = Json.parse(content);
            if (!(parsed instanceof Map<?, ?> root)) {
                return;
            }
            Object targetsObj = root.get("targets");
            if (!(targetsObj instanceof List<?> targets)) {
                return;
            }
            for (Object entryObj : targets) {
                if (!(entryObj instanceof Map<?, ?> entry)) {
                    continue;
                }
                TargetRecord record = recordFromJson((Map<String, Object>) entry);
                if (record != null) {
                    recordsByTarget.put(normalizeKey(record.getTarget()), record);
                }
            }
        } catch (IOException e) {
            logging.logToError("Tech Stack Recorder: failed to load storage file " + filePath + ": " + e.getMessage());
        } catch (RuntimeException e) {
            logging.logToError("Tech Stack Recorder: storage file " + filePath + " is corrupt or unreadable: " + e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private TargetRecord recordFromJson(Map<String, Object> entry) {
        Object targetObj = entry.get("target");
        if (targetObj == null) {
            return null;
        }
        TargetRecord record = new TargetRecord(String.valueOf(targetObj));
        Object lastScanned = entry.get("lastScannedEpochMillis");
        if (lastScanned instanceof Number n) {
            record.setLastScannedEpochMillis(n.longValue());
        }
        Object sourceUrl = entry.get("sourceUrl");
        if (sourceUrl != null) {
            record.setSourceUrl(String.valueOf(sourceUrl));
        }
        Object techsObj = entry.get("technologies");
        if (techsObj instanceof List<?> techs) {
            List<Technology> technologies = new ArrayList<>();
            for (Object techObj : techs) {
                if (techObj instanceof Map<?, ?> techMap) {
                    technologies.add(technologyFromJson((Map<String, Object>) techMap));
                }
            }
            record.setTechnologies(technologies);
        }
        return record;
    }

    private Technology technologyFromJson(Map<String, Object> map) {
        String slug = stringOrNull(map.get("slug"));
        String name = stringOrNull(map.get("name"));
        List<String> versions = stringList(map.get("versions"));
        List<String> categories = stringList(map.get("categories"));
        Long confirmedAt = null;
        Object confirmedAtObj = map.get("confirmedAt");
        if (confirmedAtObj instanceof Number n) {
            confirmedAt = n.longValue();
        }
        return new Technology(slug, name, versions, categories, confirmedAt);
    }

    private static String stringOrNull(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private static List<String> stringList(Object o) {
        List<String> result = new ArrayList<>();
        if (o instanceof List<?> list) {
            for (Object item : list) {
                if (item != null) {
                    result.add(String.valueOf(item));
                }
            }
        }
        return result;
    }

    private void persist() {
        try {
            Path parent = filePath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }

            List<Map<String, Object>> targetsJson = new ArrayList<>();
            for (TargetRecord record : recordsByTarget.values()) {
                targetsJson.add(recordToJson(record));
            }
            Map<String, Object> root = new LinkedHashMap<>();
            root.put("version", 1);
            root.put("targets", targetsJson);

            String json = Json.write(root);

            // Write atomically: write to a temp file then move, so a crash
            // mid-write never corrupts the existing data file.
            Path tempFile = filePath.resolveSibling(filePath.getFileName().toString() + ".tmp");
            Files.writeString(tempFile, json, StandardCharsets.UTF_8);
            Files.move(tempFile, filePath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            logging.logToError("Tech Stack Recorder: failed to save storage file " + filePath + ": " + e.getMessage());
        } catch (RuntimeException e) {
            // Defensive: never let a persistence failure escape onto a Burp callback thread.
            logging.logToError("Tech Stack Recorder: unexpected error saving storage file: " + e.getMessage());
        }
    }

    private Map<String, Object> recordToJson(TargetRecord record) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("target", record.getTarget());
        map.put("lastScannedEpochMillis", record.getLastScannedEpochMillis());
        if (record.getSourceUrl() != null) {
            map.put("sourceUrl", record.getSourceUrl());
        }
        List<Map<String, Object>> techsJson = new ArrayList<>();
        for (Technology tech : record.getTechnologies()) {
            techsJson.add(technologyToJson(tech));
        }
        map.put("technologies", techsJson);
        return map;
    }

    private Map<String, Object> technologyToJson(Technology tech) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("slug", tech.getSlug());
        map.put("name", tech.getName());
        map.put("versions", tech.getVersions());
        map.put("categories", tech.getCategories());
        if (tech.getConfirmedAt() != null) {
            map.put("confirmedAt", tech.getConfirmedAt());
        }
        return map;
    }
}
