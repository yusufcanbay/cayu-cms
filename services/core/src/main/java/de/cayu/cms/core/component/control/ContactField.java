package de.cayu.cms.core.component.control;

import java.util.Arrays;
import java.util.List;

/**
 * The fields of an address of the website (setting "addresses", shown by the contact box {@code components/contact-box.json}): who the website is and
 * how to reach it, in the order of an address — each with its placeholder in a website template ({@code [[PLZ]]}: the format of the template files,
 * the same in every language). The footer of the theme, the export of a website as a template and applying one go by these, never by their position.
 */
public enum ContactField {

    NAME("name", "Name"),
    STREET("street", "Straße und Hausnummer"),
    POSTAL_CODE("postalCode", "PLZ"),
    CITY("city", "Ort"),
    PHONE("phone", "Telefon"),
    EMAIL("email", "E-Mail");

    /** The type of the block. */
    public static final String BLOCK = "contact-box";
    /** Its field that names the address it shows (none: the main address). */
    public static final String ADDRESS = "address";
    /** Its option to show the address as a QR code with a link to save it as a contact (off: nothing of it on the website). */
    public static final String SHOW_QR = "showQr";

    private final String key;
    private final String placeholder;

    ContactField(final String key, final String placeholder) {
        this.key = key;
        this.placeholder = placeholder;
    }

    /** The name of the field in the block ({@code postalCode}). */
    public String key() {
        return this.key;
    }

    /** Its placeholder in a website template, without the brackets ({@code PLZ}). */
    public String placeholder() {
        return this.placeholder;
    }

    /** All keys, in the order of an address. */
    public static List<String> keys() {
        return Arrays.stream(values()).map(ContactField::key).toList();
    }

    /** All placeholders, in the order of an address. */
    public static List<String> placeholders() {
        return Arrays.stream(values()).map(ContactField::placeholder).toList();
    }
}
