package burp.techstackrecorder.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A recorded target (host, with optional scheme/port context) and the
 * technologies last observed for it.
 */
public final class TargetRecord {

    private final String target;
    private final List<Technology> technologies;
    private long lastScannedEpochMillis;
    private String sourceUrl;

    public TargetRecord(String target) {
        this.target = target;
        this.technologies = new ArrayList<>();
        this.lastScannedEpochMillis = Instant.now().toEpochMilli();
    }

    public String getTarget() {
        return target;
    }

    public List<Technology> getTechnologies() {
        return technologies;
    }

    public void setTechnologies(List<Technology> newTechnologies) {
        technologies.clear();
        technologies.addAll(newTechnologies);
    }

    public long getLastScannedEpochMillis() {
        return lastScannedEpochMillis;
    }

    public void setLastScannedEpochMillis(long value) {
        this.lastScannedEpochMillis = value;
    }

    public String getSourceUrl() {
        return sourceUrl;
    }

    public void setSourceUrl(String sourceUrl) {
        this.sourceUrl = sourceUrl;
    }

    public String getLastScannedDisplay() {
        return Instant.ofEpochMilli(lastScannedEpochMillis).toString();
    }

    /**
     * One row per technology for table rendering convenience, keyed by
     * display label to avoid duplicate rows for the same name+version.
     */
    public Map<String, Technology> technologiesByLabel() {
        Map<String, Technology> map = new LinkedHashMap<>();
        for (Technology t : technologies) {
            map.put(t.getDisplayLabel(), t);
        }
        return map;
    }
}
