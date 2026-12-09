-- permanently_deleted_at represents the timestamp when an item is permanently deleted.
ALTER TABLE "items" ADD COLUMN "permanently_deleted_at" TIMESTAMPTZ;