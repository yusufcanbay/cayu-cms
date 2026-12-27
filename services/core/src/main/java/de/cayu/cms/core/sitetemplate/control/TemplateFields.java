package de.cayu.cms.core.sitetemplate.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import de.cayu.cms.core.address.control.AddressBook;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.component.control.FieldSchema;
import de.cayu.cms.core.form.boundary.FormDto;
import de.cayu.cms.core.media.boundary.MediaDto;

/**
 * The values of the blocks as a website template writes them ({@link SiteTemplateExport}): texts in the main language only, photos, forms, addresses
 * and categories by their key in the template, links to pages as the pages' addresses — the ids of this website mean nothing elsewhere.
 */
@ApplicationScoped
public class TemplateFields {

    /** Start of the key of an address besides the main one in the template: {@code a1}, {@code a2} … ({@code $address:a1}). */
    private static final String ADDRESS_KEY = "a";
    /** Start of the key of a photo in the template: {@code m1}, {@code m2} … ({@code $media:m1}, its file {@code m1.jpg}). */
    private static final String MEDIA_KEY = "m";
    /** Start of the key of a form in the template: {@code f1}, {@code f2} … ({@code $form:f1}). */
    private static final String FORM_KEY = "f";

    @Inject
    ObjectMapper objectMapper;

    /** Ids of what the pages use, collected while they are written. */
    static final class Refs {
        final String language;
        final Map<UUID, MediaDto> images;
        final Map<UUID, FormDto> forms;
        final Map<String, String> pageAddresses;
        final AddressBook addresses;
        /** The categories of dates the template brings, by their key ({@code c1}). */
        final Map<UUID, String> categoryKeys;
        final List<UUID> usedImages = new ArrayList<>();
        final List<UUID> usedForms = new ArrayList<>();
        /** Addresses besides the main one, in the order the pages show them — their key in the template is {@code a1}, {@code a2} … by it. */
        final List<String> usedAddresses = new ArrayList<>();

        Refs(final String language, final Map<UUID, MediaDto> images, final Map<UUID, FormDto> forms,
             final Map<String, String> pageAddresses, final AddressBook addresses, final Map<UUID, String> categoryKeys) {
            this.language = language;
            this.categoryKeys = categoryKeys;
            this.images = images;
            this.forms = forms;
            this.pageAddresses = pageAddresses;
            this.addresses = addresses;
        }
    }

    /** Texts in the main language only; photos, forms and links to pages as the template writes them. */
    void fields(final Map<String, FieldSchema> fields, final ObjectNode data, final Refs refs) {
        final List<String> names = new ArrayList<>();
        data.propertyNames().iterator().forEachRemaining(names::add);
        for (final String name : names) {
            final FieldSchema field = fields.get(name);
            JsonNode value = data.get(name);
            if (field == null || value == null || value.isNull()) {
                continue;
            }
            if (field.translatable()) {
                if (!value.isObject() || !value.has(refs.language)) {
                    data.remove(name);
                    continue;
                }
                final ObjectNode only = this.objectMapper.createObjectNode();
                only.set(refs.language, value.get(refs.language));
                data.set(name, only);
                value = only.get(refs.language);
            }
            final JsonNode replaced = this.value(field, value, refs);
            if (replaced == null) {
                data.remove(name);
            } else if (field.translatable()) {
                ((ObjectNode) data.get(name)).set(refs.language, replaced);
            } else {
                data.set(name, replaced);
            }
        }
    }

    /**
     * The value as the template writes it; null to leave it out (a target of a form, posts chosen by hand …). Every kind of field has its case —
     * a new kind does not compile until it says how it is exported.
     */
    private JsonNode value(final FieldSchema field, final JsonNode value, final Refs refs) {
        return switch (field.kind()) {
            case LIST -> this.list(field, value, refs);
            case MEDIA -> this.reference(value, refs.images.keySet(), refs.usedImages, TemplateJson.MEDIA_REF, id -> this.mediaKey(id, refs));
            case FORM -> this.reference(value, refs.forms.keySet(), refs.usedForms, TemplateJson.FORM_REF, id -> this.formKey(id, refs));
            // further targets of a form stay with the website (addresses, secrets); posts are chosen by hand by their id
            case TARGET, POSTS -> null;
            // nobody who takes over a template may collect donations for the account of another
            case IBAN -> null;
            case CATEGORIES -> this.categories(value, refs);
            case ADDRESS -> this.address(value, refs);
            case URL -> this.pageAddress(value, refs);
            case RICHTEXT -> this.withAddresses(value, refs);
            // the same on every website
            case TEXT, MULTILINE, NUMBER, BOOLEAN, CHOICE, EMAIL, PHONE, TIME, DATE, ICON -> value;
        };
    }

    /** Categories of dates by their key in the template ({@code $category:c1}); one the template does not bring is left out — none left: all dates. */
    private JsonNode categories(final JsonNode value, final Refs refs) {
        final ArrayNode keys = this.objectMapper.createArrayNode();
        for (final JsonNode id : value) {
            final UUID category = TextRules.uuidOrNull(id.asString());
            if (category != null && refs.categoryKeys.containsKey(category)) {
                keys.add(TemplateJson.CATEGORY_REF + refs.categoryKeys.get(category));
            }
        }
        if (keys.isEmpty()) {
            return null;
        }
        return keys;
    }

