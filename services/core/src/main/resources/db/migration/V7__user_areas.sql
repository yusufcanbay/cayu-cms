-- Rights per area (ticket #34): a person of the editorial team who has areas looks after only those — each area is a page of the main
-- menu with everything below it in the menu (worked out from the menu at each request, so new sub pages belong to it at once). Anchored
-- on the page, not the menu entry: the menu gets new entries each time it is saved. Without areas: the whole website, as before.
CREATE TABLE user_area (
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    page_id UUID NOT NULL REFERENCES page(id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, page_id)
);

-- Who uploaded a file — people with areas change and delete only their own. Only for uploads from now on (files from before have no
-- row: nobody with an area may delete them); the person deleted, the row goes too.
CREATE TABLE media_uploader (
    media_id UUID PRIMARY KEY REFERENCES media(id) ON DELETE CASCADE,
    user_id  UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE
);
