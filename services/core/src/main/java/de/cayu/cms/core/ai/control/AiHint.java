package de.cayu.cms.core.ai.control;

/**
 * One piece of advice of the AI: the block it is about (null: the page as a whole), the words it refers to, what is
 * hard for whom, and what would be better.
 */
public record AiHint(String blockId, String text, String problem, String suggestion) {
}
