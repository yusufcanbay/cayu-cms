-- The waiting list (ticket #42): per date with registration a switch "waiting list when all places are taken" (off for the dates there are). A
-- registration confirmed while all places are taken gets the status WAITING (event_registration.status) and moves up in the order of date_created.
ALTER TABLE event_registration_setup ADD COLUMN waitlist BOOLEAN NOT NULL DEFAULT FALSE;
