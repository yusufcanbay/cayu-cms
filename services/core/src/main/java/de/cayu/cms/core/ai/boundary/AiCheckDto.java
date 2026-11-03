package de.cayu.cms.core.ai.boundary;

import java.util.List;

import de.cayu.cms.core.ai.control.AiHint;

/** The AI's view of one page — advice, never a decision; with who gave it. */
public record AiCheckDto(List<AiHint> hints, String provider, String model) {
}
