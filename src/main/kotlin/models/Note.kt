package com.amqhi.models

import com.amqhi.utils.getStringOrNull
import io.vertx.core.json.JsonObject
import io.vertx.sqlclient.Row
import java.time.OffsetDateTime
import java.util.UUID

data class Note(
    override val id: UUID,
    override val userId: UUID,
    override val type: ItemType = ItemType.NOTE,
    override val name: String?,
    override val createdAt: OffsetDateTime,
    override val updatedAt: OffsetDateTime,
    override val deletedAt: OffsetDateTime?,
    override val parentId: UUID?,
    override val encrypted: Boolean,
    val title: String,
    val preview: String,
    val thumbnailId: UUID?,
    val content: JsonObject,
    val style: JsonObject?,
    override val eventAt: OffsetDateTime?,
    override val comment: String?,
    override val appScope: Int,
) : ItemCore, ItemAttributesCore {
    override fun toSummaryJson(): JsonObject {
        val contentSummary = content
        // TODO: truncate note content for summary
        return JsonObject()
            .put("id", id.toString())
            .put("type", type.toString().lowercase())
            .put("name", name)
            .put("created_at", createdAt.toString())
            .put("updated_at", updatedAt.toString())
            .put("deleted_at", deletedAt?.toString())
            .put("event_at", eventAt?.toString())
            .put("parent_id", parentId?.toString())
            .put("encrypted", encrypted)
            .put("comment", comment)
            .put("app_scope", appScopeToJsonArray(appScope))
            .put("title", title)
            .put("preview", preview)
            .put("thumbnail_id", thumbnailId?.toString())
            .put("content", contentSummary)
            .put("style", style)
    }

    override fun toJson(): JsonObject {
        return JsonObject()
            .put("id", id.toString())
            .put("type", type.toString().lowercase())
            .put("name", name)
            .put("created_at", createdAt.toString())
            .put("updated_at", updatedAt.toString())
            .put("deleted_at", deletedAt?.toString())
            .put("event_at", eventAt?.toString())
            .put("parent_id", parentId?.toString())
            .put("encrypted", encrypted)
            .put("comment", comment)
            .put("app_scope", appScopeToJsonArray(appScope))
            .put("title", title)
            .put("preview", preview)
            .put("thumbnail_id", thumbnailId?.toString())
            .put("content", content)
            .put("style", style)
    }

    companion object {
        fun from(row: Row): Note = Note(
            id = row.getUUID("id"),
            userId = row.getUUID("user_id"),
            name = row.getStringOrNull("name"),
            createdAt = row.getOffsetDateTime("created_at"),
            updatedAt = row.getOffsetDateTime("updated_at"),
            eventAt = row.getValue("event_at") as OffsetDateTime?,
            deletedAt = row.getValue("deleted_at") as OffsetDateTime?,
            parentId = row.getUUID("parent_id"),
            encrypted = row.getBoolean("encrypted") ?: false,
            comment = row.getValue("comment") as? String,
            appScope = row.getInteger("app_scope"),
            title = row.getString("title"),
            preview = row.getString("preview"),
            thumbnailId = row.getValue("thumbnail_id") as? UUID,
            content = row.getJsonObject("content"),
            style = row.getValue("style") as? JsonObject,
        )
    }
}