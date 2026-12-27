package de.cayu.cms.core.publish.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.StringNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.component.control.FieldKind;
import de.cayu.cms.core.component.control.FieldSchema;
import de.cayu.cms.core.component.control.RichTextSanitizer;
import de.cayu.cms.core.form.control.FormDefinition;
import de.cayu.cms.core.form.control.FormJson;
import de.cayu.cms.core.component.control.SiteIcons;
import de.cayu.cms.core.publish.control.SiteModel.PageView;
import de.cayu.cms.core.publish.control.SiteRenderer.Mode;

/**
 * The fields of a block as its template needs them: media with their sizes, icons as SVG, links and page links in formatted text with the
 * page's address in this view, the website's addresses, phone and mail, forms with their fields in this view.
 */
@ApplicationScoped
public class BlockFields {

    /**
     * A link to a page in sanitized formatted text, as the sanitizer writes it, in four parts (below; two are needed twice).
     * {@code <a href="page:0190…" rel="noopener">Kontakt</a>} ✓.
     */
    private static final Pattern PAGE_LINK_TAG = Pattern.compile("(<a href=\")page:([0-9a-f-]{36})(\"[^>]*>)(.*?)</a>", Pattern.DOTALL);
    /** {@code <a href="} */
    private static final int LINK_OPENING = 1;
    /** The id of the page after "page:". */
    private static final int LINK_PAGE_ID = 2;
    /** The rest of the opening tag: {@code " rel="noopener">}. */
    private static final int LINK_REST_OF_TAG = 3;
    /** The linked text — the shortest up to {@code </a>}, also over line breaks. */
    private static final int LINK_TEXT = 4;

    /** Where a block is shown: in which view of which website and for what (website, preview …); {@code usedMedia} collects the media it needs. */
    record Shown(String view, SiteModel model, Set<String> usedMedia, Mode mode) {
    }

    /** One field of a block: its name among the fields of the block, and the data with its value, which gets what the template needs. */
    record Slot(Map<String, FieldSchema> fields, ObjectNode data, String name) {

        FieldSchema field() {
            return this.fields.get(this.name);
        }

        JsonNode value() {
            return this.data.get(this.name);
        }
    }

    @Inject
    ObjectMapper objectMapper;

    @Inject
    SiteMedia media;

