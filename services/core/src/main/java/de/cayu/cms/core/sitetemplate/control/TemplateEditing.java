package de.cayu.cms.core.sitetemplate.control;

import tools.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.content.boundary.PageSummaryDto;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.form.boundary.FormDto;
import de.cayu.cms.core.form.control.FormService;
import de.cayu.cms.core.sitetemplate.boundary.SiteBasicsDto;

/**
 * A template opened to work on it (e.g. on a website kept to show templates to customers): the website becomes that
 * template, with its example basics, so it looks as it was saved. Nothing gets lost: the website as it was is kept
 * first — its own template brought up to date, or else a new template. The photos stay in the media.
 */
@ApplicationScoped
public class TemplateEditing {

    @Inject
    SiteTemplates siteTemplates;

    @Inject
    SiteTemplateExport siteTemplateExport;

    @Inject
    SiteTemplateService siteTemplateService;

    @Inject
    TemplateContent templateContent;

    @Inject
    CurrentTemplate currentTemplate;

    @Inject
    PageService pageService;

    @Inject
    FormService formService;

    /** What came of it: where the website as it was went ({@code kept}, null if it was empty) and the new website. */
    public record Opened(String kept, SiteTemplateService.Applied applied) {
    }

    /** {@code backupName}: the name of the new template the website is kept as when it belongs to none. */
    public Uni<Opened> open(final String key, final String backupName) {
        final JsonNode template = this.siteTemplates.find(key).orElseThrow(NotFoundException::new);
        final Uni<List<PageSummaryDto>> pages = this.pageService.findAll(null);
        return pages.flatMap(found -> {
            final Uni<String> kept = found.isEmpty() ? Uni.createFrom().nullItem() : this.kept(backupName);
            return kept.flatMap(keptKey -> this.replaced(found, key, template).map(applied -> new Opened(keptKey, applied)));
        }).invoke(opened -> Log.infof("site template %s opened to work on, website kept as %s", key, opened.kept()));
    }

    /** The website emptied and filled from the template in one transaction: with a faulty template it stays as it was, never empty. */
    @WithTransaction
    Uni<SiteTemplateService.Applied> replaced(final List<PageSummaryDto> pages, final String key, final JsonNode template) {
        final Uni<List<FormDto>> forms = this.formService.findAll();
        return forms.flatMap(found -> this.emptied(pages, found))
                .chain(() -> this.applied(key, template));
    }

    /** The website as it is: into its own template, else into a new one. */
    private Uni<String> kept(final String backupName) {
        final Uni<Optional<String>> current = this.currentTemplate.find();
        return current.flatMap(key -> {
            if (key.isPresent()) {
                final JsonNode own = this.siteTemplates.find(key.get()).orElseThrow();
                return this.siteTemplateExport.update(key.get(), own.path(TemplateJson.NAME).asString(), own.path(TemplateJson.DESCRIPTION).asString(""));
            }
            if (backupName == null || backupName.isBlank()) {
                return Uni.createFrom().failure(ApiErrors.badRequest("siteTemplate.backupNameMissing"));
            }
            return this.siteTemplateExport.save(backupName, "");
        });
    }

    /** No page and no form left (menus and the home page go with the pages). */
    private Uni<Void> emptied(final List<PageSummaryDto> pages, final List<FormDto> forms) {
        final Uni<Void> pagesGone = Multi.createFrom().iterable(pages)
                .onItem().transformToUniAndConcatenate(page -> this.pageService.delete(page.id()))
                .collect().last().replaceWithVoid();
        return pagesGone.chain(() -> Multi.createFrom().iterable(forms)
                .onItem().transformToUniAndConcatenate(form -> this.formService.delete(form.id()))
                .collect().last().replaceWithVoid());
    }

    /** The template with its example basics — as it looks in the preview. */
    private Uni<SiteTemplateService.Applied> applied(final String key, final JsonNode template) {
        final Map<String, String> example = this.templateContent.example(template);
        final String name = example.getOrDefault(ContactField.NAME.placeholder(), template.path(TemplateJson.NAME).asString(key));
        // forms need someone to send to: the example's address, else one that cannot be anybody's
        final String email = example.getOrDefault(ContactField.EMAIL.placeholder(), "vorlage@example.org");
        final SiteBasicsDto basics = new SiteBasicsDto(name, example.get(ContactField.STREET.placeholder()), example.get(ContactField.POSTAL_CODE.placeholder()),
                example.get(ContactField.CITY.placeholder()), example.get(ContactField.PHONE.placeholder()), email);
        return this.siteTemplateService.apply(key, basics);
    }
}
