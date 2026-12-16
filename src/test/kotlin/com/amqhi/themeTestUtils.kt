package com.amqhi

import com.amqhi.models.Theme
import com.amqhi.models.ItemAttributes
import com.amqhi.models.ItemType
import com.amqhi.models.appScopeToJsonArray
import io.vertx.core.json.JsonObject
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

fun testThemeRequestBody(attributes: ItemAttributes, data: String) : String {
    return """ 
        {
         "name": ${if (attributes.name != null) "\"${attributes.name}\"" else null},
        "event_at": ${if (attributes.eventAt == null) null else "\"${attributes.eventAt}\""},
        "parent_id": ${if(attributes.parentId == null) null else "\"${attributes.parentId}\""},
        "encrypted": ${attributes.encrypted},
        "comment": ${if (attributes.comment == null) null else "\"${attributes.comment}\""},
        "app_scope": ${appScopeToJsonArray(attributes.appScope)},
        "data": $data
        }
    """.trimIndent()
}

fun createTestTheme(client: HttpClient, baseUrl: String, accessToken: String, attributes: ItemAttributes, data: String) : Theme {

    val body = testThemeRequestBody(
        attributes = attributes,
        data = data
    )

    val request = HttpRequest.newBuilder()
        .uri(URI.create("${baseUrl}/themes"))
        .headers("Authorization", "Bearer $accessToken")
        .POST(HttpRequest.BodyPublishers.ofString(body))
        .build()

    val response = client.send(request, HttpResponse.BodyHandlers.ofString())

    assert(response.statusCode() == 201)

    return testThemeFromJsonObject(JsonObject(response.body()))
}

fun testThemeFromJsonObject(jsonObject: JsonObject) : Theme {
    val item = testItemFromJsonObject(jsonObject)

    assert(item.type == ItemType.THEME)

    return Theme(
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
        data = jsonObject.getJsonObject("data")
    )
}
