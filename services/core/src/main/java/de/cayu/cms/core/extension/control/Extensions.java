package de.cayu.cms.core.extension.control;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.publish.control.FrameSettings;

/**
 * Other programs installed next to CaYu under the same domain (an extension of the server, not of CaYu): CaYu knows none of them. Each one that
 * wants an entry in the admin names it in {@code cayu.extensions} (environment {@code CAYU_EXTENSIONS}, set by its own Docker Compose file):
 * {@code Name|/path/} or {@code Name|/path/|icon} entries (icon: a name of the admin's icon set, else a link icon), several split by {@code ;} or on lines of
 * their own. Shown only while the frame for other programs is switched on — switched off, an extension is gone from the admin at once, and its sign-in check
 * answers no more (AuthCheckResource).
 */
@ApplicationScoped
public class Extensions {

    /** Between two entries: ";" or a new line (✓ {@code A|/a/;B|/b/}, one entry per line; ✗ {@code A|/a/, B|/b/}) — the same for the blocks (ExtensionBlocks). */
    static final String ENTRIES = "[;\\n]";
    /** Between the name and the address of an entry. */
    private static final String PARTS = "\\|";
    /** Name and address, and the icon if one is named: two or three parts. */
    private static final int PART_COUNT = 2;
    private static final int PART_COUNT_WITH_ICON = 3;
    /** The icon when none (or no valid one) is named: a link to another program. */
    public static final String DEFAULT_ICON = "external-link";
    /** An icon name of the admin's set (as "shopping-bag"), not too long. */
    static final int ICON_MAX = 40;
    /** A name fits in the side bar of the admin. */
    static final int NAME_MAX = 40;
    /** An address of the same website, not too long to read. */
    static final int PATH_MAX = 200;

    /** An entry in the admin: its name, the address it leads to (a path of the same website) and its icon. */
    public record Entry(String name, String href, String icon) {
    }

    @ConfigProperty(name = "cayu.extensions")
    Optional<String> configured;

    @Inject
    FrameSettings frameSettings;

    /** The entries for the admin — none while the frame for other programs is off. */
    public Uni<List<Entry>> shown() {
        final Uni<Boolean> enabled = this.frameSettings.enabled();
        return enabled.map(on -> {
            if (!on) {
                return List.of();
            }
            return parse(this.configured.orElse(""));
        });
    }

    /** Whether the frame for other programs is on: only then may an extension ask who is signed in. */
    public Uni<Boolean> open() {
        return this.frameSettings.enabled();
    }

    /** The entries of {@code text}; one that is not "name|/path/" is left out, with a warning (a typo must not open a strange link). */
    static List<Entry> parse(final String text) {
        final List<Entry> entries = new ArrayList<>();
        for (final String entry : text.split(ENTRIES)) {
            if (entry.isBlank()) {
                continue;
            }
            final String[] parts = entry.split(PARTS, -1);
            final boolean parts2or3 = parts.length == PART_COUNT || parts.length == PART_COUNT_WITH_ICON;
            if (!parts2or3 || !name(parts[0].strip()) || !path(parts[1].strip())) {
                Log.warnf("extension entry left out, not \"name|/path/\" or \"name|/path/|icon\": %s", entry.strip());
                continue;
            }
            String icon = DEFAULT_ICON;
            if (parts.length == PART_COUNT_WITH_ICON) {
                if (!iconName(parts[2].strip())) {
                    Log.warnf("extension entry left out, icon not a name like \"shopping-bag\": %s", entry.strip());
                    continue;
                }
                icon = parts[2].strip();
            }
            entries.add(new Entry(parts[0].strip(), parts[1].strip(), icon));
        }
        return entries;
    }

    private static boolean name(final String name) {
        return !name.isEmpty() && name.length() <= NAME_MAX && name.chars().noneMatch(Character::isISOControl);
    }

    /** An icon name: small letters, digits and "-" (✓ {@code shopping-bag}; ✗ {@code /b/}, {@code <svg>}). */
    private static boolean iconName(final String icon) {
        return !icon.isEmpty() && icon.length() <= ICON_MAX && icon.chars().allMatch(c -> c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '-');
    }

    /** A path of this website: starts with one slash (✓ {@code /shop/admin/}; ✗ {@code //other.org}, {@code https://…}, {@code javascript:}). */
    private static boolean path(final String path) {
        if (!path.startsWith("/") || path.startsWith("//") || path.length() > PATH_MAX) {
            return false;
        }
        return path.chars().allMatch(c -> Character.isLetterOrDigit(c) && c < 128 || c == '/' || c == '-' || c == '_' || c == '.');
    }
}
