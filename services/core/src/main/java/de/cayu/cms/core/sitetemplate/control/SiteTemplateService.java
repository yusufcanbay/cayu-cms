package de.cayu.cms.core.sitetemplate.control;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.FieldKind;
import de.cayu.cms.core.component.control.FieldSchema;
import de.cayu.cms.core.content.boundary.PageCreateDto;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.boundary.TranslationDto;
import de.cayu.cms.core.content.boundary.ViewStateDto;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.form.boundary.FormSaveDto;
import de.cayu.cms.core.form.control.FormService;
import de.cayu.cms.core.media.control.MediaService;
import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.navigation.control.MenuService;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.setting.boundary.HomePageDto;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.sitetemplate.boundary.SiteBasicsDto;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * Applies a whole website to start from — only to an empty one (no pages yet), so nothing gets overwritten. What was
 * typed before (name, address, phone, mail) goes into the {@code [[…]]} at once; the rest stays to be filled in. Nothing
 * goes online yet — first the legal notice and the privacy policy (see {@link SiteLaunch}). In one transaction: all or
 * nothing.
 */
@ApplicationScoped
public class SiteTemplateService {

    /** Fields whose value must be one of a kind (a phone number …): a placeholder left there is dropped, not saved. */
    private static final Set<FieldKind> TYPED = Set.of(FieldKind.PHONE, FieldKind.EMAIL, FieldKind.URL, FieldKind.TIME,
            FieldKind.DATE, FieldKind.NUMBER);
    private static final String TEMPLATE_LANGUAGE = "de";

    @Inject
    SiteTemplates siteTemplates;

    @Inject
    ComponentRegistry componentRegistry;

    @Inject
    PageRepository pageRepository;

    @Inject
    PageService pageService;

    @Inject
    MediaService mediaService;

    @Inject
    FormService formService;

    @Inject
    MenuService menuService;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    ObjectMapper objectMapper;

    @Inject
    SiteLaunch siteLaunch;

    /** What came of it: the pages, and those that stay offline until their {@code [[…]]} are filled in. */
    public record Applied(int pages, List<String> toFillIn) {
    }

    /** A website can start from a template while it has no page yet. */
    public Uni<Boolean> available() {
        return Panache.withSession(() -> this.pageRepository.count()).map(count -> count == 0);
    }

    public Uni<Applied> apply(final String key, final SiteBasicsDto basics) {
        final JsonNode template = this.siteTemplates.find(key).orElseThrow(NotFoundException::new);
        return Panache.withTransaction(() -> this.pageRepository.count()
                .invoke(count -> {
                    if (count > 0) {
                        throw ApiErrors.conflict("siteTemplate.notEmpty");
                    }
                })
                .flatMap(ignored -> this.siteSettingsService.getSite())
                .flatMap(site -> this.build(key, this.filledIn(template, basics), basics, site)))
                .invoke(applied -> Log.infof("site template %s applied: %d pages, %d to fill in", key, applied.pages(), applied.toFillIn().size()));
    }

    private Uni<Applied> build(final String key, final JsonNode template, final SiteBasicsDto basics, final SiteSettingsDto site) {
        final String language = site.defaultLanguage();
        final Map<String, String> ids = new HashMap<>();
        final Uni<Void> media = this.inOrder(template.path("media"), photo -> this.mediaService
                .create(this.siteTemplates.bytes(key, photo.path("file").asText()), photo.path("file").asText(),
                        Map.of(language, photo.path("alt").asText()))
                .invoke(created -> ids.put("$media:" + photo.path("key").asText(), created.id().toString())));
        final Uni<Void> forms = this.inOrder(template.path("forms"), form -> this.formService
                .create(new FormSaveDto(form.path("name").asText(), basics.email().strip(), this.inLanguage(form.path("definition"), language)))
                .invoke(created -> ids.put("$form:" + form.path("key").asText(), created.id().toString())));
        final List<String> toFillIn = new ArrayList<>();
        final Map<String, UUID> pages = new LinkedHashMap<>();
        // nothing goes online yet: first the legal notice and the privacy policy (SiteLaunch)
        final List<UUID> legal = new ArrayList<>();
        final Uni<Void> created = this.inOrder(template.path("pages"), page -> this.page(page, ids, language)
                .invoke(saved -> {
                    pages.put(page.path("key").asText(), saved.id());
                    if (page.path("legal").asBoolean(false)) {
                        legal.add(saved.id());
                    }
                    if (!this.complete(saved, language)) {
                        toFillIn.add(page.path("title").asText());
                    }
                }));
        return media
                .chain(() -> forms)
                .chain(() -> created)
                .chain(() -> this.consentPages(template, ids, pages))
                .chain(() -> this.menu(Menu.MAIN, template, pages, language))
                .chain(() -> this.menu(Menu.FOOTER, template, pages, language))
                .chain(() -> this.siteSettingsService.saveHomePage(new HomePageDto(pages.get(template.path("home").asText()))))
                .chain(() -> this.siteSettingsService.saveSite(new SiteSettingsDto(basics.name().strip(), language, site.languages(), site.easyLanguages())))
                .chain(() -> this.siteSettingsService.saveDesign(this.design(template.path("design"))))
                .chain(() -> this.siteLaunch.waitFor(legal))
                .map(ignored -> new Applied(pages.size(), toFillIn));
    }

