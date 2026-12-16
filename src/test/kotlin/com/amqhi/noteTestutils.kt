package com.amqhi

import com.amqhi.models.ItemAttributes
import com.amqhi.models.ItemType
import com.amqhi.models.Note
import com.amqhi.models.appScopeToJsonArray
import io.vertx.core.json.JsonObject
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID

fun testNoteRequestBody(attributes: ItemAttributes, title: String?, preview: String?, thumbnailId: String?, content: String, style: String?) : String {
    return """ 
        {
         "name": ${if (attributes.name != null) "\"${attributes.name}\"" else null},
        "event_at": ${if (attributes.eventAt == null) null else "\"${attributes.eventAt}\""},
        "parent_id": ${if(attributes.parentId == null) null else "\"${attributes.parentId}\""},
        "encrypted": ${attributes.encrypted},
        "comment": ${if (attributes.comment == null) null else "\"${attributes.comment}\""},
        "app_scope": ${appScopeToJsonArray(attributes.appScope)},
        "title": ${if(title != null) "\"${title}\"" else null},
        "preview": ${if (preview != null) "\"${preview}\"" else null},
        "thumbnail_id": ${if (thumbnailId != null) "\"${thumbnailId}\"" else null},
        "content": $content,
        "style": $style
        }
    """.trimIndent()
}

fun createTestNote(client: HttpClient, baseUrl: String, accessToken: String, attributes: ItemAttributes, title: String?, preview: String?, thumbnailId: String?, content: String, style: String?) : Note {

    val body = testNoteRequestBody(
        attributes = attributes,
        title = title,
        preview = preview,
        thumbnailId = thumbnailId,
        content = content,
        style = style
    )

    val request = HttpRequest.newBuilder()
        .uri(URI.create("${baseUrl}/notes"))
        .headers("Authorization", "Bearer $accessToken")
        .POST(HttpRequest.BodyPublishers.ofString(body))
        .build()

    val response = client.send(request, HttpResponse.BodyHandlers.ofString())

    assert(response.statusCode() == 201)

    return testNoteFromJsonObject(JsonObject(response.body()))
}

fun testNoteFromJsonObject(jsonObject: JsonObject) : Note {
    val item = testItemFromJsonObject(jsonObject)

    assert(item.type == ItemType.NOTE)

    return Note(
        id = item.id,
        userId = item.userId,
        type = item.type,
        name = item.name,
        createdAt = item.createdAt,
        updatedAt = item.updatedAt,
        deletedAt = item.deletedAt,
        parentId = item.parentId,
        encrypted = item.encrypted,
        title = jsonObject.getString("title"),
        preview = jsonObject.getString("preview"),
        thumbnailId = jsonObject.getValue("thumbnail_id") as? UUID,
        content = jsonObject.getJsonObject("content"),
        style = jsonObject.getValue("style") as? JsonObject,
        eventAt = item.eventAt,
        comment = item.comment,
        appScope = item.appScope
    )
}
