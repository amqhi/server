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

class AlbumSyncTest {

    @Test
    fun `created album must be retrieved`() {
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
            deviceName = "IBM 5100",
            deviceOs = "macos",
            appType = AppType.MUSIC
        )

        val itemAttributes = ItemAttributes(
            name = "My Song",
            eventAt = null,
            parentId = null,
            encrypted = false,
            comment = null,
            appScope = appScopeFromJsonArray(
                JsonArray().add("cloud").add("albums").add("music").add("web")
            )
        )

        val createdAlbum = createTestAlbum(
            client = client,
            baseUrl = baseUrl,
            accessToken = session.accessToken,
            attributes = itemAttributes,
            metadata = """
                {
                    "title": {
                        "en": "HI",
                        "ko": "저리가"
                    },
                    "genre": {
                        "en": "Rock"
                    }
                }
            """.trimIndent()
        )

        HttpRequest.newBuilder()
            .uri(URI.create("${baseUrl}/albums"))
            .headers("Authorization", "Bearer ${session.accessToken}")
            .GET()
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)

                    val responseBody = JsonObject(response.body())

                    assert(responseBody.getBoolean("has_more") == false)
                    assert(responseBody.getJsonArray("albums").size() == 1)
                    testAlbumFromJsonObject(responseBody.getJsonArray("albums").getJsonObject(0)).let {
                        assert(it.id == createdAlbum.id)
                    }
                }
            }

        HttpRequest.newBuilder()
            .uri(URI.create("${baseUrl}/albums/${createdAlbum.id}"))
            .headers("Authorization", "Bearer ${session.accessToken}")
            .GET()
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)

                    testAlbumFromJsonObject(JsonObject(response.body())).let {
                        assert(it.id == createdAlbum.id)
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
    fun `album creation and updates must be synchronized across sessions`() {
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
            deviceName = "aPhone",
            deviceOs = "ios",
            appType = AppType.MUSIC
        )
        val session2 = testLogin(
            client = client,
            baseUrl = baseUrl,
            user = user,
            deviceName = "Blackhole",
            deviceOs = "android",
            appType = AppType.MUSIC
        )

        val itemAttributes = ItemAttributes(
            name = "My Music",
            eventAt = null,
            parentId = null,
            encrypted = false,
            comment = null,
            appScope = appScopeFromJsonArray(
                JsonArray().add("cloud").add("albums").add("music")
            )
        )

        val createdAlbum = createTestAlbum(
            client = client,
            baseUrl = baseUrl,
            accessToken = session1.accessToken,
            attributes = itemAttributes,
            metadata = """
                {
                    "title": {
                        "en": "I LOVE YOU",
                        "ko": "선전포고"
                    },
                    "genre": {
                        "en": "Pop"
                    }
                }
            """.trimIndent()
        )

        // The other session must receive the album creation event.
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
            // Verify that the synchronized album matches the created album.
            testAlbumFromJsonObject(it.events[0].item).let { synchronizedAlbum ->
                assert(synchronizedAlbum.id == createdAlbum.id)
                assert(synchronizedAlbum.metadata.getJsonObject("title").getString("en") == createdAlbum.metadata.getJsonObject("title").getString("en"))
            }

            acknowledgeTestSyncEvents(
                client = client,
                baseUrl = baseUrl,
                itemIds = arrayOf(createdAlbum.id),
                accessToken = session2.accessToken
            )
        }

        val updateAlbumRequestBody = testAlbumRequestBody(
            attributes = itemAttributes,
            metadata = """
                {
                    "title": {
                        "en": "I LOVE YOU Remix",
                        "ko": "사랑한다고"
                    },
                    "genre": {
                        "en": "Pop"
                    }
                }
            """.trimIndent()
        )

        HttpRequest.newBuilder()
            .uri(URI.create("${baseUrl}/albums/${createdAlbum.id}"))
            .headers("Authorization", "Bearer ${session2.accessToken}")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(updateAlbumRequestBody))
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)

                    getTestSyncEvents(
                        client = client,
                        baseUrl = baseUrl,
                        accessToken = session1.accessToken
                    ).let {
                        // Verify that the synchronized album matches the updated album.
                        testAlbumFromJsonObject(it.events[0].item).let { synchronizedAlbum ->
                            assert(synchronizedAlbum.id == createdAlbum.id)
                            assert(synchronizedAlbum.metadata.getJsonObject("title").getString("en") == "I LOVE YOU Remix")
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