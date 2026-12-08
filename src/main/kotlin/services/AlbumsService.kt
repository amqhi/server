package com.amqhi.services

import com.amqhi.models.Album
import com.amqhi.models.ItemAttributes
import com.amqhi.models.ItemType
import io.vertx.core.Future
import io.vertx.core.json.JsonObject
import io.vertx.sqlclient.Pool
import io.vertx.sqlclient.Tuple
import java.util.UUID

class AlbumsService(private val pool: Pool) {

    fun getAlbum(id: UUID, userId: UUID) : Future<Album> {
        return pool.preparedQuery("""
                       SELECT
                            i.*,
                            a.*
                        FROM items i
                        INNER JOIN albums a ON i.id = a.id
                        WHERE
                        i.id = $1 AND
                        i.user_id = $2
                          AND i.type = 'album';
                        """.trimIndent())
            .execute(Tuple.of(id, userId))
            .map { rows ->
                Album.from(rows.first())
            }
    }

    fun getAlbums(userId: UUID) : Future<List<Album>> {
        return pool.preparedQuery("""
                       SELECT
                            i.*,
                            a.*
                        FROM items i
                        INNER JOIN albums a ON i.id = a.id
                        WHERE
                        i.user_id = $1
                          AND i.type = 'album';
                        """.trimIndent())
            .execute(Tuple.of(userId))
            .map { rows ->
                rows.map { Album.from(it) }
            }
    }

    fun createAlbum(userId: UUID, itemAttributes: ItemAttributes, metadata: JsonObject) : Future<Album> {
        return pool.preparedQuery("""
            WITH inserted_item AS (
                INSERT INTO items(user_id, type, created_at, updated_at, event_at, parent_id, name, comment, encrypted, app_scope) 
                VALUES ($1, $2, NOW(), NOW(), $3, $4, $5, $6, $7, $8)
                RETURNING *
            ),
            inserted_album AS (
                INSERT INTO "albums" ("id", "metadata")
                SELECT "id", $9
                FROM inserted_item
                RETURNING *
            )
            SELECT
                i.*,
                a.*
            FROM inserted_item i
            JOIN inserted_album a ON a.id = i.id;
        """.trimIndent())
            .execute(
                Tuple.of(
                    userId,
                    ItemType.ALBUM.toString().lowercase(),
                    itemAttributes.eventAt,
                    itemAttributes.parentId,
                    itemAttributes.name,
                    itemAttributes.comment,
                    itemAttributes.encrypted,
                    itemAttributes.appScope,
                    metadata,
                )
            ).map {
                Album.from(it.first())
            }
    }

    fun updateAlbum(id: UUID, userId: UUID, itemAttributes: ItemAttributes, metadata: JsonObject): Future<Void> {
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
        UPDATE "albums" a
        SET "metadata" = $7
        FROM updated_item u
        WHERE a."id" = u."id"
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
                    metadata
                )
            ).mapEmpty()
    }
}