package com.amqhi.services

import com.amqhi.models.Item
import com.amqhi.models.ItemAttributes
import com.amqhi.models.ItemCore
import com.amqhi.models.ItemType
import io.vertx.core.Future
import io.vertx.sqlclient.Pool
import io.vertx.sqlclient.PreparedQuery
import io.vertx.sqlclient.Row
import io.vertx.sqlclient.RowSet
import io.vertx.sqlclient.Tuple
import java.time.Duration
import java.util.*
import kotlin.io.path.Path

class ItemsService(private val pool: Pool, private val storageService: StorageService, private val fileProcessingService: FileProcessingService) {
    fun getItems(userId: UUID, parentId: UUID?, status: String?) : Future<List<ItemCore>> {
        if((status == "all" || status == null) && parentId == null) {
            return pool.preparedQuery("SELECT * FROM items WHERE user_id = $1").execute(Tuple.of(userId)).map { rows ->
                rows.map { row ->
                    Item.from(row)
                }.toList()
            }
        }

        val statusSQL = when(status) {
            "active" -> "deleted_at IS NULL"
            "deleted" -> "deleted_at IS NOT NULL"
            "all" -> ""
            else -> "deleted_at IS NULL"
        }

        if(parentId == null) {
            return pool.preparedQuery("SELECT * FROM items WHERE user_id = $1 AND parent_id IS NULL AND $statusSQL ORDER BY id DESC").execute(Tuple.of(userId)).map { rows ->
                rows.map { row ->
                    Item.from(row)
                }.toList()
            }
        }

        return pool.preparedQuery("SELECT * FROM items WHERE user_id = $1 AND parent_id = $2 AND $statusSQL ORDER BY id DESC").execute(Tuple.of(userId, parentId)).map { rows ->
            rows.map { row ->
                Item.from(row)
            }.toList()
        }
    }

    fun getItem(id: UUID): Future<Item> {
        return pool.preparedQuery("SELECT * FROM items WHERE id = $1").execute(Tuple.of(id)).map {
            Item.from(it.first())
        }
    }

    fun downloadThumbnail(userId: String, itemId: String): Future<String> {
        return storageService.getObjectMetadata("$userId/$itemId/thumbnail")
            .onFailure {
                storageService.getObjectMetadata("$userId/$itemId/original").compose { metadata ->
                    if(metadata.mimeType != null && (metadata.mimeType.startsWith("video/") || metadata.mimeType.startsWith("image/"))) {
                        val originalTempPath = Path("tmp", userId, itemId, "original.${metadata.mimeType.split("/").last()}")
                        val thumbnailTempPath = Path("tmp", userId, itemId, "thumbnail.jpg")
                        fileProcessingService.prepareTempDirectory(Path("tmp", userId, itemId).toString()).compose {
                            storageService.getObject("$userId/$itemId/original", originalTempPath).compose {
                                fileProcessingService.generateThumbnail(
                                    inputPath = originalTempPath.toString(),
                                    outputPath = thumbnailTempPath.toString()
                                ).compose {
                                        storageService.putObject(
                                            key = "$userId/$itemId/thumbnail",
                                            path = thumbnailTempPath,
                                            contentType = "image/jpg"
                                        )
                                    }
                                    .compose {
                                        fileProcessingService.deleteTemporaryFolder(Path("tmp", userId, itemId).toString())
                                    }
                            }
                        }
                    }
                    else {
                        return@compose Future.succeededFuture()
                    }
                }
            }.compose {
            storageService.getDownloadUrl(
                key = "$userId/$itemId/thumbnail",
                contentType = "image/jpg",
                duration = Duration.ofHours(1)
            )
        }
    }

    fun updateItem(id: UUID, type: ItemType?, userId: UUID, itemAttributes: ItemAttributes): Future<ItemType> {
        return pool.preparedQuery("""
            UPDATE "items" 
            SET "name" = COALESCE($1, "name"), 
            "type" = COALESCE($2, "type"),
            "updated_at" = NOW(),
            "event_at" = COALESCE($3, "event_at"),
            "parent_id" = COALESCE($4, "parent_id"),
            "encrypted" = COALESCE($5, "encrypted")
            WHERE "id" = $6 AND "user_id" = $7
            RETURNING "type"
        """.trimIndent())
            .execute(Tuple.of(itemAttributes.name,type?.toString()?.lowercase(), itemAttributes.eventAt, itemAttributes.parentId, itemAttributes.encrypted, id, userId))
            .map {
                ItemType.valueOf(it.first().getString("type").uppercase())
            }
    }

