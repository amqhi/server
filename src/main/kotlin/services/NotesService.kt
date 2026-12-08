package com.amqhi.services

import com.amqhi.models.ItemAttributes
import com.amqhi.models.ItemType
import com.amqhi.models.Note
import io.vertx.core.Future
import io.vertx.core.json.JsonObject
import io.vertx.sqlclient.Pool
import io.vertx.sqlclient.Tuple
import java.util.UUID

class NotesService(private val pool: Pool) {

    fun getNote(id: UUID, userId: UUID) : Future<Note> {
        return pool.preparedQuery("""
                       SELECT
                            i.*,
                            n.*
                        FROM items i
                        INNER JOIN notes n ON i.id = n.id
                        WHERE
                        i.id = $1 AND
                        i.user_id = $2
                          AND i.type = 'note';
                        """.trimIndent())
            .execute(Tuple.of(id, userId))
            .map { rows ->
                Note.from(rows.first())
            }
    }

    fun getNotes(userId: UUID) : Future<List<Note>> {
        return pool.preparedQuery("""
                       SELECT
                            i.*,
                            n.*
                        FROM items i
                        INNER JOIN notes n ON i.id = n.id
                        WHERE
                        i.user_id = $1
                          AND i.type = 'note';
                        """.trimIndent())
            .execute(Tuple.of(userId))
            .map { rows ->
                rows.map { Note.from(it) }
            }
    }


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
        return pool.preparedQuery(
            """
        WITH updated_item AS (
            UPDATE "items"
            SET "name" = COALESCE($1, "name"),
                "updated_at" = NOW(),
                "event_at" = COALESCE($2, "event_at"),
                "parent_id" = COALESCE($3, "parent_id"),
                "encrypted" = COALESCE($4, "encrypted")
            WHERE "id" = $5 AND "user_id" = $6
            RETURNING "id"
        )
        UPDATE "notes" n
        SET "title" = COALESCE($7, n."title"),
            "subtitle" = COALESCE($8, n."subtitle"),
            "content" = COALESCE($9, n."content"),
            "style" = COALESCE($10, n."style")
        FROM updated_item u
        WHERE n."id" = u."id"
    """.trimIndent()
        )
            .execute(
                Tuple.of(
                    itemAttributes.name,
                    itemAttributes.eventAt,
                    itemAttributes.parentId,
                    itemAttributes.encrypted,
                    id,
                    userId,
                    title,
                    subtitle,
                    content,
                    style
                )
            ).mapEmpty()
    }

}