package com.amqhi

import com.amqhi.common.LogConfig
import com.amqhi.models.AppType
import com.amqhi.models.Color
import com.amqhi.models.ItemAttributes
import com.amqhi.models.appScopeFromJsonArray
import io.vertx.core.Vertx
import io.vertx.core.json.JsonArray
import io.vertx.core.json.JsonObject
import org.junit.jupiter.api.Test
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.LocalDateTime

class ThemeSyncTest {

    @Test
    fun `created theme must be retrieved`() {
        LogConfig.setup()
        val vertx = Vertx.vertx()
        vertx.deployVerticle(App()).await()

        val baseUrl = "http://localhost:${System.getenv("PORT")?.toInt() ?: 8000}"

        val client = HttpClient.newHttpClient()

        val user = TestUser(
            email = "me${System.nanoTime()}@amqhi.com",
            password = "1234",
            name = "me",
        )
        createTestUser(
            client = client,
            baseUrl = baseUrl,
            user = user,
        )

        val session = testLogin(
            client = client,
            baseUrl = baseUrl,
            user = user,
            deviceName = "Alternative Phone",
            deviceOs = "postmarketos",
            appType = AppType.PHOTOS
        )

        val itemAttributes = ItemAttributes(
            name = "Cherry",
            eventAt = null,
            parentId = null,
            encrypted = false,
            comment = null,
            appScope = appScopeFromJsonArray(
                JsonArray().add("cloud").add("notes").add("music").add("web")
            )
        )

        val createdTheme = createTestTheme(
            client = client,
            baseUrl = baseUrl,
            accessToken = session.accessToken,
            attributes = itemAttributes,
            data = """
                {
                    "background_color": ${Color.argb(255, 255, 255, 255).value},
                    "surface_color": ${Color.argb(255, 245, 245, 245).value},
                    "text_color": ${Color.argb(255, 15, 15, 15).value},
                    "primary_color": ${Color.argb(255, 210, 10, 46).value}
                }
            """.trimIndent()
        )

        HttpRequest.newBuilder()
            .uri(URI.create("${baseUrl}/themes"))
            .headers("Authorization", "Bearer ${session.accessToken}")
            .GET()
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)

                    val responseBody = JsonObject(response.body())

                    assert(responseBody.getBoolean("has_more") == false)
                    assert(responseBody.getJsonArray("themes").size() == 1)
                    testThemeFromJsonObject(responseBody.getJsonArray("themes").getJsonObject(0)).let {
                        assert(it.id == createdTheme.id)
                        assert(it.data.getInteger("background_color") == Color.argb(255, 255, 255, 255).value)
                    }
                }
            }

        HttpRequest.newBuilder()
            .uri(URI.create("${baseUrl}/themes/${createdTheme.id}"))
            .headers("Authorization", "Bearer ${session.accessToken}")
            .GET()
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)

                    testThemeFromJsonObject(JsonObject(response.body())).let {
                        assert(it.id == createdTheme.id)
                    }
                }
            }

        deleteTestUser(
            client = client,
            baseUrl = baseUrl,
            accessToken = session.accessToken
        )

    }

    @Test
    fun `theme creation and updates must be synchronized across sessions`() {
        LogConfig.setup()
        val vertx = Vertx.vertx()
        vertx.deployVerticle(App()).await()

        val baseUrl = "http://localhost:${System.getenv("PORT")?.toInt() ?: 8000}"

        val client = HttpClient.newHttpClient()

        val now = LocalDateTime.now()

        val user = TestUser(
            email = "me${now.second}@amqhi.com",
            password = "1234",
            name = "me",
        )
        createTestUser(
            client = client,
            baseUrl = baseUrl,
            user = user,
        )

        val session1 = testLogin(
            client = client,
            baseUrl = baseUrl,
            user = user,
            deviceName = "Basic Phone",
            deviceOs = "postmarketos",
            appType = AppType.WEB
        )
        val session2 = testLogin(
            client = client,
            baseUrl = baseUrl,
            user = user,
            deviceName = "Waterdrop Labtop",
            deviceOs = "linux",
            appType = AppType.AI
        )

        val itemAttributes = ItemAttributes(
            name = "Blueberry",
            eventAt = null,
            parentId = null,
            encrypted = false,
            comment = null,
            appScope = appScopeFromJsonArray(
                JsonArray().add("cloud").add("notes").add("music")
            )
        )

        val createdTheme = createTestTheme(
            client = client,
            baseUrl = baseUrl,
            accessToken = session1.accessToken,
            attributes = itemAttributes,
            data = """
                {
                    "background_color": ${Color.argb(255, 255, 255, 255).value},
                    "surface_color": ${Color.argb(255, 245, 245, 245).value},
                    "text_color": ${Color.argb(255, 15, 15, 15).value},
                    "primary_color": ${Color.argb(255, 79, 134, 247).value},
                }
            """.trimIndent()
        )

        // The other session must receive the theme creation event.
        getTestSyncEvents(
            client = client,
            baseUrl = baseUrl,
            accessToken = session1.accessToken
        ).let {
            assert(it.events.isEmpty())
        }

        getTestSyncEvents(
            client = client,
            baseUrl = baseUrl,
            accessToken = session2.accessToken
        ).let {
            assert(it.events.size == 1)
            // Verify that the synchronized theme matches the created theme.
            testThemeFromJsonObject(it.events[0].item).let { synchronizedTheme ->
                assert(synchronizedTheme.id == createdTheme.id)
                assert(synchronizedTheme.data.getInteger("primary_color") == createdTheme.data.getInteger("primary_color"))
            }

            acknowledgeTestSyncEvents(
                client = client,
                baseUrl = baseUrl,
                itemIds = arrayOf(createdTheme.id),
                accessToken = session2.accessToken
            )
        }

        val updateThemeRequestBody = testThemeRequestBody(
            attributes = itemAttributes,
            data = """
                {
                    "background_color": ${Color.argb(255, 255, 255, 255).value},
                    "surface_color": ${Color.argb(255, 245, 245, 245).value},
                    "text_color": ${Color.argb(255, 55, 55, 55).value},
                    "primary_color": ${Color.argb(255, 79, 134, 247).value},
                }
            """.trimIndent()
        )

        HttpRequest.newBuilder()
            .uri(URI.create("${baseUrl}/themes/${createdTheme.id}"))
            .headers("Authorization", "Bearer ${session2.accessToken}")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(updateThemeRequestBody))
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)

                    getTestSyncEvents(
                        client = client,
                        baseUrl = baseUrl,
                        accessToken = session1.accessToken
                    ).let {
                        // Verify that the synchronized theme matches the updated theme.
                        testThemeFromJsonObject(it.events[0].item).let { synchronizedTheme ->
                            assert(synchronizedTheme.id == createdTheme.id)
                            assert(synchronizedTheme.data.getInteger("text_color") == Color.argb(255, 55, 55, 55).value)
                        }
                    }

                    getTestSyncEvents(
                        client = client,
                        baseUrl = baseUrl,
                        accessToken = session2.accessToken
                    ).let {
                        assert(it.events.isEmpty())
                    }
                }
            }

        deleteTestUser(
            client = client,
            baseUrl = baseUrl,
            accessToken = session1.accessToken
        )

    }

}