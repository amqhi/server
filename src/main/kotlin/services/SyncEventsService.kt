package com.amqhi.services

import com.amqhi.models.Album
import com.amqhi.models.Alias
import com.amqhi.models.Artist
import com.amqhi.models.FileItem
import com.amqhi.models.Folder
import com.amqhi.models.Item
import com.amqhi.models.ItemType
import com.amqhi.models.LoginType
import com.amqhi.models.Note
import com.amqhi.models.Song
import com.amqhi.models.SyncEvent
import com.amqhi.models.SyncEventResponse
import com.amqhi.models.SyncEventType
import com.amqhi.models.Theme
import com.amqhi.models.User
import com.amqhi.utils.getStringOrNull
import io.vertx.core.Future
import io.vertx.core.json.JsonObject
import io.vertx.sqlclient.Pool
import io.vertx.sqlclient.Tuple
import java.time.OffsetDateTime
import java.util.UUID

/**
 * Sync events represent item changes by default, but can also represent
 * non-item changes, such as user profile updates and browsing history updates.
 *
 * Each session fetches pending sync events through the API.
 * Each event includes data corresponding to its event type
 * (e.g., note data for note updates).
 */
class SyncEventsService(private val pool: Pool) {

    /**
     * Retrieves pending sync events for a device and their associated item data.
     *
     * Items are grouped by type and fetched concurrently to reduce database queries.
     */
    fun getEvents(deviceId: UUID, userId: UUID) : Future<List<SyncEventResponse>> {
        return pool.preparedQuery("""
              SELECT * FROM sync_events
            WHERE user_id = $1 AND device_id = $2
        ORDER BY occurred_at;
    """)
            .execute(Tuple.of(userId, deviceId))
            .map { rows ->
                rows.map {
                    SyncEvent.from(it) }
            }
            .compose { events ->
                // UPDATE_PROFILE is a non-item event, so exclude it from the item ID list.
                val itemIds = events.filter { it.type != SyncEventType.UPDATE_PROFILE }.map {it.itemId}.toTypedArray()

                val noteIds = events.filter { it.itemType == ItemType.NOTE }.map { it.itemId }.toTypedArray()
                val fileIds = events.filter { it.itemType == ItemType.FILE }.map { it.itemId }.toTypedArray()
                val songIds = events.filter { it.itemType == ItemType.SONG }.map { it.itemId }.toTypedArray()
                val albumIds = events.filter { it.itemType == ItemType.ALBUM }.map { it.itemId }.toTypedArray()
                val artistIds = events.filter { it.itemType == ItemType.ARTIST }.map { it.itemId }.toTypedArray()
                val folderIds = events.filter { it.itemType == ItemType.FOLDER }.map { it.itemId }.toTypedArray()
                val aliasIds = events.filter { it.itemType == ItemType.ALIAS }.map { it.itemId }.toTypedArray()
                val themeIds = events.filter { it.itemType == ItemType.THEME }.map { it.itemId }.toTypedArray()
                val linkIds = events.filter { it.itemType == ItemType.LINK }.map { it.itemId }.toTypedArray()

                val itemsFuture = pool.preparedQuery("""
                        SELECT * FROM items WHERE user_id = $1 AND id = ANY($2);
                """.trimIndent())
                    .execute(Tuple.of(userId, itemIds))
                    .map { rows ->
                        rows.map {
                            Item.from(it)
                        }
                    }

                val notesFuture = pool.preparedQuery("""
                     SELECT 
                            i.*,
                            n.*
                        FROM items i
                        INNER JOIN notes n ON i.id = n.id
                        WHERE i.user_id = $1
                        AND i.id = ANY($2)
                        AND i.type = 'note';
                """.trimIndent())
                    .execute(Tuple.of(
                        userId,
                        noteIds
                    ))
                    .map { rows ->
                        rows.map {
                            Note.from(it)
                        }
                    }
                val filesFuture = pool.preparedQuery(
                    """
                       SELECT
                            i.*,
                            f.*
                        FROM items i
                        INNER JOIN files f ON i.id = f.id
                        WHERE
                        i.user_id = $1
                          AND i.id = ANY($2)
                          AND i.type = 'file';
                        """
                        .trimIndent())
                    .execute(Tuple.of(
                        userId,
                        fileIds
                    ))
                    .map { rows ->
                        rows.map {
                            FileItem.from(it)
                        }
                    }
                val foldersFuture = pool.preparedQuery(
                    """
                       SELECT
                            i.*,
                            f.*
                        FROM items i
                        INNER JOIN folders f ON i.id = f.id
                        WHERE
                        i.user_id = $1
                          AND i.id = ANY($2)
                          AND i.type = 'folder';
                        """
                        .trimIndent())
                    .execute(Tuple.of(
                        userId,
                        folderIds
                    ))
                    .map { rows ->
                        rows.map {
                            Folder.from(it)
                        }
                    }
                val songsFuture = pool.preparedQuery("""
                     SELECT 
                            i.*,
                            s.*
                        FROM items i
                        INNER JOIN songs s ON i.id = s.id
                        WHERE i.user_id = $1
                          AND i.id = ANY($2)
                          AND i.type = 'song';  
                """.trimIndent())
                    .execute(Tuple.of(
                        userId,
                        songIds
                    ))
                    .map { rows ->
                        rows.map {
                            Song.from(it)
                        }
                    }
                val albumsFuture = pool.preparedQuery("""
                     SELECT 
                            i.*,
                            a.*
                        FROM items i
                        INNER JOIN albums a ON i.id = a.id
                        WHERE i.user_id = $1
                          AND i.id = ANY($2)
                          AND i.type = 'album';  
                """.trimIndent())
                    .execute(Tuple.of(
                        userId,
                        albumIds
                    ))
                    .map { rows ->
                        rows.map {
                            Album.from(it)
                        }
                    }
                val artistsFuture = pool.preparedQuery("""
                     SELECT 
                            i.*,
                            a.*
                        FROM items i
                        INNER JOIN artists a ON i.id = a.id
                        WHERE i.user_id = $1
                          AND i.id = ANY($2)
                          AND i.type = 'artist';  
                """.trimIndent())
                    .execute(Tuple.of(
                        userId,
                        artistIds
                    ))
                    .map { rows ->
                        rows.map {
                            Artist.from(it)
                        }
                    }
                val aliasesFuture = pool.preparedQuery("""
                     SELECT 
                            i.*,
                            a.*
                        FROM items i
                        INNER JOIN aliases a ON i.id = a.id
                        WHERE i.user_id = $1
                          AND i.id = ANY($2)
                          AND i.type = 'alias';  
                """.trimIndent())
                    .execute(Tuple.of(
                        userId,
                        aliasIds
                    ))
                    .map { rows ->
                        rows.map {
                            Alias.from(it)
                        }
                    }
                val linksFuture = pool.preparedQuery("""
                     SELECT 
                            i.*,
                            l.*
                        FROM items i
                        INNER JOIN links l ON i.id = l.id
                        WHERE i.user_id = $1
                          AND i.id = ANY($2)
                          AND i.type = 'link';  
                """.trimIndent())
                    .execute(Tuple.of(
                        userId,
                        linkIds
                    ))
                    .map { rows ->
                        rows.map {
                            Note.from(it)
                        }
                    }
                val themesFuture = pool.preparedQuery("""
                     SELECT 
                            i.*,
                            t.*
                        FROM items i
                        INNER JOIN themes t ON i.id = t.id
                        WHERE i.user_id = $1
                          AND i.id = ANY($2)
                          AND i.type = 'theme';  
                """.trimIndent())
                    .execute(Tuple.of(
                        userId,
                        themeIds
                    ))
                    .map { rows ->
                        rows.map {
                            Theme.from(it)
                        }
                    }

                val profileFuture = pool.preparedQuery("""
                    SELECT email, name, login_type, created_at, updated_at, birth_date, profile_picture_id FROM "users" WHERE id = $1
                """.trimIndent())
                    .execute(Tuple.of(userId))
                    .map { rows ->
                        val row = rows.first()
                        User(
                            id = userId,
                            name = row.getString("name"),
                            email = row.getString("email"),
                            loginType = row.getStringOrNull("login_type")?.let { LoginType.valueOf(it.uppercase()) },
                            createdAt =  row.getOffsetDateTime("created_at"),
                            updatedAt = row.getOffsetDateTime("updated_at"),
                            birthDate = row.getValue("birth_date") as OffsetDateTime?,
                            profilePictureId = row.getValue("profile_picture_id") as? UUID
                        )
                    }

                Future.all(listOf(itemsFuture, notesFuture, filesFuture, foldersFuture, songsFuture, albumsFuture, linksFuture, themesFuture, artistsFuture, aliasesFuture, profileFuture)).map {
                    val itemsMap = itemsFuture.result().associateBy { it.id }
                    val notesMap = notesFuture.result().associateBy { it.id }
                    val filesMap = filesFuture.result().associateBy { it.id }
                    val foldersMap = foldersFuture.result().associateBy { it.id }
                    val songsMap = songsFuture.result().associateBy { it.id }
                    val albumsMap = albumsFuture.result().associateBy { it.id }
                    val linksMap = linksFuture.result().associateBy { it.id }
                    val themesMap = themesFuture.result().associateBy { it.id }
                    val artistsMap = artistsFuture.result().associateBy { it.id }
                    val aliasesMap = aliasesFuture.result().associateBy { it.id }
                    events.map {
                        when(it.type) {
                            SyncEventType.UPDATE_PROFILE -> {
                                val user = profileFuture.result()
                                SyncEventResponse(
                                    event = it,
                                    data = JsonObject()
                                        .put("email", user.email)
                                        .put("name", user.name)
                                        .put("login_type", user.loginType?.toString()?.lowercase())
                                        .put("created_at", user.createdAt?.toString())
                                        .put("updated_at", user.updatedAt?.toString())
                                        .put("profile_picture_id", user.profilePictureId?.toString())
                                )
                            }
                            else -> {
                                when(it.itemType) {
                                    ItemType.SONG -> {
                                        SyncEventResponse(
                                            event = it,
                                            songsMap[it.itemId]?.toJson() ?: itemsMap[it.itemId]?.toJson() ?: JsonObject().put("id", it.itemId.toString())
                                        )
                                    }
                                    ItemType.ALBUM -> {
                                        SyncEventResponse(
                                            event = it,
                                            albumsMap[it.itemId]?.toJson() ?: itemsMap[it.itemId]?.toJson() ?: JsonObject().put("id", it.itemId.toString())
                                        )
                                    }
                                    ItemType.LINK -> {
                                        SyncEventResponse(
                                            event = it,
                                            linksMap[it.itemId]?.toJson() ?: itemsMap[it.itemId]?.toJson() ?: JsonObject().put("id", it.itemId.toString())
                                        )
                                    }
                                    ItemType.THEME -> {
                                        SyncEventResponse(
                                            event = it,
                                            themesMap[it.itemId]?.toJson() ?: itemsMap[it.itemId]?.toJson() ?: JsonObject().put("id", it.itemId.toString())
                                        )
                                    }
                                    ItemType.ALIAS -> {
                                        SyncEventResponse(
                                            event = it,
                                            aliasesMap[it.itemId]?.toJson() ?: itemsMap[it.itemId]?.toJson() ?: JsonObject().put("id", it.itemId.toString())
                                        )
                                    }
                                    ItemType.ARTIST -> {
                                        SyncEventResponse(
                                            event = it,
                                            artistsMap[it.itemId]?.toJson() ?: itemsMap[it.itemId]?.toJson() ?: JsonObject().put("id", it.itemId.toString())
                                        )
                                    }
                                    ItemType.NOTE -> {
                                        SyncEventResponse(
                                            event = it,
                                            notesMap[it.itemId]?.toJson() ?: itemsMap[it.itemId]?.toJson() ?: JsonObject().put("id", it.itemId.toString())
                                        )
                                    }
                                    ItemType.FILE -> {
                                        SyncEventResponse(
                                            event = it,
                                            filesMap[it.itemId]?.toJson() ?: itemsMap[it.itemId]?.toJson() ?: JsonObject().put("id", it.itemId.toString())
                                        )
                                    }
                                    ItemType.FOLDER -> {
                                        SyncEventResponse(
                                            event = it,
                                            data = foldersMap[it.itemId]?.toJson() ?: itemsMap[it.itemId]?.toJson() ?: JsonObject().put("id", it.itemId.toString())
                                        )
                                    }
                                    else -> {
                                        SyncEventResponse(
                                            event = it,
                                            itemsMap[it.itemId]?.toJson() ?: JsonObject().put("id", it.itemId.toString())
                                        )
                                    }
                                }
                            }
                        }

                    }
                }
            }
    }