    private boolean complete(final PageDto saved, final String language) {
        final ViewStateDto view = saved.views() == null ? null : saved.views().get(language);
        return view != null && view.missing().isEmpty();
    }

    /** A page of the template — its own blocks, or one of the page templates (legal notice, privacy …). */
    private Uni<PageDto> page(final JsonNode page, final Map<String, String> ids, final String language) {
        final TranslationDto title = new TranslationDto(page.path("slug").asText(), page.path("title").asText(),
                page.path("description").asText(null));
        final PageType kind = PageType.valueOf(page.path("type").asText("PAGE"));
        if (page.hasNonNull("template")) {
            return this.pageService.create(new PageCreateDto(kind, Map.of(language, title), null, page.path("template").asText()));
        }
        final ArrayNode blocks = (ArrayNode) this.inLanguage(this.resolved(page.path("blocks").deepCopy(), ids), language);
        blocks.forEach(block -> this.withoutTypedPlaceholders(block));
        final TranslationDto translation = new TranslationDto(page.path("slug").asText(), page.path("title").asText(),
                page.path("description").asText(null));
        final ObjectNode content = this.objectMapper.createObjectNode();
        content.set("blocks", blocks);
        final PageType type = PageType.valueOf(page.path("type").asText("PAGE"));
        return this.pageService.create(new PageCreateDto(type, Map.of(language, translation), content, null));
    }

    /** The privacy page a form links in its consent — made after the forms, so set once the pages are there. */
    private Uni<Void> consentPages(final JsonNode template, final Map<String, String> ids, final Map<String, UUID> pages) {
        return this.inOrder(template.path("forms"), form -> {
            final UUID privacy = pages.get(form.path("consentPage").asText());
            if (privacy == null) {
                return Uni.createFrom().voidItem();
            }
            final UUID formId = UUID.fromString(ids.get("$form:" + form.path("key").asText()));
            return this.formService.findById(formId).flatMap(saved -> {
                final ObjectNode definition = saved.definition().deepCopy();
                definition.put("consentPageId", privacy.toString());
                return this.formService.update(formId, new FormSaveDto(saved.name(), saved.recipientEmail(), definition));
            });
        });
    }

    private Uni<Void> menu(final Menu menu, final JsonNode template, final Map<String, UUID> pages, final String language) {
        final List<MenuItemDto> items = new ArrayList<>();
        for (final JsonNode entry : template.path("menus").path(menu.name())) {
            final UUID pageId = pages.get(entry.path("page").asText());
            if (pageId != null) {
                items.add(new MenuItemDto(Map.of(language, entry.path("label").asText()), pageId, null,
                        entry.path("sub").asBoolean(false), entry.path("icon").asText(null)));
            }
        }
        return this.menuService.replace(menu, items).replaceWithVoid();
    }

    /** The template's look on top of the default one. */
    private DesignDto design(final JsonNode given) {
        final DesignDto base = DesignDto.DEFAULT;
        return new DesignDto(given.path("color").asText(base.color()), given.path("scheme").asText(base.scheme()),
                given.path("corners").asText(base.corners()), given.path("font").asText(base.font()), given.path("nav").asText(base.nav()),
                null, true, given.path("theme").asText(base.theme()), null, null, given.path("background").asText(base.background()),
                null, given.path("portraits").asText(base.portraits()));
    }

