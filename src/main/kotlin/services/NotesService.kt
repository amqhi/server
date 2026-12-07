package com.amqhi.services

import com.amqhi.common.updateItem
import com.amqhi.models.ItemAttributes
import com.amqhi.models.ItemType
import com.amqhi.models.Note
import io.vertx.core.Future
import io.vertx.core.json.JsonArray
import io.vertx.core.json.JsonObject
import io.vertx.sqlclient.Pool
import io.vertx.sqlclient.Tuple
import java.util.UUID

class NotesService(private val pool: Pool) {
    fun createNote(
        userId: UUID,
        itemAttributes: ItemAttributes,
        title: String?,
        subtitle: String?,
        content: JsonObject,
        style: JsonObject?,
    ): Future<Note> {
        return pool.preparedQuery(
            """
 WITH inserted_item AS (
                INSERT INTO items(user_id, type, created_at, updated_at, event_at, parent_id, name, comment, encrypted, app_scope) 
                VALUES ($1, $2, NOW(), NOW(), $3, $4, $5, $6, $7, $8)
                RETURNING *
            ),
            inserted_note AS (
                INSERT INTO "notes" ("id", "title", "subtitle", "content", "style")
                SELECT "id", $9, $10, $11, $12
                FROM inserted_item
                RETURNING *
            )
         SELECT
            i.*,
            n.*
        FROM inserted_item i
        JOIN inserted_note n ON n.id = i.id;
        """.trimIndent()
        )
            .execute(
                Tuple.of(
                    userId,
                    ItemType.NOTE.toString().lowercase(),
                    itemAttributes.eventAt,
                    itemAttributes.parentId,
                    itemAttributes.name,
                    itemAttributes.comment,
                    itemAttributes.encrypted,
                    itemAttributes.appScope,
                    title,
                    subtitle,
                    content,
                    style,
                )
            ).map {
                Note.from(it.first())
            }
    }

    fun updateNote(
        id: UUID,
        userId: UUID,
        itemAttributes: ItemAttributes,
        title: String?,
        subtitle: String?,
        content: JsonObject?,
        style: JsonObject?,
    ): Future<Void> {
        return updateItem(pool, id, null, userId, itemAttributes).compose {
            pool.preparedQuery("""
            UPDATE "notes" 
            SET "title" = COALESCE($1, "title"), 
            "subtitle" = COALESCE($2, "subtitle"),
            "content" = COALESCE($3, "content"),
            "style" = COALESCE($4, "style")
            WHERE "id" = $5
        """.trimIndent())
                .execute(
                    Tuple.of(
                        title,
                        subtitle,
                        content,
                        style,
                        id
                    )
                ).mapEmpty()
        }
    }

}