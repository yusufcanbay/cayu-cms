-- Signing in over OIDC (ticket #33): a person connected with the login of the installation's provider (one provider per installation). Only people
-- who connected have a row — every column is filled. subject: the fixed id of the person at the provider ("sub"), never the mail address, which some
-- providers let people change. The provider's own settings lie in site_setting "oidc" (secret sealed) or come from the installation (CAYU_OIDC_*).
CREATE TABLE oidc_login (
    user_id      UUID         PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    issuer       VARCHAR(255) NOT NULL,
    subject      VARCHAR(255) NOT NULL,
    date_created TIMESTAMPTZ  NOT NULL,
    UNIQUE (issuer, subject)
);
