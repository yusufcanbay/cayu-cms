package de.cayu.cms.core;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import jakarta.validation.constraints.Pattern;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.accessibility.boundary.StatementDto;
import de.cayu.cms.core.accessibility.control.WordKind;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.component.control.ComponentSchema;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.component.control.FieldKind;
import de.cayu.cms.core.component.control.MediaKind;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.content.entity.RevisionReason;
import de.cayu.cms.core.country.boundary.CountryDto;
import de.cayu.cms.core.event.entity.EventStatus;
import de.cayu.cms.core.event.entity.RegistrationStatus;
import de.cayu.cms.core.event.entity.RepeatEvery;
import de.cayu.cms.core.footer.control.FooterColumns;
import de.cayu.cms.core.footer.control.FooterTone;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.form.boundary.WebhookAuthDto;
import de.cayu.cms.core.form.control.FormDefinition;
import de.cayu.cms.core.form.control.FormJson;
import de.cayu.cms.core.form.control.WebhookAuth;
import de.cayu.cms.core.health.control.HealthPart;
import de.cayu.cms.core.health.control.HealthProblem;
import de.cayu.cms.core.mail.boundary.MailSettingsDto;
import de.cayu.cms.core.media.control.ImageCrops.Crop;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.pinboard.entity.PinboardNoteStatus;
import de.cayu.cms.core.publish.control.SitePaths;
import de.cayu.cms.core.wordpress.control.ImportWarning;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The admin compares with the values of these enums and of forms and shows a text for each — from services/contracts/, not written by hand. Here the enums
 * are checked against that file (as the API sends them, in their order), so a value renamed or added in core fails before it is shipped instead of
 * silently breaking the admin. The admin checks its side (contracts.test.js).
 */
class ContractsTest {

    private static final Path ENUMS = Path.of("../contracts/enums.json");
    private static final Path FORMS = Path.of("../contracts/forms.json");
    private static final Path LISTS = Path.of("../contracts/lists.json");
    // java.util.regex.Pattern written out: Pattern is the annotation of jakarta.validation here
    private static final Path EDITOR = Path.of("../contracts/editor.json");
    /** The theme every other builds on — the only one with templates. */
    private static final Path THEME = Path.of("../themes/basis");
    private static final Path PUBLISH = Path.of("src/main/java/de/cayu/cms/core/publish/control");
    /** A mark core writes: mark("entry-add", …) ✓ → entry-add, PREFIX + "block" ✓ → block, " data-cayu-crop-src=\"" ✓ → crop-src. */
    private static final java.util.regex.Pattern WRITTEN_MARK = java.util.regex.Pattern.compile("mark\\(\"([a-z-]+)\"|PREFIX \\+ \"([a-z-]+)\"|data-cayu-([a-z][a-z-]*[a-z])");
    /** A fixed value in the theme: edit.site('footerText') ✓ → site, footerText; edit.field('text') ✗ (a field of the block). */
    private static final java.util.regex.Pattern FIXED_MARK = java.util.regex.Pattern.compile("edit\\.(site|pageField)\\('([a-zA-Z]+)'\\)");
    /** The form block of the theme the others build on, and the script of forms with steps or conditions. */
    private static final Path FORM_TEMPLATE = Path.of("../themes/basis/blocks/form.html");
    private static final Path FORM_SCRIPT = Path.of("src/main/resources/site-assets/forms.js");

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Test
    void everyEnumHasTheValuesOfTheSharedFile() throws IOException {
        final JsonNode file = this.objectMapper.readTree(ENUMS.toFile());
        final Map<String, List<String>> enums = new LinkedHashMap<>();
        enums.put("menu", this.json(Menu.values()));
        enums.put("pageType", this.json(PageType.values()));
        enums.put("pageStatus", this.json(PageStatus.values()));
        enums.put("eventStatus", this.json(EventStatus.values()));
        enums.put("registrationStatus", this.json(RegistrationStatus.values()));
        enums.put("pinboardNoteStatus", this.json(PinboardNoteStatus.values()));
        enums.put("repeatEvery", this.json(RepeatEvery.values()));
        enums.put("role", this.json(Role.values()));
        enums.put("auditEntity", this.json(AuditEntity.values()));
        enums.put("auditAction", this.json(AuditAction.values()));
        enums.put("revisionReason", this.json(RevisionReason.values()));
        enums.put("statementStatus", this.json(StatementDto.Status.values()));
        enums.put("addressOrder", this.json(CountryDto.AddressOrder.values()));
        // the name of the list in the files and the setting, not sent as JSON
        enums.put("wordKind", Arrays.stream(WordKind.values()).map(WordKind::key).toList());
        enums.put("fieldKind", this.json(FieldKind.values()));
        enums.put("mediaKind", this.json(MediaKind.values()));
        enums.put("importWarning", Arrays.stream(ImportWarning.values()).map(ImportWarning::json).toList());

        final List<String> lists = new ArrayList<>();
        file.propertyNames().iterator().forEachRemaining(lists::add);
        lists.remove("$comment");
        assertThat(lists).as("lists in enums.json").containsExactlyInAnyOrderElementsOf(enums.keySet());
        enums.forEach((name, values) -> {
            final List<String> shared = new ArrayList<>();
            file.path(name).forEach(value -> shared.add(value.asString()));
            assertThat(values).as("%s against enums.json", name).containsExactlyElementsOf(shared);
        });
    }

