package de.cayu.cms.core.accessibility.boundary;

import java.util.List;

/** The statement as saved (null: none yet) and the barriers the accessibility check finds on the pages now. */
public record StatementStateDto(StatementDto statement, List<BarrierDto> automatic) {
}
