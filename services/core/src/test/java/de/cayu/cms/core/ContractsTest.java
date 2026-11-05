package de.cayu.cms.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.accessibility.boundary.StatementDto;
import de.cayu.cms.core.accessibility.control.WordKind;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.component.control.FieldKind;
import de.cayu.cms.core.component.control.MediaKind;
import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.content.entity.RevisionReason;
import de.cayu.cms.core.country.boundary.CountryDto;
import de.cayu.cms.core.navigation.entity.Menu;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The admin compares with the values of these enums and shows a text for each — from services/contracts/enums.json, not written by hand. Here the enums
 * are checked against that file (as the API sends them, in their order), so a value renamed or added in core fails before it is shipped instead of
 * silently breaking the admin. The admin checks its side (contracts.test.js).
 */
class ContractsTest {

    private static final Path ENUMS = Path.of("../contracts/enums.json");

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void everyEnumHasTheValuesOfTheSharedFile() throws IOException {
        final JsonNode file = this.objectMapper.readTree(ENUMS.toFile());
        final Map<String, List<String>> enums = new LinkedHashMap<>();
        enums.put("menu", this.json(Menu.values()));
        enums.put("pageType", this.json(PageType.values()));
        enums.put("pageStatus", this.json(PageStatus.values()));
        enums.put("role", this.json(Role.values()));
        enums.put("auditAction", this.json(AuditAction.values()));
        enums.put("revisionReason", this.json(RevisionReason.values()));
        enums.put("statementStatus", this.json(StatementDto.Status.values()));
        enums.put("addressOrder", this.json(CountryDto.AddressOrder.values()));
        // the name of the list in the files and the setting, not sent as JSON
        enums.put("wordKind", Arrays.stream(WordKind.values()).map(WordKind::key).toList());
        enums.put("fieldKind", this.json(FieldKind.values()));
        enums.put("mediaKind", this.json(MediaKind.values()));

        final List<String> lists = new ArrayList<>();
        file.fieldNames().forEachRemaining(lists::add);
        lists.remove("$comment");
        assertThat(lists).as("lists in enums.json").containsExactlyInAnyOrderElementsOf(enums.keySet());
        enums.forEach((name, values) -> {
            final List<String> shared = new ArrayList<>();
            file.path(name).forEach(value -> shared.add(value.asText()));
            assertThat(values).as("%s against enums.json", name).containsExactlyElementsOf(shared);
        });
    }

    /** As the API sends them: the name, or the value of {@code @JsonValue} (FieldKind "richtext"). */
    private List<String> json(final Enum<?>[] values) {
        return Arrays.stream(values).map(value -> this.objectMapper.convertValue(value, String.class)).toList();
    }
}
