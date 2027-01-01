package de.cayu.cms.core.publish.control;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;

import de.cayu.cms.core.setting.boundary.DesignDto;

/**
 * The designs tried out in the design preview, not saved: the page made with one links its stylesheets with their version ({@code ?v=}), and
 * they are asked for by that version right after. Kept in memory only — one forgotten (many newer ones, a restart) shows the saved design
 * until the next choice.
 */
@ApplicationScoped
public class PreviewDesigns {

    /** Designs kept: the stylesheets are asked for within a second, so this is plenty for several people clicking through the choices at once. */
    static final int KEPT = 50;

    private final Map<String, DesignDto> byVersion = new LinkedHashMap<>();

    /** {@code version}: the one of the stylesheets made from this design (SiteLayout.assetVersion). */
    synchronized void keep(final String version, final DesignDto design) {
        // removed first, so a design chosen again counts as the newest
        this.byVersion.remove(version);
        this.byVersion.put(version, design);
        if (this.byVersion.size() > KEPT) {
            final String oldest = this.byVersion.keySet().iterator().next();
            this.byVersion.remove(oldest);
        }
    }

    /** Empty for the saved design (and without a version). */
    public synchronized Optional<DesignDto> find(final String version) {
        return Optional.ofNullable(this.byVersion.get(version));
    }
}
