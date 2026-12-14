package de.cayu.cms.core.auth.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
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
        final JsonNode file = JsonMapper.builder().build().readTree(Path.of("../contracts/lists.json").toFile());
        final List<String> shared = new ArrayList<>();
        file.path("passkeyKinds").forEach(kind -> shared.add(kind.asString()));
        final Set<String> kinds = new HashSet<>(PasskeyKinds.KINDS.values());
        kinds.add(PasskeyKinds.OTHER);
        assertThat(shared).containsExactlyInAnyOrderElementsOf(kinds);
    }
}
