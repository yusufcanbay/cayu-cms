package de.cayu.cms.core.setting.control;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import de.cayu.cms.core.common.Languages;

/**
 * Languages of the website. {@code views()} lists every language plus, where switched on, its easy-language
 * variant — in display order, e.g. {@code [de, de-x-easy, en]}.
 */
public record SiteLanguages(String defaultLanguage, List<String> languages, Set<String> easyLanguages) {

    public List<String> views() {
        final List<String> views = new ArrayList<>();
        for (final String language : this.languages) {
            views.add(language);
            if (this.easyLanguages.contains(language)) {
                views.add(Languages.easy(language));
            }
        }
        return views;
    }

    public boolean allows(final String view) {
        return this.views().contains(view);
    }
}
