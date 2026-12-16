-- The switch "sign in only with a passkey" becomes the allowed ways (ticket #33): password + code and the login of the school or company, each on or
-- off; a passkey always works. "Only with a passkey" on meant: no password + code — the login stays allowed, so for nobody anything changes.
INSERT INTO site_setting (key, value, date_created, date_modified)
SELECT 'signInWays', jsonb_build_object('password', false, 'oidc', true), now(), now()
FROM site_setting WHERE key = 'passkeyOnly' AND (value ->> 'enabled')::boolean;

DELETE FROM site_setting WHERE key = 'passkeyOnly';
