-- The webhook of a form moves into a table of its own: only some forms have one (a row = answers go there, no row = by mail), and it is saved on its
-- own beside the form. As columns of form it counted as a change of the form, and two people were told of a conflict that was none.
-- secret: the key for the signature, sealed. auth: how CaYu signs in at the endpoint, sealed JSON; NULL = no sign-in.
CREATE TABLE form_webhook (
    form_id       UUID           PRIMARY KEY REFERENCES form (id) ON DELETE CASCADE,
    url           VARCHAR(1000)  NOT NULL,
    secret        TEXT           NOT NULL,
    auth          TEXT,
    date_created  TIMESTAMPTZ,
    date_modified TIMESTAMPTZ,
    version       BIGINT         NOT NULL DEFAULT 0
);

-- every webhook has its key; should one lack it, the empty one cannot be opened and the answers are mailed, as before — no reason to stop the update
INSERT INTO form_webhook (form_id, url, secret, auth, date_created, date_modified)
SELECT id, webhook_url, COALESCE(webhook_secret, ''), webhook_auth, date_modified, date_modified
FROM form
WHERE webhook_url IS NOT NULL;

ALTER TABLE form
    DROP COLUMN webhook_url,
    DROP COLUMN webhook_secret,
    DROP COLUMN webhook_auth;
