package de.cayu.cms.core.auth.control;

import java.util.HashSet;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Recovery codes: ten different ones, easy to type from paper. */
class RecoveryCodesTest {

    @Test
    void tenDifferentCodes() {
        final List<String> codes = RecoveryCodes.create();
        assertThat(codes).hasSize(RecoveryCodes.COUNT).allMatch(code -> code.matches("[a-z2-9]{4}-[a-z2-9]{4}"));
        assertThat(new HashSet<>(codes)).hasSize(RecoveryCodes.COUNT);
    }

    @Test
    void typedLikeOnPaper() {
        assertThat(RecoveryCodes.normalized("k7mq-2xpa")).isEqualTo("k7mq-2xpa");
        assertThat(RecoveryCodes.normalized(" K7MQ 2XPA ")).isEqualTo("k7mq-2xpa");
        assertThat(RecoveryCodes.normalized("k7mq2xpa")).isEqualTo("k7mq-2xpa");
        assertThat(RecoveryCodes.normalized("123456")).isNull();
        assertThat(RecoveryCodes.normalized("k7mq-2xp")).isNull();
        assertThat(RecoveryCodes.normalized("k7mq-2xp!")).isNull();
        assertThat(RecoveryCodes.normalized(null)).isNull();
        assertThat(RecoveryCodes.hash("k7mq-2xpa")).hasSize(64).isNotEqualTo("k7mq-2xpa");
    }
}
