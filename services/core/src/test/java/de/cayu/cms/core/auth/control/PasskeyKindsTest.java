package de.cayu.cms.core.auth.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Every kind of device the admin may show has its name there: the kinds are in services/contracts/lists.json, which the admin checks for its texts. */
class PasskeyKindsTest {

    @Test
    void everyKindIsInTheSharedFile() throws IOException {
        final JsonNode file = new ObjectMapper().readTree(Path.of("../contracts/lists.json").toFile());
        final List<String> shared = new ArrayList<>();
        file.path("passkeyKinds").forEach(kind -> shared.add(kind.asText()));
        final Set<String> kinds = new HashSet<>(PasskeyKinds.KINDS.values());
        kinds.add(PasskeyKinds.OTHER);
        assertThat(shared).containsExactlyInAnyOrderElementsOf(kinds);
    }
}
