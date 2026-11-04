package de.cayu.cms.core.export.control;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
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
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.form.control.FormRepository;
import de.cayu.cms.core.form.entity.Form;
import de.cayu.cms.core.mail.control.MailSettingsService;
import de.cayu.cms.core.media.control.MediaRepository;
import de.cayu.cms.core.media.control.MediaStorage;
import de.cayu.cms.core.media.entity.Media;
import de.cayu.cms.core.navigation.control.MenuItemRepository;
import de.cayu.cms.core.navigation.entity.MenuItem;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;
import de.cayu.cms.core.template.control.PageTemplateRepository;
import de.cayu.cms.core.template.entity.PageTemplate;

/**
 * Everything the people of a website made, as one ZIP in an open format — so nobody is bound to CaYu:
 * {@code content.json} (pages with all language views, menus, forms, settings, own templates, media information),
 * {@code media/<id>/<file>} (the originals) and {@code LIESMICH.txt}. Not included: people, passkeys, the log and
 * earlier versions — no content, and access data does not belong in a file. A full backup of a server is
 * {@code scripts/docker.sh backup}.
 */
@ApplicationScoped
public class ExportService {

    static final int FORMAT_VERSION = 3;
    /** Names in content.json that pages, forms, templates and media share (the format: see the README below). */
    private static final String ID = "id";
    private static final String NAME = "name";
    private static final String CONTENT = "content";

    private static final String README = """
            Export aus CaYu CMS
            ===================

            content.json — alle Inhalte als JSON:
              contentVersion Version des Formats der Blöcke (content, publishedContent, pageTemplates)
              settings       Einstellungen der Website (Name, Sprachen, Design, Startseite)
              pages          Seiten und Beiträge; translations = je Sprachansicht (z. B. "de", "en",
                             "de-x-easy" = Leichte Sprache) Adresse und Titel; content = Entwurf,
                             publishedContent = was online ist. Texte stehen in den Blöcken je Sprache:
                             {"de": "…", "en": "…"}; Bilder als Id eines Mediums.
              menuItems      Hauptmenü (MAIN) und Fußzeile (FOOTER), mit Seiten-Id oder Adresse; parentId = der Eintrag,
                             unter dem dieser steht (bis zu drei Ebenen)
              forms          Formulare mit Feldern, Empfänger-Adresse und ggf. Webhook-Adresse
              pageTemplates  eigene Seitenvorlagen
              media          Medien mit Dateiname und Bildbeschreibung je Sprache

            media/<id>/<datei> — die Originaldateien.

            Nicht enthalten: Benutzer, Passkeys, Protokoll und frühere Versionen.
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
    MediaStorage mediaStorage;

    @Inject
    ObjectMapper objectMapper;

    record Data(List<Page> pages, List<MenuItem> menuItems, List<Form> forms, List<SiteSetting> settings,
                        List<PageTemplate> templates, List<Media> media) {
    }

    /** Writes the export into a temporary file (the caller sends and deletes it). */
    public Uni<Path> export() {
        return this.load()
                .emitOn(Infrastructure.getDefaultWorkerPool())
                .map(this::write);
    }

    /** Everything to export — in one session, closed before the file is written on a worker thread. */
    @WithSession
    Uni<Data> load() {
        return this.pageRepository.findAllSorted(null)
                .flatMap(pages -> this.menuItemRepository.listWithPages()
                        .flatMap(menuItems -> this.formRepository.listAll()
                                .flatMap(forms -> this.siteSettingRepository.listAll()
                                        .flatMap(settings -> this.pageTemplateRepository.listAll()
                                                .flatMap(templates -> this.mediaRepository.listAll()
                                                        .map(media -> new Data(pages, menuItems, forms, settings, templates, media)))))));
    }

    private Path write(final Data data) {
        try {
            final Path file = Files.createTempFile("cayu-export-", ".zip");
            try (OutputStream out = Files.newOutputStream(file); ZipOutputStream zip = new ZipOutputStream(out)) {
                zip.putNextEntry(new ZipEntry("content.json"));
                zip.write(this.objectMapper.copy().enable(SerializationFeature.INDENT_OUTPUT).writeValueAsBytes(this.content(data)));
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
        root.put("format", "cayu-export");
        root.put("version", FORMAT_VERSION);
        root.put("contentVersion", ContentSteps.VERSION);
        root.put("exportedAt", Instant.now().toString());
        final ObjectNode settings = root.putObject("settings");
        // the mail server stays out: its access belongs to this installation, not to the content
        data.settings().stream()
                .filter(setting -> !MailSettingsService.KEY.equals(setting.getKey()))
                .forEach(setting -> settings.set(setting.getKey(), setting.getValue()));
        final ArrayNode pages = root.putArray("pages");
        for (final Page page : data.pages()) {
            final ObjectNode node = pages.addObject();
            node.put(ID, page.getId().toString());
            node.put("type", page.getType().name());
            node.put("status", page.getStatus().name());
            node.put("postDate", page.getPostDate() == null ? null : page.getPostDate().toString());
            node.put("publishedAt", page.getPublishedAt() == null ? null : page.getPublishedAt().toString());
            final ObjectNode translations = node.putObject("translations");
            page.getTranslations().forEach((view, translation) -> translations.putObject(view)
                    .put("slug", translation.getSlug())
                    .put("title", translation.getTitle())
                    .put("description", translation.getDescription())
                    .put("publishedTitle", translation.getPublishedTitle())
                    .put("publishedDescription", translation.getPublishedDescription()));
            node.set(CONTENT, page.getContent());
            node.set("publishedContent", page.getPublishedContent());
        }
        final ArrayNode menus = root.putArray("menuItems");
        data.menuItems().forEach(item -> menus.addObject()
                .put(ID, item.getId().toString())
                .put("menu", item.getMenu().name())
                .put("position", item.getPosition())
                .put("pageId", item.getPage() == null ? null : item.getPage().getId().toString())
                .put("url", item.getUrl())
                .put("parentId", item.getParentId() == null ? null : item.getParentId().toString())
                .put("icon", item.getIcon())
                .set("labels", item.getLabels()));
        final ArrayNode forms = root.putArray("forms");
        data.forms().forEach(form -> forms.addObject()
                .put(ID, form.getId().toString())
                .put(NAME, form.getName())
                .put("recipientEmail", form.getRecipientEmail())
                // where the answers go — without the key of the signature, which belongs to this installation
                .put("webhookUrl", form.getWebhookUrl())
                .set("definition", form.getDefinition()));
        final ArrayNode templates = root.putArray("pageTemplates");
        data.templates().forEach(template -> templates.addObject()
                .put(ID, template.getId().toString())
                .put(NAME, template.getName())
                .set(CONTENT, template.getContent()));
        final ArrayNode media = root.putArray("media");
        data.media().forEach(medium -> media.addObject()
                .put(ID, medium.getId().toString())
                .put("file", this.fileOf(medium))
                .put("mimeType", medium.getMimeType())
                .put("width", medium.getWidth())
                .put("height", medium.getHeight())
                .set("altTexts", medium.getAltTexts()));
        return root;
    }

    /** Where a medium lies in the ZIP: "media/<id>/<file name>". */
    private String fileOf(final Media medium) {
        return "media/" + medium.getId() + "/" + medium.getFileName();
    }
}
