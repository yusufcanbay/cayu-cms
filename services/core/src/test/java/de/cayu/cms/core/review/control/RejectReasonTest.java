package de.cayu.cms.core.review.control;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.review.entity.PageRejection;

import static org.assertj.core.api.Assertions.assertThat;

/** The reason for refusing a page: from one character up to the limit taken, empty or one more refused. */
class RejectReasonTest {

    @Test
    void reasonFromOneCharacterToTheLimit() {
        assertThat(ReviewService.fitsAsReason("x")).isTrue();
        assertThat(ReviewService.fitsAsReason("x".repeat(PageRejection.MAX_REASON))).isTrue();
        assertThat(ReviewService.fitsAsReason("")).isFalse();
        assertThat(ReviewService.fitsAsReason("x".repeat(PageRejection.MAX_REASON + 1))).isFalse();
    }
}
