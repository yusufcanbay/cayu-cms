-- The secret of the app code is kept sealed (SecretBox, AES-GCM with the session key) instead of as plain text, so a database backup alone
-- no longer gives away the second factor. Sealed it is longer than the 32 characters of Base32: "v1:" plus Base64 of nonce, secret and tag.
-- Rows from before stay plain until their next sign-in, which seals them (PasswordLoginService.acceptCode).
ALTER TABLE password_login ALTER COLUMN totp_secret TYPE VARCHAR(255);
