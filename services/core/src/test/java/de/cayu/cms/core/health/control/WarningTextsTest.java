package de.cayu.cms.core.health.control;

import java.lang.reflect.Proxy;
import java.util.Locale;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.publish.control.MailMessages;

import static org.assertj.core.api.Assertions.assertThat;

/** Each part and each problem of a warning mail has its own text — none left out, none swapped with another. */
class WarningTextsTest {

    /** Texts that are the name of the method asked: "warningPartDatabase" for the part DATABASE. */
    private static final MailMessages NAMES = (MailMessages) Proxy.newProxyInstance(MailMessages.class.getClassLoader(),
            new Class<?>[] {MailMessages.class}, (proxy, method, arguments) -> method.getName());

    @Test
    void everyPartHasItsOwnText() {
        for (final HealthPart part : HealthPart.values()) {
            assertThat(WarningTexts.part(NAMES, part)).isEqualTo("warningPart" + camel(part.name()));
        }
    }

    @Test
    void everyProblemHasItsOwnText() {
        for (final HealthProblem problem : HealthProblem.values()) {
            assertThat(WarningTexts.problem(NAMES, problem)).isEqualTo("warningProblem" + camel(problem.name()));
        }
    }

    /** NOT_WRITABLE → NotWritable, as the methods are named. */
    private static String camel(final String constant) {
        final StringBuilder name = new StringBuilder();
        for (final String word : constant.split("_")) {
            name.append(word.charAt(0)).append(word.substring(1).toLowerCase(Locale.ROOT));
        }
        return name.toString();
    }
}
