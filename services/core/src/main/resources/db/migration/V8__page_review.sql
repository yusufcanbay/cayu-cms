-- Four-eyes principle (ticket #8), off by default (setting "review"). When on, the editorial team hands a page in for review; people with the
-- role REVIEWER (or admins) publish it — not the one who changed it last (admins may publish their own changes).
INSERT INTO role (name) VALUES ('REVIEWER');

-- A person's mail address, freely given — for the mails of the review. Not everybody has one, so a table of its own.
CREATE TABLE user_mail (
    user_id UUID         PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    address VARCHAR(254) NOT NULL
);

-- A page waiting for review: one row while it waits. The person gone, the request goes with them.
CREATE TABLE page_review (
    page_id      UUID        PRIMARY KEY REFERENCES page(id) ON DELETE CASCADE,
    submitted_by UUID        NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    submitted_at TIMESTAMPTZ NOT NULL
);

-- The last refusal of a page, with its reason — shown at the page until it is handed in again or published.
CREATE TABLE page_rejection (
    page_id     UUID         PRIMARY KEY REFERENCES page(id) ON DELETE CASCADE,
    rejected_by UUID         NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    rejected_at TIMESTAMPTZ  NOT NULL,
    reason      VARCHAR(500) NOT NULL
);
