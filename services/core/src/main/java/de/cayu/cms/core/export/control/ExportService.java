package de.cayu.cms.core.export.control;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;

import de.cayu.cms.core.component.control.ContentSteps;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.control.PageRevisionRepository;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageRevision;
import de.cayu.cms.core.form.control.FormRepository;
import de.cayu.cms.core.form.control.FormTargetRepository;
import de.cayu.cms.core.form.control.FormWebhookRepository;
import de.cayu.cms.core.form.entity.Form;
import de.cayu.cms.core.form.entity.FormTarget;
import de.cayu.cms.core.media.control.MediaRepository;
import de.cayu.cms.core.media.control.MediaStorage;
import de.cayu.cms.core.media.entity.Media;
import de.cayu.cms.core.navigation.control.MenuItemRepository;
import de.cayu.cms.core.navigation.entity.MenuItem;
import de.cayu.cms.core.pinboard.entity.PinboardNote;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;
import de.cayu.cms.core.template.control.PageTemplateRepository;
import de.cayu.cms.core.template.entity.PageTemplate;

/**
 * Everything the people of a website made, as one ZIP in an open format — so nobody is bound to CaYu:
 * {@code content.json} (pages with all language views, menus, forms, settings, own templates, media information, the calendar),
 * {@code media/<id>/<file>} (the originals) and {@code LIESMICH.txt}. Earlier versions of the pages only when asked for: they can hold what was
 * deleted on purpose (an old phone number, a person who left) — not for a file given to others. Not included: people, passkeys, the log, the
 * mail server and other settings of this server, the addresses and secrets of webhooks — access data does not belong in a file. A full backup of a server is
 * {@code scripts/docker.sh backup}.
 */
@ApplicationScoped
public class ExportService {

    /**
     * The edition of the format of content.json (ExportJson; described in the README below) — a name changed → raise it. 9: the registration of a date
     * may have {@code "waitlist"} (ticket #42); older versions read as without one (RegistrationDto) — nothing to change. 10: the setting
     * {@code "customCss"} (own CSS for experts, ticket #20); older versions have none — nothing to change. 11: only settings that are content
     * (ContentSettings), and of a webhook only {@code "webhook": true} instead of its address ({@code "webhookUrl"}, still read in older versions). 12: the
     * notes of the pinboard ({@code "pinboard"}, ticket #55).
     */
    static final int FORMAT_VERSION = 12;
    /** The last version whose forms had no consent field (the form block asked for it below the fields): their forms get it at the end. */
    static final int WITHOUT_CONSENT_FIELD = 4;
    /** The last version without the calendar: such an export brings none. */
    static final int WITHOUT_CALENDAR = 5;
    /** The last version without the pinboard: such an export brings no notes. */
    static final int WITHOUT_PINBOARD = 11;
    /**
     * The last version without the footer of blocks (ticket #45, settings "footer" and "footerPublished"): such an export brings none — the footer is
     * made from its footer menu, short text and social media links, as on the website it came from. Nothing else to change.
     */
    static final int WITHOUT_FOOTER = 7;
    /** The last version without the own CSS of experts (ticket #20): such an export says nothing about it — the own CSS here stays. */
    static final int WITHOUT_CUSTOM_CSS = 9;

