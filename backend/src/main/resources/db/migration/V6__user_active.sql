-- Deactivated accounts cannot sign in, are not offered as responsible and receive no e-mail.
ALTER TABLE app_users ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE;
