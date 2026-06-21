package burp.techstackrecorder.model;

import java.util.List;
import java.util.Objects;

/**
 * A single technology detected on a target, kept as distinctive as the
 * upstream data allows - e.g. "core-js 3.37.1" rather than just "core-js".
 */
public final class Technology {

    private final String slug;
    private final String name;
    private final List<String> versions;
    private final List<String> categories;
    private final Long confirmedAt;

    public Technology(String slug, String name, List<String> versions, List<String> categories, Long confirmedAt) {
        this.slug = slug == null ? "" : slug;
        this.name = name == null ? "" : name;
        this.versions = versions == null ? List.of() : List.copyOf(versions);
        this.categories = categories == null ? List.of() : List.copyOf(categories);
        this.confirmedAt = confirmedAt;
    }

    public String getSlug() {
        return slug;
    }

    public String getName() {
        return name;
    }

    public List<String> getVersions() {
        return versions;
    }

    public List<String> getCategories() {
        return categories;
    }

    public Long getConfirmedAt() {
        return confirmedAt;
    }

    /**
     * The most specific version string available, or null if unknown.
     * Wappalyzer can occasionally report more than one version candidate;
     * the first is the most confident match.
     */
    public String getPrimaryVersion() {
        if (versions.isEmpty()) {
            return null;
        }
        return versions.get(0);
    }

    /**
     * Display label combining name and version, e.g. "core-js 3.37.1".
     * Falls back to just the name when no version is known.
     */
    public String getDisplayLabel() {
        String version = getPrimaryVersion();
        if (version == null || version.isBlank()) {
            return name;
        }
        return name + " " + version;
    }

    public String getCategoriesDisplay() {
        return String.join(", ", categories);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Technology)) return false;
        Technology that = (Technology) o;
        return slug.equals(that.slug) && versions.equals(that.versions);
    }

    @Override
    public int hashCode() {
        return Objects.hash(slug, versions);
    }

    @Override
    public String toString() {
        return getDisplayLabel();
    }
}
