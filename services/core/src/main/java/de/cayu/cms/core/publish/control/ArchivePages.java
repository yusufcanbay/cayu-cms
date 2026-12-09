package de.cayu.cms.core.publish.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.quarkus.qute.RawString;
import io.quarkus.qute.Template;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ComponentSchema;
import de.cayu.cms.core.component.control.ComponentValidator;
import de.cayu.cms.core.component.control.Components;
import de.cayu.cms.core.content.control.BlockJson;

/**
 * The pages of past dates: an events block that shows the calendar and has "show past dates" switched on links to a page of its own with the dates
 * of the past year, the newest first ({@code …/archive/<page id>/}). Made with the website, every night too — a date moves there by itself and
 * leaves it after a year.
 */
@ApplicationScoped
public class ArchivePages {

    private static final String BLOCK_TEMPLATE = SiteRenderer.BLOCK_TEMPLATES + Components.EVENTS;
    private static final String HEADING = "heading";

    @Inject
    SiteThemes themes;

    @Inject
    SiteLayout layout;

    @Inject
    BlockTemplates blockTemplates;

    @Inject
    ComponentRegistry componentRegistry;

    @Inject
    ComponentValidator componentValidator;

    @Inject
    ObjectMapper objectMapper;

    /** Whether a block has a page of past dates: an events block showing the calendar, switched on. */
    static boolean wanted(final String type, final JsonNode data) {
        return Components.EVENTS.equals(type) && data != null && CalendarEvents.CALENDAR.equals(data.path(CalendarEvents.SOURCE).asText())
                && data.path(BlockTemplates.ARCHIVE).asBoolean();
    }

    void render(final SiteModel model, final String theme, final Template layout, final Map<String, byte[]> files) {
        final Template template = this.themes.template(theme, BLOCK_TEMPLATE);
        final Optional<ComponentSchema> schema = this.componentRegistry.find(Components.EVENTS);
        if (template == null || schema.isEmpty()) {
            return;
        }
        final SitePaths paths = SiteViews.paths(model);
        for (final SiteModel.PageView page : model.pages()) {
            int number = 0;
            for (final JsonNode block : page.blocks()) {
                final String type = block.path(BlockJson.TYPE).asText();
                if (!wanted(type, block.get(BlockJson.DATA))) {
                    continue;
                }
                number++;
                final String path = paths.archive(page.pageId(), number, page.view());
                try {
                    final String html = this.page(model, layout, template, schema.get(), page, block, path);
                    files.put(path.substring(1) + SiteRenderer.INDEX_HTML, html.getBytes(StandardCharsets.UTF_8));
                } catch (final RuntimeException exception) {
                    // as with a block: one broken page of past dates never takes the whole website down
                    Log.warnf("past dates of block '%s' could not be rendered, skipped (page %s): %s", block.path(BlockJson.ID).asText(), page.path(),
                            exception.getMessage());
                }
            }
        }
    }

    private String page(final SiteModel model, final Template layout, final Template template, final ComponentSchema schema, final SiteModel.PageView page,
                        final JsonNode block, final String path) {
        final ObjectNode data = this.componentValidator.prepareData(schema, block.get(BlockJson.DATA));
        final Locale locale = model.country().locale(page.htmlLang());
        final Map<String, Object> values = this.blockTemplates.archiveValues(data, model, page.view(), locale, page.path());
        final ObjectNode prepared = this.componentValidator.prepareOptions(schema, block.get(BlockJson.OPTIONS));
        final Map<String, Object> options = this.objectMapper.convertValue(prepared, BlockTemplates.MAP);
        final String body = this.blockTemplates.blockInstance(template, model, page.view(), page.htmlLang(), SiteRenderer.PUBLIC, values, options, true,
                false, 0).render();
        final List<RawString> blocks = new ArrayList<>();
        blocks.add(new RawString(body));
        return this.layout.layoutInstance(layout, model, page.view(), path, SiteRenderer.PUBLIC)
                .data(TemplateData.TITLE, title(page, data))
                .data(TemplateData.BLOCKS, blocks)
                .render();
    }

    /** "Past dates", with the heading of the block if it has one ("Past dates: Parents' evenings"). */
    private static String title(final SiteModel.PageView page, final ObjectNode data) {
        final String past = SiteTexts.messages(Languages.base(page.view())).eventsArchive();
        final JsonNode heading = data.path(HEADING);
        // as the template takes it (tr): the view, the easy one falls back to its language
        String text = heading.path(page.view()).asText("");
        if (text.isBlank() && Languages.isEasy(page.view())) {
            text = heading.path(Languages.base(page.view())).asText("");
        }
        if (text.isBlank()) {
            return past;
        }
        return past + ": " + text;
    }
}
