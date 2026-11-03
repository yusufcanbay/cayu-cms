package de.cayu.cms.core.sitetemplate.boundary;

import de.cayu.cms.core.common.TextRules;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** A template opened to work on it: {@code backupName} = name of the template the website is kept as, if it has none. */
public record OpenTemplateDto(@Size(max = 80) @Pattern(regexp = TextRules.PLAIN_ONE_LINE) String backupName) {
}