    /**
     * Upserts sync events for all devices belonging to the user,
     * excluding the device that originated the change.
     *
     * Each device maintains an independent pending event.
     */
    fun saveEvent(
        itemId: UUID,
        eventType: SyncEventType,
        deviceId: UUID,
        userId: UUID,
        itemType: ItemType
    ): Future<List<SyncEvent>> {

        return pool.preparedQuery("""
        INSERT INTO sync_events (
            item_id,
            user_id,
            device_id,
            item_type,
            type,
            occurred_at
        )
        SELECT
            $1, $4, d.id, $2, $3, NOW()
        FROM user_devices d
        WHERE d.user_id = $4
          AND d.id <> $5
        ON CONFLICT (item_id, device_id)
        DO UPDATE SET
            item_type = EXCLUDED.item_type,
            type = EXCLUDED.type,
            occurred_at = NOW()
        RETURNING *
    """.trimIndent())
            .execute(
                Tuple.of(
                    itemId,
                    itemType.toString().lowercase(),
                    eventType.toString().lowercase(),
                    userId,
                    deviceId
                )
            )
            .map { rows ->
                rows.map { SyncEvent.from(it) }
            }
    }

    /**
     * Upserts sync events for multiple items across all devices belonging to the user,
     * excluding the device that originated the changes.
     *
     * Each device maintains an independent pending event.
     */
    fun saveEvent(
        itemChanges: List<Pair<UUID, ItemType>>,
        eventType: SyncEventType,
        deviceId: UUID,
        userId: UUID
    ): Future<List<SyncEvent>> {

        if (itemChanges.isEmpty()) {
            return Future.succeededFuture(emptyList())
        }

        return pool.preparedQuery("""
        INSERT INTO sync_events (
            item_id,
            user_id,
            device_id,
            item_type,
            type,
            occurred_at
        )
        SELECT
            items.item_id,
            $3,
            devices.id,
            items.item_type::ITEM_TYPE,
            $4::SYNC_EVENT_TYPE,
            NOW()
        FROM unnest($1::UUID[], $2::TEXT[])
            AS items(item_id, item_type)
        CROSS JOIN user_devices devices
        WHERE devices.user_id = $3
          AND devices.id <> $5
        ON CONFLICT (item_id, device_id)
        DO UPDATE SET
            item_type = EXCLUDED.item_type,
            type = EXCLUDED.type,
            occurred_at = NOW()
        RETURNING *
    """.trimIndent())
            .execute(
                Tuple.of(
                    itemChanges.map { it.first }.toTypedArray(),
                    itemChanges.map {
                        it.second.toString().lowercase()
                    }.toTypedArray(),
                    userId,
                    eventType.toString().lowercase(),
                    deviceId
                )
            )
            .map { rows ->
                rows.map { SyncEvent.from(it) }
            }
    }

    /**
     * Acknowledges the specified sync events for a device.
     * Acknowledged sync events are deleted.
     */
    fun acknowledgeEvents(itemIds: Array<UUID>, deviceId: UUID, userId: UUID): Future<Unit> {
        return pool.preparedQuery("""
                DELETE FROM sync_events 
                WHERE user_id = $1 AND item_id = ANY($2) AND device_id = $3;
            """.trimIndent())
            .execute(Tuple.of(userId, itemIds, deviceId))
            .mapEmpty()
    }

    /**
     * Acknowledges all sync events for a device.
     */
    fun acknowledgeAll(deviceId: UUID, userId: UUID): Future<Unit> {
        return pool.preparedQuery("""
                DELETE FROM sync_events 
                WHERE user_id = $1 AND device_id = $2;
            """.trimIndent())
            .execute(Tuple.of(userId, deviceId))
            .mapEmpty()
    }
}