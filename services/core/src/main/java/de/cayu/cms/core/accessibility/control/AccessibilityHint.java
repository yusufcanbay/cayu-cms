package de.cayu.cms.core.accessibility.control;

import java.util.Map;

/**
 * Something in the content of a page that makes it harder to use for some people — a hint, never a refusal.
 *
 * @param rule    which rule (in the JSON its key: {@code linkVague}, {@code capitals} …) — the admin explains it in plain language
 * @param blockId the block it is in
 * @param field   the field in that block ({@code text}, {@code items[2].title}), null if unknown
 * @param text    what it is about, short (the link text, the alt text, the beginning of the sentence)
 * @param values  numbers for the explanation ({@code from}/{@code to} of a heading jump, {@code words} of a sentence)
 */
public record AccessibilityHint(AccessibilityRule rule, String blockId, String field, String text, Map<String, String> values) {
}