    /** Each entry of a list with its own fields, as the template writes them. */
    private JsonNode list(final FieldSchema field, final JsonNode value, final Refs refs) {
        if (value.isArray()) {
            value.forEach(item -> {
                if (item.isObject()) {
                    this.fields(field.fields(), (ObjectNode) item, refs);
                }
            });
        }
        return value;
    }

    /**
     * A photo or a form by its key in the template ({@code $media:m1}, {@code $form:f1}) instead of its id — the id means nothing elsewhere.
     * One the template does not bring (deleted, not shared) is left out; each comes along once.
     */
    private JsonNode reference(final JsonNode value, final Set<UUID> known, final List<UUID> used, final String prefix, final Function<UUID, String> key) {
        final UUID id = TextRules.uuidOrNull(value.asString());
        if (id == null || !known.contains(id)) {
            return null;
        }
        if (!used.contains(id)) {
            used.add(id);
        }
        return this.objectMapper.getNodeFactory().stringNode(prefix + key.apply(id));
    }

    /**
     * An address of the website as the template names it: none for the main one (the template makes it from the basics) or one that is gone,
     * {@code $address:a2} for the others — they come along in the template.
     */
    private JsonNode address(final JsonNode value, final Refs refs) {
        final ObjectNode shown = refs.addresses.shown(value.asString());
        if (shown == null || shown == refs.addresses.main()) {
            return null;
        }
        final String id = shown.path(AddressBook.ID).asString();
        if (!refs.usedAddresses.contains(id)) {
            refs.usedAddresses.add(id);
        }
        return this.objectMapper.getNodeFactory().stringNode(TemplateJson.ADDRESS_REF + addressKey(refs.usedAddresses.indexOf(id)));
    }

    /** The addresses besides the main one that the pages show, each with its key. */
    ArrayNode addresses(final Refs refs) {
        final ArrayNode list = this.objectMapper.createArrayNode();
        for (int index = 0; index < refs.usedAddresses.size(); index++) {
            final ObjectNode entry = list.addObject();
            entry.put(TemplateJson.KEY, addressKey(index));
            entry.setAll(AddressBook.values(refs.addresses.find(refs.usedAddresses.get(index))));
        }
        return list;
    }

    private static String addressKey(final int index) {
        return keyOf(ADDRESS_KEY, index);
    }

    /** A link to a page of this website ({@code page:<id>}) as the page's address in the template; other addresses as they are. */
    private JsonNode pageAddress(final JsonNode value, final Refs refs) {
        if (!Urls.isPageLink(value.asString())) {
            return value;
        }
        final String address = refs.pageAddresses.get(value.asString());
        return address == null ? null : this.objectMapper.getNodeFactory().stringNode(address);
    }

    /**
     * Links to pages ({@code page:<id>}) in formatted text — anywhere in {@code node} — as the pages' addresses: the ids
     * of this website mean nothing elsewhere, the addresses come along with the pages.
     */
    JsonNode withAddresses(final JsonNode node, final Refs refs) {
        return switch (node.getNodeType()) {
            case STRING -> this.textWithAddresses(node, refs);
            case OBJECT -> this.objectWithAddresses(node, refs);
            case ARRAY -> this.arrayWithAddresses(node, refs);
            // nothing that can hold a link
            case BINARY, BOOLEAN, MISSING, NULL, NUMBER, POJO -> node;
        };
    }

    /** A text with every {@code page:<id>} replaced by the page's address; one without a link as it is. */
    private JsonNode textWithAddresses(final JsonNode text, final Refs refs) {
        if (!text.asString().contains(Urls.PAGE_PREFIX)) {
            return text;
        }
        String html = text.asString();
        for (final Map.Entry<String, String> page : refs.pageAddresses.entrySet()) {
            html = html.replace(page.getKey(), page.getValue());
        }
        return this.objectMapper.getNodeFactory().stringNode(html);
    }

    /** A copy of the object, each value with the addresses (a text per view: {@code {"de": "…", "en": "…"}}). */
    private JsonNode objectWithAddresses(final JsonNode object, final Refs refs) {
        final ObjectNode copy = this.objectMapper.createObjectNode();
        object.properties().forEach(entry -> copy.set(entry.getKey(), this.withAddresses(entry.getValue(), refs)));
        return copy;
    }

    /** A copy of the list, each item with the addresses. */
    private JsonNode arrayWithAddresses(final JsonNode array, final Refs refs) {
        final ArrayNode copy = this.objectMapper.createArrayNode();
        array.forEach(item -> copy.add(this.withAddresses(item, refs)));
        return copy;
    }

    String mediaKey(final UUID id, final Refs refs) {
        return keyOf(MEDIA_KEY, refs.usedImages.indexOf(id));
    }

    String formKey(final UUID id, final Refs refs) {
        return keyOf(FORM_KEY, refs.usedForms.indexOf(id));
    }

    String fileOf(final UUID id, final Refs refs) {
        final String mimeType = refs.images.get(id).mimeType();
        final String ending = TemplatePhotos.ending(mimeType).orElseThrow();
        return this.mediaKey(id, refs) + "." + ending;
    }

    /** The key of the thing at {@code index} of its list: the start, then its number counted from 1 as people count ({@code a1} for the first). */
    private static String keyOf(final String start, final int index) {
        return start + (index + 1);
    }
}
