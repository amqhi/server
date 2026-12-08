package com.amqhi

import com.amqhi.common.LogConfig
import com.amqhi.models.AppType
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

class ArtistSyncTest {

    @Test
    fun `created artist must be retrieved`() {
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
            deviceName = "Desktop",
            deviceOs = "windows",
            appType = AppType.MUSIC
        )

        val itemAttributes = ItemAttributes(
            name = "Jenny",
            eventAt = null,
            parentId = null,
            encrypted = false,
            comment = null,
            appScope = appScopeFromJsonArray(
                JsonArray().add("cloud").add("music").add("web")
            )
        )

        val createdArtist = createTestArtist(
            client = client,
            baseUrl = baseUrl,
            accessToken = session.accessToken,
            attributes = itemAttributes,
            metadata = """
                {
                    "name": "Jenny"
                }
            """.trimIndent()
        )

        HttpRequest.newBuilder()
            .uri(URI.create("${baseUrl}/artists"))
            .headers("Authorization", "Bearer ${session.accessToken}")
            .GET()
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)

                    val responseBody = JsonObject(response.body())

                    assert(responseBody.getBoolean("has_more") == false)
                    assert(responseBody.getJsonArray("artists").size() == 1)
                    testArtistFromJsonObject(responseBody.getJsonArray("artists").getJsonObject(0)).let {
                        assert(it.id == createdArtist.id)
                    }
                }
            }

        HttpRequest.newBuilder()
            .uri(URI.create("${baseUrl}/artists/${createdArtist.id}"))
            .headers("Authorization", "Bearer ${session.accessToken}")
            .GET()
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)

                    testArtistFromJsonObject(JsonObject(response.body())).let {
                        assert(it.id == createdArtist.id)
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
    fun `artist creation and updates must be synchronized across sessions`() {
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

        val session1 = testLogin(
            client = client,
            baseUrl = baseUrl,
            user = user,
            deviceName = "Cranberry PI",
            deviceOs = "linux",
            appType = AppType.MUSIC
        )
        val session2 = testLogin(
            client = client,
            baseUrl = baseUrl,
            user = user,
            deviceName = "Whitehole S7",
            deviceOs = "android",
            appType = AppType.MUSIC
        )

        val itemAttributes = ItemAttributes(
            name = "John",
            eventAt = null,
            parentId = null,
            encrypted = false,
            comment = null,
            appScope = appScopeFromJsonArray(
                JsonArray().add("cloud").add("music")
            )
        )

        val createdArtist = createTestArtist(
            client = client,
            baseUrl = baseUrl,
            accessToken = session1.accessToken,
            attributes = itemAttributes,
            metadata = """
                {
                    "name": {
                        "en": "John",
                        "ko": "존"
                    },
                    "debut": "2026-12-08T13:13:00+09:00"
                }
            """.trimIndent()
        )

        // The other session must receive the artist creation event.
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
            // Verify that the synchronized artist matches the created artist.
            testArtistFromJsonObject(it.events[0].item).let { synchronizedArtist ->
                assert(synchronizedArtist.id == createdArtist.id)
                assert(synchronizedArtist.metadata.getJsonObject("name").getString("en") == createdArtist.metadata.getJsonObject("name").getString("en"))
            }

            acknowledgeTestSyncEvents(
                client = client,
                baseUrl = baseUrl,
                itemIds = arrayOf(createdArtist.id),
                accessToken = session2.accessToken
            )
        }

        val updateArtistRequestBody = testArtistRequestBody(
            attributes = itemAttributes,
            metadata = """
                {
                    "name": "John",
                    "debut": "2026-12-08T13:13:00+09:00",
                    "bio": "Hello World"
                }
            """.trimIndent()
        )

        HttpRequest.newBuilder()
            .uri(URI.create("${baseUrl}/artists/${createdArtist.id}"))
            .headers("Authorization", "Bearer ${session2.accessToken}")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(updateArtistRequestBody))
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)

                    getTestSyncEvents(
                        client = client,
                        baseUrl = baseUrl,
                        accessToken = session1.accessToken
                    ).let {
                        // Verify that the synchronized artist matches the updated artist.
                        testArtistFromJsonObject(it.events[0].item).let { synchronizedArtist ->
                            assert(synchronizedArtist.id == createdArtist.id)
                            assert(synchronizedArtist.metadata.getString("name") == "John")
                            assert(synchronizedArtist.metadata.getString("bio") == "Hello World")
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