    /**
     * Forms: the kinds of fields, conditions and autocomplete purposes are the same in the file, in FormDefinition (what is saved), in the form block
     * of the theme (how each field is drawn) and in forms.js (how the website shows and hides fields by their condition).
     */
    @Test
    void formsAreTheSameEverywhere() throws IOException {
        final JsonNode file = this.objectMapper.readTree(FORMS.toFile());
        final List<String> types = this.texts(file.path("fieldTypes"));
        assertThat(types).as("fieldTypes against FormDefinition.TYPES").containsExactlyInAnyOrderElementsOf(FormDefinition.TYPES);
        final List<String> conditions = this.texts(file.path("conditionTypes"));
        assertThat(conditions).as("conditionTypes against FormDefinition.CONDITIONS").containsExactlyInAnyOrderElementsOf(FormDefinition.CONDITIONS);
        assertThat(this.texts(file.path("autocomplete"))).as("autocomplete against FormDefinition.AUTOCOMPLETE")
                .containsExactlyInAnyOrderElementsOf(FormDefinition.AUTOCOMPLETE);

        final String template = Files.readString(FORM_TEMPLATE);
        // a plain text input is what the template draws when no other kind matches
        types.stream().filter(type -> !FormJson.TYPE_TEXT.equals(type))
                .forEach(type -> assertThat(template).as("form.html draws the field kind %s", type).contains("'" + type + "'"));
        FormDefinition.RESERVED.forEach(name -> assertThat(template).as("form.html sends %s", name).contains("name=\"" + name + "\""));
        final String script = Files.readString(FORM_SCRIPT);
        conditions.forEach(condition -> assertThat(script).as("forms.js knows the condition %s", condition).contains("'" + condition + "'"));
    }

    /** The one of the three alternatives of WRITTEN_MARK that matched. */
    private static String firstFound(final Matcher marks) {
        if (marks.group(1) != null) {
            return marks.group(1);
        }
        if (marks.group(2) != null) {
            return marks.group(2);
        }
        return marks.group(3);
    }

    /** Small lists: what the DTOs accept (exactly these values), what blocks may say about their views, the sections of the website. */
    @Test
    void smallListsAreTheSame() throws IOException {
        final JsonNode file = this.objectMapper.readTree(LISTS.toFile());
        assertThat(this.accepted(WebhookAuthDto.class, "kind")).as("WebhookAuthDto.kind against webhookAuth").isEqualTo(this.oneOf(file.path("webhookAuth")));
        final List<String> parts = Arrays.stream(HealthPart.values()).map(HealthPart::key).toList();
        assertThat(parts).as("HealthPart against healthParts").containsExactlyElementsOf(this.texts(file.path("healthParts")));
        final List<String> problems = Arrays.stream(HealthProblem.values()).map(HealthProblem::key).toList();
        assertThat(problems).as("HealthProblem against healthProblems").containsExactlyElementsOf(this.texts(file.path("healthProblems")));
        final List<String> kinds = Arrays.stream(WebhookAuth.Kind.values()).map(WebhookAuth.Kind::json).toList();
        assertThat(kinds).as("WebhookAuth.Kind against webhookAuth").containsExactlyElementsOf(this.texts(file.path("webhookAuth")));
        assertThat(this.accepted(MailSettingsDto.class, "security")).as("MailSettingsDto.security against mailSecurity")
                .isEqualTo(this.oneOf(file.path("mailSecurity")));
        assertThat(this.texts(file.path("blockShow"))).as("blockShow against BlockJson")
                .containsExactly(BlockJson.SHOW_ALL, BlockJson.SHOW_NORMAL, BlockJson.SHOW_EASY);
        assertThat(this.texts(file.path("siteSections"))).as("siteSections against SitePaths.SECTIONS").containsExactlyInAnyOrderElementsOf(SitePaths.SECTIONS);
        assertThat(this.texts(file.path("addressFields"))).as("addressFields against ContactField").containsExactlyElementsOf(ContactField.keys());
        assertThat(this.texts(file.path("siteContactLinks"))).as("siteContactLinks against Urls").containsExactly(Urls.SITE_PHONE, Urls.SITE_EMAIL);
        assertThat(this.texts(file.path("componentPlaces"))).as("componentPlaces against ComponentSchema").containsExactly(ComponentSchema.PAGE, ComponentSchema.FOOTER);
        assertThat(this.texts(file.path("footerLegal"))).as("footerLegal against FooterJson").containsExactly(FooterJson.IMPRINT, FooterJson.PRIVACY);
        final List<String> columns = new ArrayList<>(List.of(FooterColumns.AUTO));
        IntStream.rangeClosed(1, FooterColumns.MAX).forEach(count -> columns.add(String.valueOf(count)));
        assertThat(this.texts(file.path("footerColumns"))).as("footerColumns against FooterColumns").containsExactlyElementsOf(columns);
        assertThat(this.texts(file.path("footerTones"))).as("footerTones against FooterTone (light first: the default)")
                .containsExactlyElementsOf(Arrays.stream(FooterTone.values()).map(FooterTone::key).toList());
    }

