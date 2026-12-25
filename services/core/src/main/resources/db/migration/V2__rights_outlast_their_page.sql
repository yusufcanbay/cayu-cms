-- The rights of a person per area (user_area) and per category of dates (user_event_category) no longer go with the page or category. "No row" means
-- the whole website or all dates, so a deleted page (or an import, which takes all pages out and puts them back) gave a limited person every
-- right. Now the row stays: the person stays limited, and a page that comes back under its id (import, new version put aside) is their area again.
-- Without the foreign keys the ids may name something that is gone — that gives no right. The person deleted, their rows still go.
ALTER TABLE user_area DROP CONSTRAINT user_area_page_id_fkey;
ALTER TABLE user_event_category DROP CONSTRAINT user_event_category_category_id_fkey;
