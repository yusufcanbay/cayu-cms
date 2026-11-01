package de.cayu.cms.core.publish.control;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EditMarksTest {

    @Test
    void marksShowOnlyInTheEditor() {
        assertThat(EditMarks.ON.field("text").toString()).isEqualTo(" data-cayu-field=\"text\"");
        assertThat(EditMarks.ON.entry("items", 2).toString()).isEqualTo(" data-cayu-entry=\"items[2]\"");
        assertThat(EditMarks.ON.menuEntry(3).toString()).isEqualTo(" data-cayu-menu-entry=\"3\"");
        assertThat(EditMarks.OFF.field("text").toString()).isEmpty();
        assertThat(EditMarks.OFF.menuEntry(3).toString()).isEmpty();
    }

    @Test
    void emptyValuesStayEmptyOrLeaveTheMarkOut() {
        assertThat(EditMarks.ON.pageDate(null).toString()).isEqualTo(" data-cayu-page-date=\"\"");
        assertThat(EditMarks.ON.menuLink(null).toString()).isEmpty();
        assertThat(EditMarks.ON.menuLink("abc").toString()).isEqualTo(" data-cayu-page=\"abc\"");
    }

    @Test
    void valuesCannotLeaveTheAttribute() {
        assertThat(EditMarks.ON.field("a\"><script>").toString())
                .isEqualTo(" data-cayu-field=\"a&quot;&gt;&lt;script&gt;\"");
        assertThat(EditMarks.ON.crop("team", 0, "image", "/media/a.jpg?x=1&y=\"2\"").toString())
                .isEqualTo(" data-cayu-crop=\"team[0].image\" data-cayu-crop-src=\"/media/a.jpg?x=1&amp;y=&quot;2&quot;\"");
    }
}
