package com.amqhi.services

import com.amqhi.models.Theme
import com.amqhi.models.ItemAttributes
import com.amqhi.models.ItemType
import io.vertx.core.Future
import io.vertx.core.json.JsonObject
import io.vertx.sqlclient.Pool
import io.vertx.sqlclient.Tuple
import java.util.UUID

class ThemesService(private val pool: Pool) {

    fun getTheme(id: UUID, userId: UUID) : Future<Theme> {
        return pool.preparedQuery("""
                       SELECT
                            i.*,
                            t.*
                        FROM items i
                        INNER JOIN themes t ON i.id = t.id
                        WHERE
                        i.id = $1 AND
                        i.user_id = $2
                          AND i.type = 'theme';
                        """.trimIndent())
            .execute(Tuple.of(id, userId))
            .map { rows ->
                Theme.from(rows.first())
            }
    }

    fun getThemes(userId: UUID) : Future<List<Theme>> {
        return pool.preparedQuery("""
                       SELECT
                            i.*,
                            t.*
                        FROM items i
                        INNER JOIN themes t ON i.id = t.id
                        WHERE
                        i.user_id = $1
                          AND i.type = 'theme';
                        """.trimIndent())
            .execute(Tuple.of(userId))
            .map { rows ->
                rows.map { Theme.from(it) }
            }
    }

    fun createTheme(userId: UUID, itemAttributes: ItemAttributes, data: JsonObject) : Future<Theme> {
        return pool.preparedQuery("""
            WITH inserted_item AS (
                INSERT INTO items(user_id, type, created_at, updated_at, event_at, parent_id, name, comment, encrypted, app_scope) 
                VALUES ($1, $2, NOW(), NOW(), $3, $4, $5, $6, $7, $8)
                RETURNING *
            ),
            inserted_theme AS (
                INSERT INTO "themes" ("id", "data")
                SELECT "id", $9
                FROM inserted_item
                RETURNING *
            )
            SELECT
                i.*,
                t.*
            FROM inserted_item i
            JOIN inserted_theme t ON t.id = i.id;
        """.trimIndent())
            .execute(
                Tuple.of(
                    userId,
                    ItemType.THEME.toString().lowercase(),
                    itemAttributes.eventAt,
                    itemAttributes.parentId,
                    itemAttributes.name,
                    itemAttributes.comment,
                    itemAttributes.encrypted,
                    itemAttributes.appScope,
                    data,
                )
            ).map {
                Theme.from(it.first())
            }
    }

    fun updateTheme(id: UUID, userId: UUID, itemAttributes: ItemAttributes, data: JsonObject): Future<Void> {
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
        UPDATE "themes" t
        SET "data" = $7
        FROM updated_item u
        WHERE t."id" = u."id"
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
                    data
                )
            ).mapEmpty()
    }
}