    private static final String README = """
            Export aus CaYu CMS
            ===================

            content.json — alle Inhalte als JSON:
              contentVersion Version des Formats der Blöcke (content, publishedContent, pageTemplates)
              settings       Einstellungen, die zum Inhalt gehören (Name, Sprachen, Design, Startseite, Social Media, customCss = eigenes CSS); footer = Fußzeile
                             als Entwurf, footerPublished = die Fußzeile online: blocks (wie die Blöcke einer Seite), legal
                             (Seiten-Id von Impressum, Datenschutz, Barrierefreiheitserklärung), columns, social
              pages          Seiten und Beiträge; translations = je Sprachansicht (z. B. "de", "en",
                             "de-x-easy" = Leichte Sprache) Adresse und Titel; content = Entwurf,
                             publishedContent = was online ist. Texte stehen in den Blöcken je Sprache:
                             {"de": "…", "en": "…"}; Bilder als Id eines Mediums.
              revisions      nur wenn beim Herunterladen gewählt: frühere Versionen der Seiten (pageId, reason,
                             translations, content), älteste zuerst
              menuItems      Hauptmenü (MAIN) und frühere Fußzeile (FOOTER, nur ohne footer), mit Seiten-Id oder Adresse; parentId = der Eintrag,
                             unter dem dieser steht (bis zu drei Ebenen); button = als Knopf gezeigt
              forms          Formulare mit Feldern und Empfänger-Adresse; targets = weitere Empfänger (Name, Adresse);
                             webhook = true: die Antworten gingen an einen Webhook (bis Version 10 stand hier webhookUrl)
              pageTemplates  eigene Seitenvorlagen
              media          Medien mit Dateiname und Bildbeschreibung je Sprache
              calendar       Kalender: categories = Kategorien mit Name je Sprache (in ihrer Reihenfolge),
                             events = Termine (startDate, ggf. endDate, startTime, endTime, repeat mit every
                             WEEKLY/MONTHLY und until, ggf. registration mit places, personsMax, daysSelectable
                             und lastDay (ab Version 7), titles/places/notes je Sprache, categories als Ids,
                             status DRAFT oder PUBLISHED)
              pinboard       Aushänge der Pinnwand, die neuesten zuerst: visibleUntil = letzter Tag auf der Website, texts =
                             Titel und Text je Sprache, imageId = Id eines Mediums, link = Adresse oder page:<Seiten-Id>,
                             status DRAFT oder PUBLISHED (ab Version 12)

            media/<id>/<datei> — die Originaldateien.

            Nicht enthalten: Anmeldungen zu Terminen (Daten von Personen), Benutzer, Passkeys, Protokoll und die Einstellungen dieses Servers
            (z. B. Mail-Server, Adresse für Warnungen, KI-Prüfung, Anmeldung, Land, Vier-Augen-Prinzip). Adressen und Geheimnisse der
            Webhooks auch nicht: Darin kann ein Schlüssel stehen (z. B. ?token=…). Nach dem Einspielen neu eintragen.
            Eine vollständige Sicherung des Servers: scripts/docker.sh backup
            """;

    @Inject
    PageRepository pageRepository;

    @Inject
    MenuItemRepository menuItemRepository;

    @Inject
    FormRepository formRepository;

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    PageTemplateRepository pageTemplateRepository;

    @Inject
    MediaRepository mediaRepository;

    @Inject
    FormTargetRepository formTargetRepository;

    @Inject
    FormWebhookRepository formWebhookRepository;

    @Inject
    PageRevisionRepository pageRevisionRepository;

    @Inject
    MediaStorage mediaStorage;

    @Inject
    ExportCalendar exportCalendar;

    @Inject
    ExportPinboard exportPinboard;

    @Inject
    ObjectMapper objectMapper;

    /** The forms with their further targets; {@code withWebhook}: the ids of those with a webhook of their own. */
    record Forms(List<Form> all, List<FormTarget> targets, Set<UUID> withWebhook) {
    }

    record Data(List<Page> pages, List<MenuItem> menuItems, Forms forms, List<SiteSetting> settings,
                List<PageTemplate> templates, List<Media> media, List<PageRevision> revisions, ExportCalendar.Calendar calendar,
                List<PinboardNote> pinboard) {
    }

    /** Writes the export into a temporary file (the caller sends and deletes it); {@code revisions}: with the earlier versions of the pages. */
    public Uni<Path> export(final boolean revisions) {
        return this.load(revisions)
                .emitOn(Infrastructure.getDefaultWorkerPool())
                .map(this::write);
    }

    /** Everything to export — in one session, closed before the file is written on a worker thread. */
    @WithSession
    Uni<Data> load(final boolean revisions) {
        final Uni<List<PageRevision>> earlier;
        if (revisions) {
            earlier = this.pageRevisionRepository.listWithPages();
        } else {
            earlier = Uni.createFrom().item(List.of());
        }
        // one after another (concurrency 1): all queries share one database session, which takes no two at once
        return Uni.combine().all().unis(this.pageRepository.findAllSorted(null), this.menuItemRepository.listWithPages(), this.loadForms(),
                        this.siteSettingRepository.listAll(), this.pageTemplateRepository.listAll(),
                        this.mediaRepository.listAll(), earlier, this.exportCalendar.load(), this.exportPinboard.load())
                .usingConcurrencyOf(1)
                .with(Data::new);
    }

