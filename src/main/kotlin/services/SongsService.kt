package com.amqhi.services

import com.amqhi.models.Song
import com.amqhi.models.ItemAttributes
import com.amqhi.models.ItemType
import io.vertx.core.Future
import io.vertx.core.json.JsonObject
import io.vertx.sqlclient.Pool
import io.vertx.sqlclient.Tuple
import java.util.UUID

class SongsService(private val pool: Pool) {

    fun getSong(id: UUID, userId: UUID) : Future<Song> {
        return pool.preparedQuery("""
                       SELECT
                            i.*,
                            s.*
                        FROM items i
                        INNER JOIN songs s ON i.id = s.id
                        WHERE
                        i.id = $1 AND
                        i.user_id = $2
                          AND i.type = 'song';
                        """.trimIndent())
            .execute(Tuple.of(id, userId))
            .map { rows ->
                Song.from(rows.first())
            }
    }

    fun getSongs(userId: UUID) : Future<List<Song>> {
        return pool.preparedQuery("""
                       SELECT
                            i.*,
                            s.*
                        FROM items i
                        INNER JOIN songs s ON i.id = s.id
                        WHERE
                        i.user_id = $1
                          AND i.type = 'song';
                        """.trimIndent())
            .execute(Tuple.of(userId))
            .map { rows ->
                rows.map { Song.from(it) }
            }
    }

    fun createSong(userId: UUID, itemAttributes: ItemAttributes, metadata: JsonObject) : Future<Song> {
        return pool.preparedQuery("""
            WITH inserted_item AS (
                INSERT INTO items(user_id, type, created_at, updated_at, event_at, parent_id, name, comment, encrypted, app_scope) 
                VALUES ($1, $2, NOW(), NOW(), $3, $4, $5, $6, $7, $8)
                RETURNING *
            ),
            inserted_song AS (
                INSERT INTO "songs" ("id", "metadata")
                SELECT "id", $9
                FROM inserted_item
                RETURNING *
            ),
            updated_user AS (
                 UPDATE users
                 SET used_storage = used_storage + $10
                 WHERE id = $1
                 RETURNING id
            )
            SELECT
                i.*,
                s.*
            FROM inserted_item i
            JOIN inserted_song s ON s.id = i.id
            JOIN updated_user u ON u.id = i.user_id;
        """.trimIndent())
            .execute(
                Tuple.of(
                    userId,
                    ItemType.SONG.toString().lowercase(),
                    itemAttributes.eventAt,
                    itemAttributes.parentId,
                    itemAttributes.name,
                    itemAttributes.comment,
                    itemAttributes.encrypted,
                    itemAttributes.appScope,
                    metadata,
                    metadata.encode().toByteArray(Charsets.UTF_8).size.toLong()
                )
            ).map {
                Song.from(it.first())
            }
    }

    fun updateSong(id: UUID, userId: UUID, itemAttributes: ItemAttributes, metadata: JsonObject): Future<Void> {
        // Retrieve the existing song's metadata to calculate the size difference
        // then update the song and the user's storage usage
        return pool.preparedQuery("""
            SELECT metadata
            FROM songs s
            JOIN items i ON i.id = s.id
            WHERE s.id = $1 AND i.user_id = $2
            FOR UPDATE OF s
        """.trimIndent())
            .execute(Tuple.of(id, userId))
            .compose { rows ->
                if (!rows.iterator().hasNext()) {
                    return@compose Future.failedFuture("Song not found")
                }

                val oldMetadata = rows.iterator().next().getJsonObject("metadata")
                val oldSize = oldMetadata.encode()
                    .toByteArray(Charsets.UTF_8).size.toLong()

                pool.preparedQuery(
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
                    ),
                    updated_song AS (
                        UPDATE "songs" s
                        SET "metadata" = $7
                        FROM updated_item u
                        WHERE s."id" = u."id"
                        RETURNING s.id
                    )
                   UPDATE users
                    SET used_storage = used_storage + $8
                    WHERE id = $6
                    AND EXISTS (SELECT 1 FROM updated_song)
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
                                metadata,
                                metadata.encode().toByteArray(Charsets.UTF_8).size.toLong() - oldSize
                            )
                        )
        }.mapEmpty()
    }
}