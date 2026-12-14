package de.cayu.cms.core.sitetemplate.control;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.component.control.ContentSteps;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TemplateFormatTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Test
    void templateWithoutVersionIsReadAsTheFirstAndMarked() throws Exception {
        final ObjectNode read = TemplateFormat.current(this.objectMapper.readTree("{\"name\": \"Alt\", \"pages\": []}"));
        assertThat(read.path("format").asString()).isEqualTo(TemplateFormat.FORMAT);
        assertThat(read.path("version").asInt()).isEqualTo(TemplateFormat.VERSION);
        assertThat(read.path("name").asString()).isEqualTo("Alt");
        assertThat(read.path("contentVersion").asInt()).isEqualTo(ContentSteps.VERSION);
    }

    @Test
    void contentOfANewerCayuIsRefused() throws Exception {
        final String newer = "{\"format\": \"cayu-site-template\", \"version\": " + TemplateFormat.VERSION + ", \"contentVersion\": "
                + (ContentSteps.VERSION + 1) + "}";
        assertThatThrownBy(() -> TemplateFormat.current(this.objectMapper.readTree(newer)))
                .isInstanceOfSatisfying(TemplateFormat.UnknownFormatException.class, exception -> assertThat(exception.isNewer()).isTrue());
        final String broken = "{\"format\": \"cayu-site-template\", \"contentVersion\": 0}";
        assertThatThrownBy(() -> TemplateFormat.current(this.objectMapper.readTree(broken)))
                .isInstanceOfSatisfying(TemplateFormat.UnknownFormatException.class, exception -> assertThat(exception.isNewer()).isFalse());
    }

    @Test
    void blocksOfThePagesStayAsTheyAreInTheVersionOfNow() throws Exception {
        final String template = """
                {"format": "cayu-site-template", "version": 3, "pages": [{"key": "start", "blocks": [{"type": "text", "id": "b1"}]}, {"key": "leer"}]}""";
        final ObjectNode read = TemplateFormat.current(this.objectMapper.readTree(template));
        assertThat(read.at("/pages/0/blocks/0/type").asString()).isEqualTo("text");
        assertThat(read.path("version").asInt()).isEqualTo(TemplateFormat.VERSION);
    }

    @Test
    void versionOneLosesTheCheckboxLinksToPagesOfAnotherWebsite() throws Exception {
        final String first = """
                {"format": "cayu-site-template", "version": 1, "forms": [{"key": "kontakt", "definition": {"steps": [{"id": "s1",
                  "fields": [{"id": "agb", "type": "checkbox", "label": {"de": "Ich akzeptiere die"},
                              "linkPageId": "019a0000-0000-7000-8000-000000000000", "linkLabel": {"de": "Bedingungen"}}]}]}}]}""";
        final ObjectNode read = TemplateFormat.current(this.objectMapper.readTree(first));
        assertThat(read.path("version").asInt()).isEqualTo(TemplateFormat.VERSION);
        final ObjectNode field = (ObjectNode) read.at("/forms/0/definition/steps/0/fields/0");
        assertThat(field.has("linkPageId")).isFalse();
        assertThat(field.has("linkLabel")).isFalse();
        assertThat(field.path("label").path("de").asString()).isEqualTo("Ich akzeptiere die");
    }

    @Test
    void versionFourSaysHowDeepAMenuEntryIs() throws Exception {
        final String four = """
                {"format": "cayu-site-template", "version": 4, "menus": {"MAIN": [{"label": "Leistungen", "page": "leistungen"},
                  {"label": "Impfungen", "page": "impfungen", "sub": true}, {"label": "Kontakt", "page": "kontakt", "sub": false}]}}""";
        final ObjectNode read = TemplateFormat.current(this.objectMapper.readTree(four));
        assertThat(read.at("/menus/MAIN/1/level").asInt()).isEqualTo(1);
        assertThat(read.at("/menus/MAIN/0").has("level")).isFalse();
        assertThat(read.at("/menus/MAIN/2").has("sub")).isFalse();
        assertThat(read.at("/menus/MAIN/1").has("sub")).isFalse();
    }

    @Test
    void oldContactBoxesShowTheMainAddressOrOneTheTemplateBrings() throws Exception {
        final String five = """
                {"format": "cayu-site-template", "version": 5, "contentVersion": 1, "pages": [{"key": "start", "blocks": [
                  {"type": "contact-box", "id": "k1", "data": {"name": "[[Name]]", "street": "[[Straße und Hausnummer]]", "city": "[[Ort]]"}},
                  {"type": "contact-box", "id": "k2", "data": {"name": "Zweigstelle", "city": "[[Ort]]"}},
                  {"type": "contact-box", "id": "k3", "data": {"city": "[[Ort]]", "name": "Zweigstelle"}}]}]}""";
        final ObjectNode read = TemplateFormat.current(this.objectMapper.readTree(five));
        // only the basics in their [[…]]: the main address, which the block then names not
        assertThat(read.at("/pages/0/blocks/0/data").isEmpty()).isTrue();
        assertThat(read.at("/pages/0/blocks/1/data/address").asString()).isEqualTo("$address:a1");
        assertThat(read.at("/pages/0/blocks/2/data/address").asString()).isEqualTo("$address:a1");
        assertThat(read.path("addresses")).isEqualTo(this.objectMapper.readTree("[{\"name\": \"Zweigstelle\", \"city\": \"[[Ort]]\", \"key\": \"a1\"}]"));
        assertThat(read.path("version").asInt()).isEqualTo(TemplateFormat.VERSION);
        assertThat(read.path("contentVersion").asInt()).isEqualTo(ContentSteps.VERSION);
    }

    @Test
    void versionSixAsksForTheConsentAsTheLastFieldOfEveryForm() throws Exception {
        final String six = """
                {"format": "cayu-site-template", "version": 6, "forms": [
                  {"key": "steps", "definition": {"steps": [{"id": "s1", "fields": [{"id": "a", "type": "text"}]},
                                                            {"id": "s2", "fields": [{"id": "b", "type": "text"}]}]}},
                  {"key": "older", "definition": {"fields": [{"id": "a", "type": "text"}]}},
                  {"key": "asked", "definition": {"fields": [{"id": "consent", "type": "consent"}, {"id": "a", "type": "text"}]}}]}""";
        final ObjectNode read = TemplateFormat.current(this.objectMapper.readTree(six));
        assertThat(read.at("/forms/0/definition/steps/0/fields").size()).isEqualTo(1);
        assertThat(read.at("/forms/0/definition/steps/1/fields/1/type").asString()).isEqualTo("consent");
        assertThat(read.at("/forms/0/definition/steps/1/fields/1/required").asBoolean()).isTrue();
        assertThat(read.at("/forms/1/definition/fields/1/id").asString()).isEqualTo("consent");
        // asked for already: not twice
        assertThat(read.at("/forms/2/definition/fields").size()).isEqualTo(2);
    }

    @Test
    void versionSevenIsReadAsItIsFurtherLanguagesAndVideosAreNew() throws Exception {
        final String seven = """
                {"format": "cayu-site-template", "version": 7, "language": "de",
                 "media": [{"key": "hero", "file": "hero.jpg", "alt": "Ein Foto"}],
                 "menus": {"MAIN": [{"page": "start", "label": "Start"}]}}""";
        final ObjectNode read = TemplateFormat.current(this.objectMapper.readTree(seven));
        assertThat(read.path("version").asInt()).isEqualTo(TemplateFormat.VERSION);
        // one text each, as before: still valid
        assertThat(read.at("/media/0/alt").asString()).isEqualTo("Ein Foto");
        assertThat(read.at("/menus/MAIN/0/label").asString()).isEqualTo("Start");
    }

    @Test
    void templateOfANewerCayuIsRefusedNotReadHalf() throws Exception {
        final String newer = "{\"format\": \"cayu-site-template\", \"version\": " + (TemplateFormat.VERSION + 1) + "}";
        assertThatThrownBy(() -> TemplateFormat.current(this.objectMapper.readTree(newer)))
                .isInstanceOfSatisfying(TemplateFormat.UnknownFormatException.class, exception -> assertThat(exception.isNewer()).isTrue());
    }

    @Test
    void somethingElseIsNoTemplate() throws Exception {
        assertThatThrownBy(() -> TemplateFormat.current(this.objectMapper.readTree("{\"format\": \"cayu-export\", \"version\": 1}")))
                .isInstanceOfSatisfying(TemplateFormat.UnknownFormatException.class, exception -> assertThat(exception.isNewer()).isFalse());
        assertThatThrownBy(() -> TemplateFormat.current(this.objectMapper.readTree("[]")))
                .isInstanceOf(TemplateFormat.UnknownFormatException.class);
    }
}