    /**
     * Replaces media ids: images by {@code {src, srcset, webp, width, height, alt, full}} ({@code webp} = srcset of the WebP
     * versions for a {@code <picture>} source, null if there are none; {@code alt} empty for a decorative image), videos
     * and subtitles by
     * {@code {src, type}}. Alt text: the block's own {@code alt} field in this view if filled, else the medium's alt
     * text (the easy-language view falls back to its language). Unknown media and media of the wrong kind are removed.
     * Also icons (their SVG), forms and links to pages (their address in this view).
     */
    void resolve(final Map<String, FieldSchema> fields, final ObjectNode data, final Shown shown) {
        fields.forEach((name, field) -> {
            final JsonNode value = data.get(name);
            if (value != null && !value.isNull()) {
                this.resolveField(new Slot(fields, data, name), shown);
            } else if (field.kind() == FieldKind.ADDRESS) {
                // naming none: the main address
                this.resolveAddress(data, name, null, shown.model());
            }
        });
    }
    /** One filled field of a block — a switch over every kind, so a new kind does not compile until it is decided here. */
    private void resolveField(final Slot slot, final Shown shown) {
        final ObjectNode data = slot.data();
        final String name = slot.name();
        final FieldSchema field = slot.field();
        final JsonNode value = slot.value();
        switch (field.kind()) {
            case LIST -> {
                if (value.isArray()) {
                    for (final JsonNode item : value) {
                        if (item.isObject()) {
                            this.resolve(field.fields(), (ObjectNode) item, shown);
                        }
                    }
                }
            }
            case FORM -> this.resolveForm(slot, shown);
            case ICON -> this.resolveIcon(data, name, value.asString());
            case URL -> this.resolveLink(slot, shown);
            case RICHTEXT -> {
                if (!shown.mode().keepsPageLinks()) {
                    data.set(name, this.withPageAddresses(value, shown.view(), shown.model()));
                }
            }
            case MEDIA -> this.media.resolveMediaFile(slot, shown);
            case ADDRESS -> this.resolveAddress(data, name, value.asString(), shown.model());
            // stay as they are: plain values; a form's further target only the server reads when the form is sent; posts are
            // added by postsFor
            case TEXT, MULTILINE, NUMBER, BOOLEAN, CHOICE, EMAIL, PHONE, IBAN, TIME, DATE, TARGET, POSTS -> {
            }
        }
    }
    /**
     * The phone or mail of the website: of its main address as it is now — {@code tel:} that works from abroad too, {@code mailto:}. Without one
     * the link is left out (a button without a target is not shown).
     */
    private void resolveSiteContact(final ObjectNode data, final String name, final String link, final SiteModel model) {
        final JsonNode main = model.addresses().main();
        final boolean phone = Urls.SITE_PHONE.equals(link);
        final ContactField field;
        if (phone) {
            field = ContactField.PHONE;
        } else {
            field = ContactField.EMAIL;
        }
        final String value = main == null ? "" : main.path(field.key()).asString("");
        if (value.isEmpty()) {
            Log.debugf("the website has no %s for %s, link left out", field.key(), link);
            data.putNull(name);
        } else if (phone) {
            data.put(name, SiteTemplateExtensions.telHref(value, model.country()));
        } else {
            data.put(name, "mailto:" + value);
        }
    }
    /** One of the website's addresses: its fields — the main address for one that is gone; null while the website has none. */
    private void resolveAddress(final ObjectNode data, final String name, final String id, final SiteModel model) {
        final Map<String, String> values = SiteViews.addressValues(model.addresses().shown(id));
        if (values == null) {
            data.putNull(name);
        } else {
            data.set(name, this.objectMapper.valueToTree(values));
        }
    }
    /** The icon's SVG from the fixed set (an unknown name gives nothing). */
    private void resolveIcon(final ObjectNode data, final String name, final String icon) {
        final String svg = SiteIcons.svg(icon);
        if (svg.isEmpty()) {
            data.putNull(name);
        } else {
            data.put(name, svg);
        }
    }
    /**
     * A link to a page ({@code page:<id>}) becomes its address in this view — so it follows a new address and leads to
     * the English page from the English one. A page that is gone (or not online) leaves no link — but in the editor, where it is changed.
     */
    private void resolveLink(final Slot slot, final Shown shown) {
        final ObjectNode data = slot.data();
        final String name = slot.name();
        final String link = slot.value().asString();
        if (Urls.isSiteContact(link)) {
            this.resolveSiteContact(data, name, link, shown.model());
            return;
        }
        if (!Urls.isPageLink(link)) {
            // checked on saving already — once more here, so a link that got in another way (an old version, the database) never says javascript:
            if (!link.isBlank() && !Urls.isSafe(link)) {
                Log.warnf("unsafe link left out");
                data.putNull(name);
            }
            return;
        }
        final PageView page = SiteViews.pageIn(shown.model(), Urls.pageIdOf(link), shown.view());
        if (page == null && shown.mode().keepsPageLinks()) {
            // a page not online yet (a draft): in the editor the link stays, so it can be seen and changed — on the website (and in the check) it is left out
            return;
        }
        if (page == null) {
            Log.warnf("linked page %s not online, link left out", Urls.pageIdOf(link));
            data.putNull(name);
            return;
        }
        data.put(name, page.path());
    }
    /** Formatted text (one text, or one per view) with the addresses of its page links in this view. */
    private JsonNode withPageAddresses(final JsonNode value, final String view, final SiteModel model) {
        if (value.isString()) {
            return StringNode.valueOf(this.withPageAddresses(value.asString(), view, model));
        }
        if (!value.isObject()) {
            return value;
        }
        final ObjectNode texts = this.objectMapper.createObjectNode();
        value.properties().forEach(entry -> texts.set(entry.getKey(), this.withPageAddresses(entry.getValue(), view, model)));
        return texts;
    }
    /**
     * Links to pages ({@code <a href="page:<id>">}) in formatted text get the page's address in this view, like the
     * links of buttons; a page that is not online leaves just the text.
     */
    private String withPageAddresses(final String html, final String view, final SiteModel model) {
        if (!html.contains(Urls.PAGE_PREFIX)) {
            return html;
        }
        final Matcher link = PAGE_LINK_TAG.matcher(html);
        final StringBuilder result = new StringBuilder();
        while (link.find()) {
            final PageView page = SiteViews.pageIn(model, link.group(LINK_PAGE_ID), view);
            final String replaced;
            if (page == null) {
                Log.warnf("linked page %s not online, link left out", link.group(LINK_PAGE_ID));
                replaced = link.group(LINK_TEXT);
            } else {
                replaced = link.group(LINK_OPENING) + SiteViews.attr(page.path()) + link.group(LINK_REST_OF_TAG) + link.group(LINK_TEXT) + "</a>";
            }
            link.appendReplacement(result, Matcher.quoteReplacement(replaced));
        }
        link.appendTail(result);
        return result.toString();
    }
    /**
     * Replaces a form id by everything the template needs: action, fields with texts in this view, consent link to the
     * chosen privacy page in this view. Unknown forms are left out.
     */
    private void resolveForm(final Slot slot, final Shown shown) {
        final SiteModel model = shown.model();
        final String view = shown.view();
        final String formId = slot.value().asString();
        final SiteModel.FormData form = model.forms().get(formId);
        if (form == null) {
            Log.warnf("form %s not found, left out", formId);
            slot.data().putNull(slot.name());
            return;
        }
        final SiteMessages texts = SiteTexts.messages(Languages.base(view));
        final ObjectNode resolved = slot.data().putObject(slot.name());
        resolved.put(TemplateData.ID, form.id());
        resolved.put(TemplateData.ACTION, "/api/form/" + form.id());
        // the end of the id (a UUID; in the preview of a template its key, which may be shorter)
        resolved.put(TemplateData.UID, "f" + form.id().substring(Math.max(0, form.id().length() - 8)));
        final String submit = SiteViews.textIn(form.definition().get(FormJson.SUBMIT_LABEL), view);
        resolved.put(TemplateData.SUBMIT_LABEL, submit.isEmpty() ? texts.formSubmit() : submit);
        final String consentPage = form.definition().path(FormJson.CONSENT_PAGE_ID).asString(null);
        final PageView consent = consentPage == null ? null : SiteViews.pageIn(model, consentPage, view);
        resolved.put(TemplateData.CONSENT_HREF, consent == null ? null : consent.path());
        final List<JsonNode> definitionSteps = FormDefinition.stepsOf(form.definition());
        // several steps: the script of the form shows them one after another (without it: one below the other)
        resolved.put(TemplateData.MULTI_STEP, definitionSteps.size() > 1);
        boolean conditions = false;
        boolean hasRequired = false;
        final ArrayNode steps = resolved.putArray(TemplateData.STEPS);
        for (final JsonNode definitionStep : definitionSteps) {
            final ObjectNode step = steps.addObject();
            step.put(TemplateData.ID, definitionStep.path(FormJson.ID).asString());
            final String title = SiteViews.textIn(definitionStep.get(FormJson.TITLE), view);
            step.put(TemplateData.TITLE, title.isEmpty() ? null : title);
            final ArrayNode fields = step.putArray(TemplateData.FIELDS);
            for (final JsonNode field : definitionStep.path(FormJson.FIELDS)) {
                final ObjectNode item = fields.addObject();
                this.formField(item, field, view, model);
                if (field.has(FormJson.CONDITION)) {
                    conditions = true;
                }
                if (item.path(TemplateData.REQUIRED).asBoolean(false) || FormJson.TYPE_CONSENT.equals(field.path(FormJson.TYPE).asString())) {
                    hasRequired = true;
                }
            }
        }
        resolved.put(TemplateData.NEEDS_SCRIPT, definitionSteps.size() > 1 || conditions);
        // required fields marked with a red star and one sentence above the form; in easy language with the word, which needs no explaining
        resolved.put(TemplateData.HAS_REQUIRED, hasRequired);
        resolved.put(TemplateData.REQUIRED_IN_WORDS, Languages.isEasy(view));
    }
    /** One field of a form as the template draws it: texts in this view, its hint, link, options and the condition it is shown on. */
    private void formField(final ObjectNode item, final JsonNode field, final String view, final SiteModel model) {
        final String type = field.path(FormJson.TYPE).asString();
        item.put(TemplateData.ID, field.path(FormJson.ID).asString());
        item.put(TemplateData.TYPE, type);
        final String label = SiteViews.textIn(field.get(FormJson.LABEL), view);
        if (FormJson.TYPE_NOTE.equals(type)) {
            // a note is formatted text — sanitized again before it reaches the page
            final String note = RichTextSanitizer.sanitize(label);
            item.put(TemplateData.LABEL, this.withPageAddresses(note, view, model));
        } else {
            item.put(TemplateData.LABEL, label);
        }
        item.put(TemplateData.REQUIRED, field.path(FormJson.REQUIRED).asBoolean(false));
        // formatted hint below the label (described-by the input)
        final String hintText = SiteViews.textIn(field.get(FormJson.HINT), view);
        final String clean = RichTextSanitizer.sanitize(hintText);
        final String hint = this.withPageAddresses(clean, view, model);
        item.put(TemplateData.HINT, hint.isBlank() ? null : hint);
        this.fieldLink(item, field, view, model);
        item.set(TemplateData.MAX_LENGTH, field.has(FormJson.MAX_LENGTH) ? field.get(FormJson.MAX_LENGTH) : null);
        item.set(TemplateData.AUTOCOMPLETE, field.has(FormJson.AUTOCOMPLETE) ? field.get(FormJson.AUTOCOMPLETE) : null);
        final ArrayNode options = item.putArray(TemplateData.OPTIONS);
        for (final JsonNode option : field.path(FormJson.OPTIONS)) {
            final String optionLabel = SiteViews.textIn(option.get(FormJson.LABEL), view);
            options.addObject().put(TemplateData.VALUE, option.path(FormJson.VALUE).asString()).put(TemplateData.LABEL, optionLabel);
        }
        fieldCondition(item, field.get(FormJson.CONDITION));
    }
    /** The link below a field (e.g. to the privacy page), if its page is online in this view; its label, else the title of the page. */
    private void fieldLink(final ObjectNode item, final JsonNode field, final String view, final SiteModel model) {
        final String linkPage = field.path(FormJson.LINK_PAGE_ID).asString(null);
        final PageView linked = linkPage == null ? null : SiteViews.pageIn(model, linkPage, view);
        if (linked == null) {
            item.putNull(TemplateData.LINK);
            return;
        }
        final String linkLabel = SiteViews.textIn(field.get(FormJson.LINK_LABEL), view);
        item.putObject(TemplateData.LINK).put(TemplateData.HREF, linked.path()).put(TemplateData.LABEL, linkLabel.isEmpty() ? linked.title() : linkLabel);
    }
    /** Shown only when an earlier answer fits: data attributes for the script, which also sets "required". Null: always shown. */
    private static void fieldCondition(final ObjectNode item, final JsonNode condition) {
        if (condition == null) {
            item.putNull(TemplateData.CONDITION);
            return;
        }
        final List<String> values = new ArrayList<>();
        condition.path(FormJson.VALUES).forEach(value -> values.add(value.asString()));
        if (condition.hasNonNull(FormJson.VALUE)) {
            values.add(condition.get(FormJson.VALUE).asString());
        }
        item.putObject(TemplateData.CONDITION)
                .put(TemplateData.CONDITION_FIELD, condition.path(FormJson.CONDITION_FIELD).asString())
                .put(TemplateData.TYPE, condition.path(FormJson.TYPE).asString())
                .put(TemplateData.MATCH, String.join(" ", values));
    }
}