    /** One after another, for the same reason. */
    private Uni<Forms> loadForms() {
        return Uni.combine().all().unis(this.formRepository.listAll(), this.formTargetRepository.listOldestFirst(), this.formWebhookRepository.formsWithWebhook())
                .usingConcurrencyOf(1)
                .with(Forms::new);
    }

    private Path write(final Data data) {
        try {
            final Path file = Files.createTempFile("cayu-export-", ".zip");
            try (OutputStream out = Files.newOutputStream(file); ZipOutputStream zip = new ZipOutputStream(out)) {
                zip.putNextEntry(new ZipEntry("content.json"));
                zip.write(this.objectMapper.rebuild().enable(SerializationFeature.INDENT_OUTPUT).build().writeValueAsBytes(this.content(data)));
                zip.closeEntry();
                zip.putNextEntry(new ZipEntry("LIESMICH.txt"));
                zip.write(README.getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
                for (final Media medium : data.media()) {
                    final Optional<Path> stored = this.mediaStorage.file(medium.getId(), null);
                    if (stored.isPresent()) {
                        zip.putNextEntry(new ZipEntry(this.fileOf(medium)));
                        Files.copy(stored.get(), zip);
                        zip.closeEntry();
                    } else {
                        Log.warnf("export: file of medium %s missing", medium.getId());
                    }
                }
            }
            Log.infof("export written: %d pages, %d media", data.pages().size(), data.media().size());
            return file;
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private ObjectNode content(final Data data) {
        final ObjectNode root = this.objectMapper.createObjectNode();
        root.put(ExportJson.FORMAT, ExportJson.FORMAT_NAME);
        root.put(ExportJson.VERSION, FORMAT_VERSION);
        root.put(ExportJson.CONTENT_VERSION, ContentSteps.VERSION);
        root.put(ExportJson.EXPORTED_AT, Instant.now().toString());
        root.set(ExportJson.SETTINGS, this.settings(data.settings()));
        root.set(ExportJson.PAGES, this.pages(data.pages()));
        root.set(ExportJson.MENU_ITEMS, this.menuItems(data.menuItems()));
        root.set(ExportJson.FORMS, this.forms(data.forms()));
        if (!data.revisions().isEmpty()) {
            root.set(ExportJson.REVISIONS, this.revisions(data.revisions()));
        }
        root.set(ExportJson.PAGE_TEMPLATES, this.pageTemplates(data.templates()));
        root.set(ExportJson.MEDIA, this.media(data.media()));
        root.set(ExportJson.CALENDAR, this.exportCalendar.written(data.calendar()));
        root.set(ExportJson.PINBOARD, this.exportPinboard.written(data.pinboard()));
        return root;
    }

    private ObjectNode settings(final List<SiteSetting> stored) {
        final ObjectNode settings = this.objectMapper.createObjectNode();
        stored.stream()
                .filter(setting -> ContentSettings.contains(setting.getKey()))
                .forEach(setting -> settings.set(setting.getKey(), setting.getValue()));
        return settings;
    }

    private ArrayNode pages(final List<Page> stored) {
        final ArrayNode pages = this.objectMapper.createArrayNode();
        for (final Page page : stored) {
            final ObjectNode node = pages.addObject();
            node.put(ExportJson.ID, page.getId().toString());
            node.put(ExportJson.TYPE, page.getType().name());
            node.put(ExportJson.STATUS, page.getStatus().name());
            node.put(ExportJson.POST_DATE, page.getPostDate() == null ? null : page.getPostDate().toString());
            node.put(ExportJson.PUBLISHED_AT, page.getPublishedAt() == null ? null : page.getPublishedAt().toString());
            final ObjectNode translations = node.putObject(ExportJson.TRANSLATIONS);
            page.getTranslations().forEach((view, translation) -> translations.putObject(view)
                    .put(ExportJson.SLUG, translation.getSlug())
                    .put(ExportJson.TITLE, translation.getTitle())
                    .put(ExportJson.DESCRIPTION, translation.getDescription())
                    .put(ExportJson.PUBLISHED_TITLE, translation.getPublishedTitle())
                    .put(ExportJson.PUBLISHED_DESCRIPTION, translation.getPublishedDescription()));
            node.set(ExportJson.CONTENT, page.getContent());
            node.set(ExportJson.PUBLISHED_CONTENT, page.getPublishedContent());
        }
        return pages;
    }

    private ArrayNode menuItems(final List<MenuItem> items) {
        final ArrayNode menus = this.objectMapper.createArrayNode();
        items.forEach(item -> menus.addObject()
                .put(ExportJson.ID, item.getId().toString())
                .put(ExportJson.MENU, item.getMenu().name())
                .put(ExportJson.POSITION, item.getPosition())
                .put(ExportJson.PAGE_ID, item.getPage() == null ? null : item.getPage().getId().toString())
                .put(ExportJson.URL, item.getUrl())
                .put(ExportJson.PARENT_ID, item.getParentId() == null ? null : item.getParentId().toString())
                .put(ExportJson.ICON, item.getIcon())
                .put(ExportJson.BUTTON, item.isButton())
                .set(ExportJson.LABELS, item.getLabels()));
        return menus;
    }

    private ArrayNode forms(final Forms stored) {
        final ArrayNode forms = this.objectMapper.createArrayNode();
        for (final Form form : stored.all()) {
            final ObjectNode node = forms.addObject()
                    .put(ExportJson.ID, form.getId().toString())
                    .put(ExportJson.NAME, form.getName())
                    .put(ExportJson.RECIPIENT_EMAIL, form.getRecipientEmail())
                    // only that there was one: its address can hold a key, and without its secret it would not work elsewhere
                    .put(ExportJson.WEBHOOK, stored.withWebhook().contains(form.getId()));
            node.set(ExportJson.DEFINITION, form.getDefinition());
            node.set(ExportJson.TARGETS, this.targets(form, stored.targets()));
        }
        return forms;
    }

    /** The further targets of this form, out of those of all forms. */
    private ArrayNode targets(final Form form, final List<FormTarget> stored) {
        final ArrayNode targets = this.objectMapper.createArrayNode();
        stored.stream()
                .filter(target -> target.getFormId().equals(form.getId()))
                .forEach(target -> targets.addObject()
                        .put(ExportJson.ID, target.getId().toString())
                        .put(ExportJson.NAME, target.getName())
                        .put(ExportJson.RECIPIENT_EMAIL, target.getRecipientEmail())
                        .put(ExportJson.WEBHOOK, target.getWebhookUrl() != null));
        return targets;
    }

    private ArrayNode revisions(final List<PageRevision> stored) {
        final ArrayNode revisions = this.objectMapper.createArrayNode();
        // without who made it: people are not part of the export
        stored.forEach(revision -> revisions.addObject()
                .put(ExportJson.ID, revision.getId().toString())
                .put(ExportJson.PAGE_ID, revision.getPage().getId().toString())
                .put(ExportJson.REASON, revision.getReason().name())
                .put(ExportJson.CREATED_AT, revision.getDateCreated().toString())
                .put(ExportJson.MODIFIED_AT, revision.getDateModified().toString())
                .<ObjectNode>set(ExportJson.TRANSLATIONS, revision.getTranslations())
                .set(ExportJson.CONTENT, revision.getContent()));
        return revisions;
    }

    private ArrayNode pageTemplates(final List<PageTemplate> stored) {
        final ArrayNode templates = this.objectMapper.createArrayNode();
        stored.forEach(template -> templates.addObject()
                .put(ExportJson.ID, template.getId().toString())
                .put(ExportJson.NAME, template.getName())
                .set(ExportJson.CONTENT, template.getContent()));
        return templates;
    }

    private ArrayNode media(final List<Media> stored) {
        final ArrayNode media = this.objectMapper.createArrayNode();
        stored.forEach(medium -> media.addObject()
                .put(ExportJson.ID, medium.getId().toString())
                .put(ExportJson.FILE, this.fileOf(medium))
                .put(ExportJson.MIME_TYPE, medium.getMimeType())
                .put(ExportJson.WIDTH, medium.getWidth())
                .put(ExportJson.HEIGHT, medium.getHeight())
                .set(ExportJson.ALT_TEXTS, medium.getAltTexts()));
        return media;
    }

    /** Where a medium lies in the ZIP: "media/<id>/<file name>". */
    private String fileOf(final Media medium) {
        return "media/" + medium.getId() + "/" + medium.getFileName();
    }
}
