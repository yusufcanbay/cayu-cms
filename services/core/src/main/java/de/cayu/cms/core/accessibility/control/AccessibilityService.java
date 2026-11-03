package de.cayu.cms.core.accessibility.control;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.accessibility.boundary.PageHintsDto;
import de.cayu.cms.core.content.boundary.PageSummaryDto;
import de.cayu.cms.core.content.boundary.TranslationDto;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.publish.control.SiteGenerator;
import de.cayu.cms.core.setting.control.SiteSettingsService;

/** The accessibility hints of a page (for the editor and before publishing) and of the whole website (overview). */
@ApplicationScoped
public class AccessibilityService {

    @Inject
    SiteGenerator siteGenerator;

    @Inject
    PageService pageService;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    AccessibilityWords accessibilityWords;

    /** The hints of the draft of one page in one view — the view must be one of the page's. */
    public Uni<List<AccessibilityHint>> forPage(final UUID pageId, final String view) {
        final Uni<String> html = this.pageService.requireView(pageId, view)
                .flatMap(_ -> this.siteGenerator.forCheck(pageId, view));
        return html.flatMap(rendered -> this.accessibilityWords.forViews(List.of(view))
                .map(words -> rendered == null ? List.of() : AccessibilityCheck.of(rendered, view, words.get(view))));
    }

    /** Every page in every view switched on for the website — also those without hints, so the overview is complete. */
    @WithSession
    public Uni<List<PageHintsDto>> forSite() {
        final Uni<List<String>> views = this.siteSettingsService.languages().map(languages -> languages.views());
        return views.flatMap(switchedOn -> this.accessibilityWords.forViews(switchedOn)
                .flatMap(words -> this.pageService.findAll(null)
                        .flatMap(pages -> Multi.createFrom().iterable(this.pageViews(pages, switchedOn))
                                .onItem().transformToUniAndConcatenate(page -> this.hintsOf(page, words.get(page.view())))
                                .collect().asList())));
    }

    private List<PageHintsDto> pageViews(final List<PageSummaryDto> pages, final List<String> switchedOn) {
        final List<PageHintsDto> pageViews = new ArrayList<>();
        for (final PageSummaryDto page : pages) {
            for (final String view : switchedOn) {
                final TranslationDto translation = page.translations().get(view);
                if (translation != null) {
                    pageViews.add(new PageHintsDto(page.id(), page.type(), view, translation.title(), translation.slug(), List.of()));
                }
            }
        }
        return pageViews;
    }

    private Uni<PageHintsDto> hintsOf(final PageHintsDto page, final AccessibilityWords.Words words) {
        final Uni<String> html = this.siteGenerator.forCheck(page.pageId(), page.view());
        return html.map(rendered -> {
            final List<AccessibilityHint> hints = rendered == null ? List.of() : AccessibilityCheck.of(rendered, page.view(), words);
            return new PageHintsDto(page.pageId(), page.type(), page.view(), page.title(), page.slug(), hints);
        });
    }
}
