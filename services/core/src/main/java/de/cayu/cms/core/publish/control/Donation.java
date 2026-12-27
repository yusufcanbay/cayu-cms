package de.cayu.cms.core.publish.control;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.util.Currency;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import de.cayu.cms.core.common.Iban;
import de.cayu.cms.core.common.QrCodes;

/**
 * The bank account of a donation block (ticket #54) for its template: the IBAN and the amount as people read them, and the QR code banking apps fill a
 * transfer from — EPC069-12 "Quick Response Code: Guidelines to Enable Data Capture for the Initiation of a SEPA Credit Transfer", in Germany "GiroCode".
 */
final class Donation {

    static final String HOLDER = "holder";
    static final String IBAN = "iban";
    static final String PURPOSE = "purpose";
    static final String AMOUNT = "amount";
    /** For the template: the IBAN in groups of four, the amount with its currency, the code as SVG — null for none. */
    static final String IBAN_SHOWN = "ibanShown";
    static final String AMOUNT_SHOWN = "amountShown";
    static final String CODE = "code";

    /** Fixed head after EPC069-12: service tag, version 002 (the BIC may be empty), UTF-8 (1), SEPA transfer. */
    private static final List<String> HEAD = List.of("BCD", "002", "1", "SCT");
    /** SEPA transfers are in euro only (EPC069-12). */
    private static final String EURO = "EUR";
    /** Cents: the amount has two decimal places. */
    private static final int DECIMALS = 2;
    private static final String NONE = "";

    private Donation() {
    }

    /** The values of the block with what the template shows; the code only with a holder and a right IBAN — a wrong one, stored by hand, never gets one. */
    static Map<String, Object> shown(final Map<String, Object> values, final Locale locale) {
        final String holder = text(values, HOLDER);
        final String iban = Iban.normalized(text(values, IBAN));
        final BigDecimal amount = amountOf(values);
        final Map<String, Object> result = new HashMap<>(values);
        result.put(IBAN_SHOWN, Iban.grouped(iban));
        result.put(AMOUNT_SHOWN, null);
        if (amount != null) {
            final NumberFormat format = NumberFormat.getCurrencyInstance(locale);
            format.setCurrency(Currency.getInstance(EURO));
            result.put(AMOUNT_SHOWN, format.format(amount));
        }
        result.put(CODE, null);
        if (!holder.isEmpty() && Iban.isValid(iban)) {
            result.put(CODE, QrCodes.svg(transfer(holder, iban, amount, text(values, PURPOSE))));
        }
        return result;
    }

    /** The text of the code, a line for each part; BIC, purpose code and structured reference stay empty. Without an amount the app asks for it. */
    static String transfer(final String holder, final String iban, final BigDecimal amount, final String reference) {
        final String bic = NONE;
        final String purposeCode = NONE;
        final String structured = NONE;
        String euros = NONE;
        if (amount != null) {
            euros = EURO + amount.toPlainString();
        }
        return String.join("\n", HEAD) + "\n" + String.join("\n", bic, holder, iban, euros, purposeCode, structured, reference);
    }

    private static BigDecimal amountOf(final Map<String, Object> values) {
        if (values.get(AMOUNT) instanceof final Number number) {
            return new BigDecimal(number.toString()).setScale(DECIMALS, RoundingMode.HALF_UP);
        }
        return null;
    }

    private static String text(final Map<String, Object> values, final String field) {
        if (values.get(field) instanceof final String text) {
            return text.strip();
        }
        return NONE;
    }
}