    data class RestoreItemResult(
        val itemId: UUID,
        val parentId: UUID?,
        val itemType: ItemType
    )

    private fun restoreItemQuery(): PreparedQuery<RowSet<Row>> {
        return pool.preparedQuery("""
            UPDATE "items" AS i
            SET 
                "deleted_at" = NULL,
                "parent_id" = CASE 
                    WHEN EXISTS (
                        SELECT 1 
                        FROM "items" p 
                        WHERE p."id" = i."parent_id" AND p."deleted_at" IS NOT NULL
                    ) THEN NULL
                    ELSE i."parent_id"
                END
            WHERE i."id" = $1 AND i."user_id" = $2
            RETURNING "id", "parent_id", "type"
        """.trimIndent())
    }

    fun restoreItem(id: UUID, userId: UUID) : Future<RestoreItemResult> {
        return restoreItemQuery()
            .execute(Tuple.of(id, userId))
            .map {
                RestoreItemResult(
                    itemId = it.first().getUUID("id"),
                    parentId = it.firstOrNull()?.getValue("parent_id") as? UUID,
                    itemType = ItemType.valueOf(it.first().getString("type").uppercase())
                )
            }
    }

    fun restoreItems(ids: List<UUID>, userId: UUID) : Future<List<RestoreItemResult>> {
        return restoreItemQuery()
            .executeBatch(ids.map { itemId ->
                Tuple.of(itemId, userId)
            })
            .map { initialRowSet ->
                val result = mutableListOf<RestoreItemResult>()
                var currentRowSet: RowSet<Row>? = initialRowSet

                while (currentRowSet != null) {
                    for (row in currentRowSet) {
                        result.add(
                            RestoreItemResult(
                                itemId = row.getUUID("id"),
                                parentId = row.getValue("parent_id") as? UUID,
                                itemType = ItemType.valueOf(row.getString("type").uppercase())
                            )
                        )
                    }
                    currentRowSet = currentRowSet.next()
                }
                result
            }

    }


    private fun softDeleteItemQuery() : PreparedQuery<RowSet<Row>> {
        return pool.preparedQuery("""
            UPDATE "items" SET "deleted_at" = NOW() WHERE "id" = $1 AND "user_id" = $2
            RETURNING "id", "type"
        """.trimIndent())
    }

    fun softDeleteItem(id: UUID, userId: UUID): Future<ItemType> {
        return softDeleteItemQuery()
            .execute(Tuple.of(id, userId)).map {
                ItemType.valueOf(it.first().getString("type").uppercase())
            }
    }

    fun softDeleteItems(ids: List<UUID>, userId: UUID): Future<List<Pair<UUID, ItemType>>> {
        return softDeleteItemQuery()
            .executeBatch(ids.map { id ->
                Tuple.of(id, userId)
            }).map { initialRowSet ->
                val result = mutableListOf<Pair<UUID, ItemType>>()
                var currentRowSet: RowSet<Row>? = initialRowSet

                while (currentRowSet != null) {
                    for (row in currentRowSet) {
                        result.add(
                            Pair(
                                row.getUUID("id"),
                                ItemType.valueOf(row.getString("type").uppercase())
                            )
                        )
                    }
                    currentRowSet = currentRowSet.next()
                }
                result
            }
    }

    private fun markItemAsPermanentlyDeletedQuery(): PreparedQuery<RowSet<Row>> {
        return pool.preparedQuery(
            """
            UPDATE "items" SET permanently_deleted_at = NOW()
            WHERE id = $1 AND user_id = $2 AND deleted_at IS NOT NULL RETURNING "id", "type"
        """.trimIndent()
        )
    }

    fun markItemAsPermanentlyDeleted(id: UUID, userId: UUID): Future<ItemType> {
        return markItemAsPermanentlyDeletedQuery().execute(Tuple.of(id, userId))
            .map {
                ItemType.valueOf(it.first().getString("type").uppercase())
            }
    }

