package de.cayu.cms.core.ai.boundary;

import de.cayu.cms.core.ai.control.AiHint;

import java.util.List;

/** The AI's view of one page — advice, never a decision; with who gave it. */
public record AiCheckDto(List<AiHint> hints, String provider, String model) {
}
