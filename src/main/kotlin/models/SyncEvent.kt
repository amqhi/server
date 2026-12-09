package com.amqhi.models

import io.vertx.core.json.JsonObject
import io.vertx.sqlclient.Row
import java.time.OffsetDateTime
import java.util.UUID

enum class SyncEventType {
    CREATE, UPDATE, MOVE, RESTORE, SOFT_DELETE, DELETE
}

data class SyncEvent(
    val itemId: UUID,
    val deviceId: UUID,
    val itemType: ItemType,
    val type: SyncEventType,
    val occurredAt: OffsetDateTime
) {

    companion object {
        fun from(row: Row): SyncEvent = SyncEvent(
            itemId = row.getUUID("item_id"),
            deviceId = row.getUUID("device_id"),
            itemType = ItemType.valueOf(row.getString("item_type").uppercase()),
            type = SyncEventType.valueOf(row.getString("type").uppercase()),
            occurredAt = row.getOffsetDateTime("occurred_at")
        )
    }
}

data class SyncEventResponse(
    val event: SyncEvent,
    val item: JsonObject
) {
    fun toJson(): JsonObject {
        return JsonObject()
            .put("type", event.type.toString().lowercase())
            .put("occurred_at", event.occurredAt.toString())
            .put("item_type", event.itemType.toString().lowercase())
            .put("item", item)
    }
}
