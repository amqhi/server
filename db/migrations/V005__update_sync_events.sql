-- Previously, sync event acknowledgements were managed using an integer bitmask.
-- Once all device bits were set (e.g., `000011`), the event was considered fully acknowledged and deleted.
--
-- However, this approach could cause integer overflow issues and limit the maximum number of logged-in devices.
--
-- The updated architecture creates separate sync events for each logged-in device. Each event is deleted independently when acknowledged by its corresponding device.

BEGIN;

-- 1. Extract events that have not yet been received by each device
CREATE TEMP TABLE sync_events_migration
ON COMMIT DROP AS
SELECT
    e.item_id,
    e.user_id,
    d.id AS device_id,
    e.item_type,
    e.type,
    e.occurred_at
FROM sync_events e
         INNER JOIN user_devices d
                    ON d.user_id = e.user_id
WHERE (COALESCE(e.synced_devices, 0) & d.bit_mask) = 0;


-- 2. Drop the existing table
DROP TABLE sync_events;


-- 3. Create the new table with device-specific events
CREATE TABLE sync_events (
                             item_id UUID NOT NULL,
                             user_id UUID NOT NULL
                                 REFERENCES users(id) ON DELETE CASCADE,
                             device_id UUID NOT NULL
                                 REFERENCES user_devices(id) ON DELETE CASCADE,
                             item_type ITEM_TYPE NOT NULL,
                             type SYNC_EVENT_TYPE NOT NULL,
                             occurred_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

                             PRIMARY KEY (item_id, device_id)
);


-- 4. Restore pending events for each device
INSERT INTO sync_events (
    item_id,
    user_id,
    device_id,
    item_type,
    type,
    occurred_at
)
SELECT
    item_id,
    user_id,
    device_id,
    item_type,
    type,
    occurred_at
FROM sync_events_migration;


-- 5. Create an index for device-specific event retrieval
CREATE INDEX sync_events_device_occurred_idx
    ON sync_events (device_id, occurred_at);

COMMIT;