    /** The typed basics in their {@code [[…]]} — as JSON text, so a name with quotes stays a name. */
    private JsonNode filledIn(final JsonNode template, final SiteBasicsDto basics) {
        final Map<String, String> values = new LinkedHashMap<>();
        values.put("[[Name]]", basics.name());
        values.put("[[Straße und Hausnummer]]", basics.street());
        values.put("[[PLZ]]", basics.postalCode());
        values.put("[[Ort]]", basics.city());
        values.put("[[Telefon]]", basics.phone());
        values.put("[[E-Mail]]", basics.email());
        try {
            String json = this.objectMapper.writeValueAsString(template);
            for (final Map.Entry<String, String> value : values.entrySet()) {
                if (value.getValue() != null && !value.getValue().isBlank()) {
                    final String quoted = this.objectMapper.writeValueAsString(value.getValue().strip());
                    json = json.replace(value.getKey(), quoted.substring(1, quoted.length() - 1));
                }
            }
            return this.objectMapper.readTree(json);
        } catch (final JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** {@code "$media:hero"} → the id of the photo, {@code "$form:contact"} → the id of the form. */
    private JsonNode resolved(final JsonNode node, final Map<String, String> ids) {
        if (node.isTextual() && ids.containsKey(node.asText())) {
            return this.objectMapper.getNodeFactory().textNode(ids.get(node.asText()));
        }
        if (node.isObject()) {
            final ObjectNode object = (ObjectNode) node;
            object.properties().forEach(entry -> entry.setValue(this.resolved(entry.getValue(), ids)));
        } else if (node.isArray()) {
            final ArrayNode array = (ArrayNode) node;
            for (int i = 0; i < array.size(); i++) {
                array.set(i, this.resolved(array.get(i), ids));
            }
        }
        return node;
    }

    /** Texts are written in German ({@code {"de": …}}); a website with another main language gets them there. */
    private JsonNode inLanguage(final JsonNode node, final String language) {
        if (language.equals(TEMPLATE_LANGUAGE)) {
            return node;
        }
        if (node.isObject()) {
            final ObjectNode object = (ObjectNode) node;
            if (object.size() == 1 && object.has(TEMPLATE_LANGUAGE)) {
                object.set(language, object.remove(TEMPLATE_LANGUAGE));
            }
            object.properties().forEach(entry -> this.inLanguage(entry.getValue(), language));
        } else if (node.isArray()) {
            node.forEach(item -> this.inLanguage(item, language));
        }
        return node;
    }

    /** A phone number, mail address … not typed in yet: left out (the field stays empty), never saved as "[[…]]". */
    private void withoutTypedPlaceholders(final JsonNode block) {
        this.componentRegistry.find(block.path("type").asText()).ifPresent(schema -> {
            if (block.path("data").isObject()) {
                this.withoutTypedPlaceholders(schema.fields(), (ObjectNode) block.path("data"));
            }
        });
    }

    private void withoutTypedPlaceholders(final Map<String, FieldSchema> fields, final ObjectNode data) {
        final Iterator<Map.Entry<String, JsonNode>> entries = data.properties().iterator();
        while (entries.hasNext()) {
            final Map.Entry<String, JsonNode> entry = entries.next();
            final FieldSchema field = fields.get(entry.getKey());
            if (field == null) {
                continue;
            }
            if (field.kind() == FieldKind.LIST && entry.getValue().isArray()) {
                entry.getValue().forEach(item -> {
                    if (item.isObject()) {
                        this.withoutTypedPlaceholders(field.fields(), (ObjectNode) item);
                    }
                });
            } else if (TYPED.contains(field.kind()) && entry.getValue().toString().contains("[[")) {
                entries.remove();
            }
        }
    }

    /** One after another (the order of pages and menu entries matters, and they share the transaction). */
    private Uni<Void> inOrder(final JsonNode items, final Function<JsonNode, Uni<?>> step) {
        final List<JsonNode> list = new ArrayList<>();
        items.forEach(list::add);
        return Multi.createFrom().iterable(list).onItem().transformToUniAndConcatenate(step).collect().last().replaceWithVoid();
    }
}
