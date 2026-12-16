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
        title: String,
        preview: String,
        thumbnailId: UUID?,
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
                INSERT INTO "notes" ("id", "title", "preview", "thumbnail_id", "content", "style")
                SELECT "id", $9, $10, $11, $12, $13
                FROM inserted_item
                RETURNING *
            ),
             updated_user AS (
                 UPDATE users
                 SET used_storage = used_storage + $14
                 WHERE id = $1
                 RETURNING id
             )
         SELECT
            i.*,
            n.*
        FROM inserted_item i
        JOIN inserted_note n ON n.id = i.id
        JOIN updated_user u ON u.id = i.user_id;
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
                    preview,
                    thumbnailId,
                    content,
                    style,
                    content.encode().toByteArray(Charsets.UTF_8).size.toLong()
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
        preview: String?,
        thumbnailId: UUID?,
        content: JsonObject?,
        style: JsonObject?,
    ): Future<Void> {
        // Retrieve the existing note's content to calculate the size difference
        // then update the note and the user's storage usage
        return pool.preparedQuery("""
            SELECT content
            FROM notes n
            JOIN items i ON i.id = n.id
            WHERE n.id = $1 AND i.user_id = $2
            FOR UPDATE OF n
        """.trimIndent())
            .execute(Tuple.of(id, userId))
            .compose { rows ->
                if (!rows.iterator().hasNext()) {
                    return@compose Future.failedFuture("Note not found")
                }

                val oldContent = rows.iterator().next().getJsonObject("content")
                val oldSize = oldContent.encode()
                    .toByteArray(Charsets.UTF_8).size.toLong()

                val newSize = content?.encode()
                    ?.toByteArray(Charsets.UTF_8)
                    ?.size
                    ?.toLong() ?: oldSize

                pool.preparedQuery(
                    """
                WITH updated_item AS (
                    UPDATE items
                    SET
                        name = COALESCE($1, name),
                        updated_at = NOW(),
                        event_at = COALESCE($2, event_at),
                        parent_id = COALESCE($3, parent_id),
                        encrypted = COALESCE($4, encrypted)
                    WHERE id = $5 AND user_id = $6
                    RETURNING id
                ),
                updated_note AS (
                    UPDATE notes n
                    SET
                        title = COALESCE($7, n.title),
                        preview = COALESCE($8, n.preview),
                        thumbnail_id = $9,
                        content = COALESCE($10, n.content),
                        style = COALESCE($11, n.style)
                    FROM updated_item i
                    WHERE n.id = i.id
                    RETURNING n.id
                )
                UPDATE users
                SET used_storage = used_storage + $12
                WHERE id = $6
                  AND EXISTS (SELECT 1 FROM updated_note)
                """.trimIndent()
                ).execute(
                    Tuple.of(
                        itemAttributes.name,
                        itemAttributes.eventAt,
                        itemAttributes.parentId,
                        itemAttributes.encrypted,
                        id,
                        userId,
                        title,
                        preview,
                        thumbnailId,
                        content,
                        style,
                        newSize - oldSize
                    )
                )
            }.mapEmpty()
    }

}