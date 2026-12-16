package com.amqhi

import com.amqhi.models.Song
import com.amqhi.models.ItemAttributes
import com.amqhi.models.ItemType
import com.amqhi.models.appScopeToJsonArray
import io.vertx.core.json.JsonObject
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

fun testSongRequestBody(attributes: ItemAttributes, metadata: String) : String {
    return """ 
        {
         "name": ${if (attributes.name != null) "\"${attributes.name}\"" else null},
        "event_at": ${if (attributes.eventAt == null) null else "\"${attributes.eventAt}\""},
        "parent_id": ${if(attributes.parentId == null) null else "\"${attributes.parentId}\""},
        "encrypted": ${attributes.encrypted},
        "comment": ${if (attributes.comment == null) null else "\"${attributes.comment}\""},
        "app_scope": ${appScopeToJsonArray(attributes.appScope)},
        "metadata": $metadata
        }
    """.trimIndent()
}

fun createTestSong(client: HttpClient, baseUrl: String, accessToken: String, attributes: ItemAttributes, metadata: String) : Song {

    val body = testSongRequestBody(
        attributes = attributes,
        metadata = metadata
    )

    val request = HttpRequest.newBuilder()
        .uri(URI.create("${baseUrl}/songs"))
        .headers("Authorization", "Bearer $accessToken")
        .POST(HttpRequest.BodyPublishers.ofString(body))
        .build()

    val response = client.send(request, HttpResponse.BodyHandlers.ofString())

    assert(response.statusCode() == 201)

    return testSongFromJsonObject(JsonObject(response.body()))
}

fun testSongFromJsonObject(jsonObject: JsonObject) : Song {
    val item = testItemFromJsonObject(jsonObject)

    assert(item.type == ItemType.SONG)

    return Song(
        id = item.id,
        userId = item.userId,
        type = item.type,
        name = item.name,
        createdAt = item.createdAt,
        updatedAt = item.updatedAt,
        deletedAt = item.deletedAt,
        parentId = item.parentId,
        encrypted = item.encrypted,
        eventAt = item.eventAt,
        comment = item.comment,
        appScope = item.appScope,
        metadata = jsonObject.getJsonObject("metadata")
    )
}
