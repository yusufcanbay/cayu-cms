package de.cayu.cms.core.address.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.function.Supplier;

import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.component.control.ContentContext;

/**
 * The addresses of a website as they are stored (setting "addresses": {@code {"list": [...]}} — a setting is a JSON object): a list of {@code {"id",
 * "name", "street", "postalCode", "city", "phone", "email"}}, empty fields left out. The first is the main address — the footer shows it, and so does a contact box that names none or one that is
 * gone. As the context of the content steps it keeps each address once: one with the same values is used again.
 */
public final class AddressBook implements ContentContext {

    /** The id of an address in the list. */
    public static final String ID = "id";
    /** The list in the stored setting. */
    public static final String LIST = "list";

    private final ArrayNode list;
    private final Supplier<String> newId;

    /** The list (changed in place), with how a new address gets its id. */
    public AddressBook(final ArrayNode list, final Supplier<String> newId) {
        this.list = list;
        this.newId = newId;
    }

    /** The setting as it is stored, of this list. */
    public static ObjectNode stored(final ArrayNode list) {
        final ObjectNode stored = JsonNodeFactory.instance.objectNode();
        stored.set(LIST, list);
        return stored;
    }

    /** A copy of the list of the stored setting — what is not an address with an id (a broken value) left out. */
    public static ArrayNode listOf(final JsonNode stored) {
        final ArrayNode list = JsonNodeFactory.instance.arrayNode();
        if (stored == null || !stored.path(LIST).isArray()) {
            return list;
        }
        for (final JsonNode address : stored.path(LIST)) {
            if (address.isObject() && address.path(ID).isTextual()) {
                final ObjectNode copy = values(address);
                copy.put(ID, address.path(ID).asText());
                list.add(copy);
            }
        }
        return list;
    }

    /** Only the fields of an address ({@link ContactField}), stripped, the empty ones left out — without its id. */
    public static ObjectNode values(final JsonNode address) {
        final ObjectNode values = JsonNodeFactory.instance.objectNode();
        for (final String key : ContactField.keys()) {
            final JsonNode value = address.path(key);
            if (value.isTextual() && !value.asText().isBlank()) {
                values.put(key, value.asText().strip());
            }
        }
        return values;
    }

    public ArrayNode list() {
        return this.list;
    }

    /** The main address, or null while there is none. */
    public ObjectNode main() {
        return this.list.isEmpty() ? null : (ObjectNode) this.list.get(0);
    }

    /** The address with this id, or null. */
    public ObjectNode find(final String id) {
        if (id == null) {
            return null;
        }
        for (final JsonNode address : this.list) {
            if (id.equals(address.path(ID).asText())) {
                return (ObjectNode) address;
            }
        }
        return null;
    }

    /** What a block that names {@code id} shows: that address — the main one if it names none or one that is gone; null without any. */
    public ObjectNode shown(final String id) {
        final ObjectNode found = this.find(id);
        return found != null ? found : this.main();
    }

    /** Takes this address (one of the list) out of the list. */
    public void remove(final ObjectNode address) {
        for (int index = this.list.size() - 1; index >= 0; index--) {
            if (this.list.get(index) == address) {
                this.list.remove(index);
            }
        }
    }

    /** The id of an address with the same values, or of a new one at the end of the list. */
    @Override
    public String address(final ObjectNode values) {
        final ObjectNode wanted = values(values);
        for (final JsonNode address : this.list) {
            if (values(address).equals(wanted)) {
                return address.path(ID).asText();
            }
        }
        final String id = this.newId.get();
        final ObjectNode added = wanted.deepCopy();
        added.put(ID, id);
        this.list.add(added);
        return id;
    }
}
