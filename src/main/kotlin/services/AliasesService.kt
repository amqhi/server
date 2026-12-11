package com.amqhi.services

import com.amqhi.models.Alias
import com.amqhi.models.ItemAttributes
import com.amqhi.models.ItemType
import io.vertx.core.Future
import io.vertx.sqlclient.Pool
import io.vertx.sqlclient.Tuple
import java.util.UUID

class AliasesService(private val pool: Pool) {
    fun getAlias(id: UUID, userId: UUID) : Future<Alias> {
        return pool.preparedQuery("""
                       SELECT
                            i.*,
                            a.*
                        FROM items i
                        INNER JOIN aliases a ON i.id = a.id
                        WHERE
                        i.id = $1 AND
                        i.user_id = $2
                          AND i.type = 'alias';
                        """.trimIndent())
            .execute(Tuple.of(id, userId))
            .map { rows ->
                Alias.from(rows.first())
            }
    }

    fun getAliases(userId: UUID) : Future<List<Alias>> {
        return pool.preparedQuery("""
                       SELECT
                            i.*,
                            a.*
                        FROM items i
                        INNER JOIN aliases a ON i.id = a.id
                        WHERE
                        i.user_id = $1
                          AND i.type = 'alias';
                        """.trimIndent())
            .execute(Tuple.of(userId))
            .map { rows ->
                rows.map { Alias.from(it) }
            }
    }

    fun createAlias(userId: UUID, itemAttributes: ItemAttributes, targetId: UUID) : Future<Alias> {
        return pool.preparedQuery("""
            WITH inserted_item AS (
                INSERT INTO items(user_id, type, created_at, updated_at, event_at, parent_id, name, comment, encrypted, app_scope) 
                VALUES ($1, $2, NOW(), NOW(), $3, $4, $5, $6, $7, $8)
                RETURNING *
            ),
            inserted_alias AS (
                INSERT INTO "aliases" ("id", "target_id")
                SELECT "id", $9
                FROM inserted_item
                RETURNING *
            )
            SELECT
                i.*,
                a.*
            FROM inserted_item i
            JOIN inserted_alias a ON a.id = i.id;
        """.trimIndent())
            .execute(
                Tuple.of(
                    userId,
                    ItemType.ALIAS.toString().lowercase(),
                    itemAttributes.eventAt,
                    itemAttributes.parentId,
                    itemAttributes.name,
                    itemAttributes.comment,
                    itemAttributes.encrypted,
                    itemAttributes.appScope,
                    targetId
                )
            ).map {
                Alias.from(it.first())
            }
    }

    fun updateAlias(id: UUID, userId: UUID, itemAttributes: ItemAttributes, targetId: UUID): Future<Void> {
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
        UPDATE "aliases" a
        SET "target_id" = $7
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
                    targetId
                )
            ).mapEmpty()
    }
}