    /** Delete obsolete items sequentially with a limited batch size. */
    fun deleteObsoleteItems(batchSize: Int = 50): Future<Void> {
        return pool.preparedQuery(
            """
            SELECT "id", "type", "user_id" FROM "items" 
            WHERE "deleted_at" IS NOT NULL
              AND "permanently_deleted_at" IS NOT NULL
              AND "deleted_at" < NOW() - INTERVAL '30 days'
              AND "permanently_deleted_at" < NOW() - INTERVAL '30 days'
              ORDER BY "permanently_deleted_at" ASC
              LIMIT $1;
        """.trimIndent()
        )
            .execute(Tuple.of(batchSize))
            .compose { rows ->
                if (!rows.iterator().hasNext()) {
                    return@compose Future.succeededFuture()
                }

                rows.fold(Future.succeededFuture<Void>()) { future, row ->
                    future.compose {
                        val itemId = row.getUUID("id")
                        val userId = row.getUUID("user_id")
                        val type = ItemType.valueOf(
                            row.getString("type").uppercase()
                        )

                        deleteObsoleteItem(itemId, userId, type)
                    }
                }
            }
    }

    /** Delete the associated storage objects for file items; delete only the database record for other item types. */
    fun deleteObsoleteItem(id: UUID, userId: UUID, type: ItemType): Future<Void> {
        return when (type) {
            ItemType.FILE -> {
                storageService.deleteIfExists("$userId/$id/thumbnail")
                    .compose {
                        storageService.deleteIfExists("$userId/$id/original")
                    }
                    .compose { fileSize ->
                        if (fileSize == null) {
                            Future.succeededFuture()
                        } else {
                            storageService.delete("$userId/$id/original").compose {
                                pool.preparedQuery(
                                    """
                            UPDATE "users"
                            SET "used_storage" = "used_storage" - $1
                            WHERE "id" = $2;
                    """.trimIndent()
                                )
                                    .execute(Tuple.of(fileSize, userId))
                            }
                        }
                    }
                    .compose {
                        deleteItemRecord(id, userId)
                    }
            }

            else -> {
                deleteItemRecord(id, userId)
            }
        }
    }

    fun deleteItemRecord(id: UUID, userId: UUID): Future<Void> {
        return pool.preparedQuery(
            """
            DELETE FROM items 
            WHERE id = $1 
            AND user_id = $2 
            AND "deleted_at" IS NOT NULL
            AND "permanently_deleted_at" IS NOT NULL
            AND "deleted_at" < NOW() - INTERVAL '30 days'
            AND "permanently_deleted_at" < NOW() - INTERVAL '30 days'
            """.trimIndent()
        )
            .execute(Tuple.of(id, userId))
            .mapEmpty()
    }

    fun markItemsAsPermanentlyDeleted(ids: List<UUID>, userId: UUID): Future<List<Pair<UUID, ItemType>>> {
        return markItemAsPermanentlyDeletedQuery()
            .executeBatch(ids.map { id ->
                Tuple.of(id, userId)
            }).map { initialRowSet ->
                val result = mutableListOf<Pair<UUID, ItemType>>()
                var currentRowSet: RowSet<Row>? = initialRowSet

                while (currentRowSet != null) {
                    for (row in currentRowSet) {
                        result.add(
                            Pair(
                                row.getUUID("id"),
                                ItemType.valueOf(row.getString("type").uppercase())
                            )
                        )
                    }
                    currentRowSet = currentRowSet.next()
                }
                result
            }
    }

    private fun moveItemQuery(): PreparedQuery<RowSet<Row>> {
        return pool.preparedQuery(
            """
            UPDATE "items" SET "parent_id" = $1 WHERE "id" = $2 AND "user_id" = $3
            RETURNING "type", "id"
        """.trimIndent()
        )
    }

    fun moveItem(id: UUID, userId: UUID, parentId: UUID?): Future<ItemType> {
        return moveItemQuery()
            .execute(Tuple.of(parentId, id, userId)).map {
                ItemType.valueOf(it.first().getString("type").uppercase())
            }
    }

    fun moveItems(ids: List<UUID>, userId: UUID, parentId: UUID?): Future<List<Pair<UUID, ItemType>>> {
        return moveItemQuery()
            .executeBatch(ids.map { id ->
                Tuple.of(parentId, id, userId)
            }).map { initialRowSet ->
            val result = mutableListOf<Pair<UUID, ItemType>>()
            var currentRowSet: RowSet<Row>? = initialRowSet

            while (currentRowSet != null) {
                for (row in currentRowSet) {
                    result.add(
                        Pair(
                            row.getUUID("id"),
                            ItemType.valueOf(row.getString("type").uppercase())
                        )
                    )
                }
                currentRowSet = currentRowSet.next()
            }
            result
        }
    }
}