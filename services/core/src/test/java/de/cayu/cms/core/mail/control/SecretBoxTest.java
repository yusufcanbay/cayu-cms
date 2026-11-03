package de.cayu.cms.core.mail.control;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Secrets (mail password, webhook keys) sealed with the key of the installation — and what happens without it. */
class SecretBoxTest {

    @Test
    void sealedSecretOpensOnlyWithTheSameKey() {
        final SecretBox box = this.box("schluessel-eins");
        final String sealed = box.seal("Geheim-123!");
        assertThat(sealed).startsWith("v1:").doesNotContain("Geheim");
        assertThat(box.open(sealed)).isEqualTo("Geheim-123!");
        // the same secret sealed twice looks different (a new nonce each time)
        assertThat(box.seal("Geheim-123!")).isNotEqualTo(sealed);

        // CAYU_SESSION_KEY changed, or the stored value damaged: no secret — never an error page
        assertThat(this.box("schluessel-zwei").open(sealed)).isNull();
        assertThat(box.open("v1:kaputt!")).isNull();
        assertThat(box.open("v1:" + "A".repeat(40))).isNull();
        assertThat(box.open("ohne-vorsilbe")).isNull();
        assertThat(box.open(null)).isNull();
    }

    private SecretBox box(final String key) {
        final SecretBox box = new SecretBox();
        box.sessionKey = Optional.of(key);
        return box;
    }
}
