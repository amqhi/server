-- Previously, a subtitle column was considered potentially necessary,
-- but it seems unnecessary for a note-taking app.
-- Instead, title, preview, and thumbnail_id will be used to represent note items in listview or gridview in apps.
--
-- The title was previously nullable because users could optionally set
-- a custom title. When no custom title was provided, the app had to
-- extract the title and preview from the note content on every launch.
-- This could introduce additional startup overhead, especially when
-- dealing with a large number of notes.
--
-- Now, both title and preview are NOT NULL and default to an empty string.
-- If a title or preview is manually set, the corresponding flag will be stored in the style column.

ALTER TABLE "notes" RENAME COLUMN "subtitle" TO "preview";

UPDATE "notes"
SET "title" = ''
WHERE "title" IS NULL;

UPDATE "notes"
SET "preview" = ''
WHERE "preview" IS NULL;

ALTER TABLE "notes"
    ALTER COLUMN "title" SET DEFAULT '',
    ALTER COLUMN "title" SET NOT NULL,
    ALTER COLUMN "preview" SET DEFAULT '',
    ALTER COLUMN "preview" SET NOT NULL;

ALTER TABLE "notes"
    ADD COLUMN "thumbnail_id" UUID REFERENCES "items"("id") ON DELETE SET NULL;