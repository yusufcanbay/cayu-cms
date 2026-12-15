package de.cayu.cms.core.footer.control;

import java.util.Set;

/** Addresses under which websites usually keep their legal notice and privacy policy — to find those pages among others. */
public final class LegalSlugs {

    /** Legal notice (German "Impressum"). */
    public static final Set<String> IMPRINT = Set.of("impressum", "imprint", "legal-notice");
    /** Privacy policy. */
    public static final Set<String> PRIVACY = Set.of("datenschutz", "datenschutzerklaerung", "privacy", "privacy-policy");

    private LegalSlugs() {
    }

    /** One of the two. */
    public static boolean isLegal(final String slug) {
        return IMPRINT.contains(slug) || PRIVACY.contains(slug);
    }
}
