package de.cayu.cms.core.review.boundary;

import java.time.Instant;

/**
 * The review of a page (ticket #8): whether the switch is on, whether the person asking may publish it now (on: reviewers, not their own
 * change — admins always) and may review; waiting = handed in (by whom, when), rejected = the last refusal with its reason. Both null: neither.
 */
public record ReviewDto(boolean enabled, boolean mayPublish, boolean reviewer, Waiting waiting, Rejected rejected) {

    public record Waiting(String by, Instant at) {
    }

    public record Rejected(String by, Instant at, String reason) {
    }
}
