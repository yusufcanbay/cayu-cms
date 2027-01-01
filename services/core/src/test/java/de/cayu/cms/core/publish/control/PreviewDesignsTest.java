package de.cayu.cms.core.publish.control;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.setting.boundary.DesignDto;

import static org.assertj.core.api.Assertions.assertThat;

class PreviewDesignsTest {

    private final PreviewDesigns designs = new PreviewDesigns();

    @Test
    void forgetsTheOldestOnlyBeyondTheLimit() {
        for (int number = 1; number <= PreviewDesigns.KEPT; number++) {
            this.designs.keep("v" + number, DesignDto.DEFAULT);
        }
        assertThat(this.designs.find("v1")).contains(DesignDto.DEFAULT);

        this.designs.keep("one more", DesignDto.DEFAULT);
        assertThat(this.designs.find("v1")).isEmpty();
        assertThat(this.designs.find("v2")).isPresent();
        assertThat(this.designs.find("one more")).isPresent();
    }

    @Test
    void aDesignChosenAgainIsTheNewest() {
        for (int number = 1; number <= PreviewDesigns.KEPT; number++) {
            this.designs.keep("v" + number, DesignDto.DEFAULT);
        }
        this.designs.keep("v1", DesignDto.DEFAULT);
        this.designs.keep("one more", DesignDto.DEFAULT);
        assertThat(this.designs.find("v1")).isPresent();
        assertThat(this.designs.find("v2")).isEmpty();
    }

    @Test
    void knowsNothingWithoutAVersion() {
        assertThat(this.designs.find(null)).isEmpty();
    }
}
