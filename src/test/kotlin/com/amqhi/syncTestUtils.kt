package com.amqhi

import com.amqhi.models.SyncEventType
import io.vertx.core.json.JsonArray
import io.vertx.core.json.JsonObject
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.OffsetDateTime
import java.util.UUID

/**
 * item contains the item data associated with item-related events,
 * and is an empty JsonObject for non-item events.
 *
 * profile contains the updated user profile associated with profile update events,
 * and is an empty JsonObject for all other events.
 */
data class TestSyncEvent(
    val type: SyncEventType,
    val occurredAt: OffsetDateTime,
    val item: JsonObject,
    val profile: JsonObject
) {
    companion object {
        fun fromJson(jsonObject: JsonObject): TestSyncEvent {
            return when(val type = SyncEventType.valueOf(jsonObject.getString("type").uppercase())) {
                SyncEventType.UPDATE_PROFILE -> TestSyncEvent(
                    type = type,
                    occurredAt = OffsetDateTime.parse(jsonObject.getString("occurred_at")),
                    item = JsonObject(),
                    profile = jsonObject.getJsonObject("profile")
                )
                else -> TestSyncEvent(
                    type = type,
                    occurredAt = OffsetDateTime.parse(jsonObject.getString("occurred_at")),
                    item = jsonObject.getJsonObject("item"),
                    profile = JsonObject()
                )
            }
        }
    }
}

data class TestSyncEventsResponse(
    val hasMore: Boolean,
    val events: List<TestSyncEvent>
) {
    companion object {
        fun fromJson(jsonObject: JsonObject): TestSyncEventsResponse {
            return TestSyncEventsResponse(
                hasMore = jsonObject.getBoolean("has_more"),
                events = jsonObject.getJsonArray("events").map { TestSyncEvent.fromJson(it as JsonObject) }
            )
        }
    }
}

fun getTestSyncEventsRaw(client: HttpClient, baseUrl: String, accessToken: String) : HttpResponse<String> {
    val request = HttpRequest.newBuilder()
        .uri(URI.create("$baseUrl/sync/events"))
        .headers("Authorization", "Bearer $accessToken")
        .GET()
        .build()

    val response = client.send(request, HttpResponse.BodyHandlers.ofString())

    return response
}

fun getTestSyncEvents(client: HttpClient, baseUrl: String, accessToken: String): TestSyncEventsResponse {
    val response = getTestSyncEventsRaw(client, baseUrl, accessToken)

    assert(response.statusCode() == 200)

    return TestSyncEventsResponse.fromJson(JsonObject(response.body()))
}

data class TestRestoreItemResult(
    val itemId: UUID,
    val parentId: UUID?
) {
    companion object {
        fun fromJson(jsonObject: JsonObject): TestRestoreItemResult {
            return TestRestoreItemResult(
                itemId = UUID.fromString(jsonObject.getString("id")),
                parentId = jsonObject.getString("parent_id")?.let { UUID.fromString(it) }
            )
        }
    }
}

fun restoreTestItems(client: HttpClient, baseUrl: String, itemIds: Array<UUID>, accessToken: String): List<TestRestoreItemResult> {
    val itemIdsJsonArray = JsonArray()
    itemIds.forEach { id ->
        itemIdsJsonArray.add(id.toString())
    }
    val request = HttpRequest.newBuilder()
        .uri(URI.create("$baseUrl/items/restore"))
        .headers("Authorization", "Bearer $accessToken", "Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(JsonObject()
            .put("ids", itemIdsJsonArray)
            .toString()))
        .build()

    val response = client.send(request, HttpResponse.BodyHandlers.ofString())

    assert(response.statusCode() == 200)

    return JsonArray(response.body()).map { TestRestoreItemResult.fromJson(it as JsonObject) }
}

fun trashTestItems(client: HttpClient, baseUrl: String, itemIds: Array<UUID>, accessToken: String) {
    val itemIdsJsonArray = JsonArray()
    itemIds.forEach { id ->
        itemIdsJsonArray.add(id.toString())
    }
    val request = HttpRequest.newBuilder()
        .uri(URI.create("$baseUrl/items/trash"))
        .headers("Authorization", "Bearer $accessToken", "Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(JsonObject()
            .put("ids", itemIdsJsonArray)
            .toString()))
        .build()

    val response = client.send(request, HttpResponse.BodyHandlers.ofString())

    assert(response.statusCode() == 200)
}

fun permanentDeleteTestItems(client: HttpClient, baseUrl: String, itemIds: Array<UUID>, accessToken: String) {
    val itemIdsJsonArray = JsonArray()
    itemIds.forEach { id ->
        itemIdsJsonArray.add(id.toString())
    }
    val request = HttpRequest.newBuilder()
        .uri(URI.create("$baseUrl/items/permanent-delete"))
        .headers("Authorization", "Bearer $accessToken", "Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(JsonObject()
            .put("ids", itemIdsJsonArray)
            .toString()))
        .build()

    val response = client.send(request, HttpResponse.BodyHandlers.ofString())

    assert(response.statusCode() == 200)
}

fun moveTestItems(client: HttpClient, baseUrl: String, itemIds: Array<UUID>, parentId: UUID?, accessToken: String) {
    val itemIdsJsonArray = JsonArray()
    itemIds.forEach { id ->
        itemIdsJsonArray.add(id.toString())
    }
    val request = HttpRequest.newBuilder()
        .uri(URI.create("$baseUrl/items/move"))
        .headers("Authorization", "Bearer $accessToken", "Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(JsonObject()
            .put("ids", itemIdsJsonArray)
            .put("parent_id", parentId?.toString())
            .toString()))
        .build()

    val response = client.send(request, HttpResponse.BodyHandlers.ofString())

    assert(response.statusCode() == 200)
}

fun acknowledgeTestSyncEvents(client: HttpClient, baseUrl: String, itemIds: Array<UUID>, accessToken: String) {
    val itemIdsJsonArray = JsonArray()
    itemIds.forEach { id ->
        itemIdsJsonArray.add(id.toString())
    }
    val request = HttpRequest.newBuilder()
        .uri(URI.create("$baseUrl/sync/events/acknowledge"))
        .headers("Authorization", "Bearer $accessToken")
        .POST(HttpRequest.BodyPublishers.ofString(JsonObject()
            .put("item_ids", itemIdsJsonArray)
            .toString()))
        .build()

    val response = client.send(request, HttpResponse.BodyHandlers.ofString())

    assert(response.statusCode() == 200)
}
