-- Previously, sync events represented item changes only.
-- They can now represent other types of changes, such as user profile updates or browsing history updates.
-- For non-item sync events, item_id and item_type will contain arbitrary values.
ALTER TYPE "sync_event_type" ADD VALUE 'update_profile';