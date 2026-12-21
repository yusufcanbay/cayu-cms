package de.cayu.cms.core.update.control;

import java.util.Comparator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A released version as scripts/release.sh tags it: v&lt;major&gt;.&lt;minor&gt;.&lt;patch&gt;. A fix changes only the patch. */
public record Release(int major, int minor, int patch) implements Comparable<Release> {

    /** A tag of a version: ✓ v0.1.0, v1.12.3 ✗ v0.1, 0.1.0, v0.2.0-rc1, 1d3c0d37 (a commit between versions). */
    private static final Pattern TAG = Pattern.compile("^v(\\d{1,9})\\.(\\d{1,9})\\.(\\d{1,9})$");
    private static final Comparator<Release> ORDER = Comparator.comparingInt(Release::major).thenComparingInt(Release::minor).thenComparingInt(Release::patch);

    /** The version of a tag, null for anything else (a commit, an empty line). */
    public static Release of(final String tag) {
        if (tag == null) {
            return null;
        }
        final Matcher matcher = TAG.matcher(tag.strip());
        if (!matcher.matches()) {
            return null;
        }
        final int major = 1;
        final int minor = 2;
        final int patch = 3;
        return new Release(Integer.parseInt(matcher.group(major)), Integer.parseInt(matcher.group(minor)), Integer.parseInt(matcher.group(patch)));
    }

    /** Only fixes from this version to {@code newer}: the same major and minor (0.1.0 → 0.1.4 ✓, 0.1.4 → 0.2.0 ✗). */
    public boolean sameSeries(final Release newer) {
        return this.major == newer.major && this.minor == newer.minor;
    }

    @Override
    public int compareTo(final Release other) {
        return ORDER.compare(this, other);
    }

    @Override
    public String toString() {
        return "v" + this.major + "." + this.minor + "." + this.patch;
    }
}