    /**
     * The editor of the admin works on the preview of the website: core writes exactly the marks it reads, the theme marks exactly the parts of the site
     * and of the page it knows, and has every class it looks for. A block whose width is dragged shows it in a class ending in --w{…} (ResizeHandle).
     */
    @Test
    void theEditorFindsWhatItNeedsInThePreview() throws IOException {
        final JsonNode file = this.objectMapper.readTree(EDITOR.toFile());
        final Set<String> written = new TreeSet<>();
        for (final String source : List.of("EditMarks.java", "SiteRenderer.java")) {
            final Matcher marks = WRITTEN_MARK.matcher(Files.readString(PUBLISH.resolve(source)));
            while (marks.find()) {
                written.add(firstFound(marks));
            }
        }
        assertThat(written).as("marks core writes against editor.json").containsExactlyInAnyOrderElementsOf(this.texts(file.path("marks")));
        assertThat(this.texts(file.path("cropFields"))).as("cropFields against ImageCrops.Crop").containsExactly(Crop.FIELD_X, Crop.FIELD_Y, Crop.FIELD_ZOOM);

        final List<Path> templates;
        try (Stream<Path> files = Files.walk(THEME)) {
            templates = files.filter(path -> path.toString().endsWith(".html")).toList();
        }
        final Map<String, Set<String>> fixed = Map.of("site", new TreeSet<>(), "pageField", new TreeSet<>());
        final StringBuilder all = new StringBuilder();
        for (final Path template : templates) {
            final String html = Files.readString(template);
            all.append(html);
            final Matcher marks = FIXED_MARK.matcher(html);
            while (marks.find()) {
                fixed.get(marks.group(1)).add(marks.group(2));
            }
            if (html.contains("edit.resize(")) {
                assertThat(html).as("%s shows the dragged width in a class", template.getFileName()).contains("--w{");
            }
        }
        assertThat(fixed.get("site")).as("edit.site in the theme against siteParts").containsExactlyInAnyOrderElementsOf(this.texts(file.path("siteParts")));
        assertThat(fixed.get("pageField")).as("edit.pageField in the theme against pageFields").containsExactlyInAnyOrderElementsOf(this.texts(file.path("pageFields")));

        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (final Path source : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                all.append(Files.readString(source));
            }
        }
        for (final String cssClass : this.texts(file.path("themeClasses"))) {
            // the class itself, not one that only starts like it: cayu-nav__list ✓ in "cayu-nav__list cayu-x", ✗ in "cayu-nav__list-item"
            assertThat(java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(cssClass) + "(?![a-zA-Z0-9_-])").matcher(all).find())
                    .as("the theme or core sets %s", cssClass).isTrue();
        }
    }

    /** The regular expression of a field of a record that must be one of a list ({@code @Pattern(regexp = "^(none|token)$")}). */
    private String accepted(final Class<? extends Record> type, final String field) {
        return Arrays.stream(type.getRecordComponents()).filter(component -> component.getName().equals(field)).findFirst().orElseThrow()
                .getAccessor().getAnnotation(Pattern.class).regexp();
    }

    /** ["none", "token"] → "^(none|token)$" — the way the DTOs write a list. */
    private String oneOf(final JsonNode values) {
        return "^(" + String.join("|", this.texts(values)) + ")$";
    }

    private List<String> texts(final JsonNode array) {
        final List<String> texts = new ArrayList<>();
        array.forEach(node -> texts.add(node.asString()));
        return texts;
    }

    /** As the API sends them: the name, or the value of {@code @JsonValue} (FieldKind "richtext"). */
    private List<String> json(final Enum<?>[] values) {
        return Arrays.stream(values).map(value -> this.objectMapper.convertValue(value, String.class)).toList();
    }
}
