package com.amqhi

import com.amqhi.models.Alias
import com.amqhi.models.ItemAttributes
import com.amqhi.models.ItemType
import com.amqhi.models.appScopeToJsonArray
import io.vertx.core.json.JsonObject
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID

fun testAliasRequestBody(attributes: ItemAttributes, targetId: String) : String {
    return """ 
        {
         "name": ${if (attributes.name != null) "\"${attributes.name}\"" else null},
        "event_at": ${if (attributes.eventAt == null) null else "\"${attributes.eventAt}\""},
        "parent_id": ${if(attributes.parentId == null) null else "\"${attributes.parentId}\""},
        "encrypted": ${attributes.encrypted},
        "comment": ${if (attributes.comment == null) null else "\"${attributes.comment}\""},
        "app_scope": ${appScopeToJsonArray(attributes.appScope)},
        "target_id": "$targetId"
        }
    """.trimIndent()
}

fun createTestAlias(client: HttpClient, baseUrl: String, accessToken: String, attributes: ItemAttributes, targetId: String) : Alias {

    val body = testAliasRequestBody(
        attributes = attributes,
        targetId = targetId
    )

    val request = HttpRequest.newBuilder()
        .uri(URI.create("${baseUrl}/aliases"))
        .headers("Authorization", "Bearer $accessToken")
        .POST(HttpRequest.BodyPublishers.ofString(body))
        .build()

    val response = client.send(request, HttpResponse.BodyHandlers.ofString())

    assert(response.statusCode() == 201)

    return testAliasFromJsonObject(JsonObject(response.body()))
}

fun createTestAlias(client: HttpClient, baseUrl: String, accessToken: String, attributes: ItemAttributes, targetId: UUID) : Alias = createTestAlias(client, baseUrl, accessToken, attributes, targetId.toString())

fun testAliasFromJsonObject(jsonObject: JsonObject) : Alias {
    val item = testItemFromJsonObject(jsonObject)

    assert(item.type == ItemType.ALIAS)

    return Alias(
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
        targetId = jsonObject.getString("target_id").let { UUID.fromString(it) }
    )
}
