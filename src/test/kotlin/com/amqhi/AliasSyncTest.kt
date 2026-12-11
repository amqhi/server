package com.amqhi

import com.amqhi.common.LogConfig
import com.amqhi.models.AppType
import com.amqhi.models.FolderAttributes
import com.amqhi.models.ItemAttributes
import com.amqhi.models.appScopeFromJsonArray
import io.vertx.core.Vertx
import io.vertx.core.json.JsonArray
import io.vertx.core.json.JsonObject
import org.junit.jupiter.api.Test
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.assertEquals

class AliasSyncTest {

    @Test
    fun `created alias must be retrieved`() {
        LogConfig.setup()
        val vertx = Vertx.vertx()
        vertx.deployVerticle(App()).await()

        val baseUrl = "http://localhost:${System.getenv("PORT")?.toInt() ?: 8000}"

        val client = HttpClient.newHttpClient()

        val user = TestUser(
            email = "iLoveMusic${System.nanoTime()}@amqhi.com",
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
            deviceName = "Banana Cookie",
            deviceOs = "windows",
            appType = AppType.MUSIC
        )

        val createdFolder = createTestFolder(
            client = client,
            baseUrl = baseUrl,
            accessToken = session.accessToken,
            attributes = ItemAttributes(
                name = "My Playlist",
                eventAt = null,
                parentId = null,
                encrypted = false,
                comment = null,
                appScope = appScopeFromJsonArray(
                    JsonArray().add("music")
                )
            ),
            folderAttributes = FolderAttributes(
                backgroundId = null,
                backgroundColor = null,
                iconId = null,
                iconColor = null
            )
        )

        val createdSong = createTestSong(
            client = client,
            baseUrl = baseUrl,
            accessToken = session.accessToken,
            attributes = ItemAttributes(
                name = "Chocolate",
                eventAt = null,
                parentId = null,
                encrypted = false,
                comment = null,
                appScope = appScopeFromJsonArray(
                    JsonArray().add("cloud").add("music")
                )
            ),
            metadata = """
                {
                    "title": "Chocolate"
                }
            """.trimIndent()
        )

        val createdAlias = createTestAlias(
            client = client,
            baseUrl = baseUrl,
            accessToken = session.accessToken,
            attributes = ItemAttributes(
                name = "Chocolate",
                eventAt = null,
                parentId = createdFolder.id,
                encrypted = false,
                comment = null,
                appScope = appScopeFromJsonArray(
                    JsonArray().add("music")
                )
            ),
            targetId = createdSong.id
        )

        HttpRequest.newBuilder()
            .uri(URI.create("${baseUrl}/aliases"))
            .headers("Authorization", "Bearer ${session.accessToken}")
            .GET()
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)

                    val responseBody = JsonObject(response.body())

                    assert(responseBody.getBoolean("has_more") == false)
                    assert(responseBody.getJsonArray("aliases").size() == 1)
                    testAliasFromJsonObject(responseBody.getJsonArray("aliases").getJsonObject(0)).let {
                        assertEquals(it.id,createdAlias.id)
                        assertEquals(it.targetId, createdSong.id)
                    }
                }
            }

        HttpRequest.newBuilder()
            .uri(URI.create("${baseUrl}/aliases/${createdAlias.id}"))
            .headers("Authorization", "Bearer ${session.accessToken}")
            .GET()
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)

                    testAliasFromJsonObject(JsonObject(response.body())).let {
                        assertEquals(it.id,createdAlias.id)
                        assertEquals(it.targetId, createdSong.id)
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
    fun `alias creation and updates must be synchronized across sessions`() {
        LogConfig.setup()
        val vertx = Vertx.vertx()
        vertx.deployVerticle(App()).await()

        val baseUrl = "http://localhost:${System.getenv("PORT")?.toInt() ?: 8000}"

        val client = HttpClient.newHttpClient()

        val user = TestUser(
            email = "iLovePhotos${System.nanoTime()}@amqhi.com",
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
            deviceName = "uPhone",
            deviceOs = "ios",
            appType = AppType.PHOTOS
        )
        val session2 = testLogin(
            client = client,
            baseUrl = baseUrl,
            user = user,
            deviceName = "ENIAC",
            deviceOs = "windows",
            appType = AppType.WEB
        )

        val folder = createTestFolder(
            client = client,
            baseUrl = baseUrl,
            accessToken = session1.accessToken,
            attributes = ItemAttributes(
                name = "Photos",
                eventAt = null,
                parentId = null,
                encrypted = false,
                comment = null,
                appScope = appScopeFromJsonArray(
                    JsonArray().add("cloud").add("notes").add("photos")
                )
            ),
            folderAttributes = FolderAttributes(
                backgroundId = null,
                backgroundColor = null,
                iconId = null,
                iconColor = null
            )
        )

        val imageFile = File(System.getenv("IMAGE_FILE_PATH") ?: "path/to/image.png")

        val createdPhoto = createTestFile(client = client, baseUrl = baseUrl, attributes = ItemAttributes(
            name = "image.png",
            eventAt = null,
            parentId = null,
            encrypted = false,
            comment = null,
            appScope = appScopeFromJsonArray(JsonArray().add("cloud").add("notes").add("music").add("photos").add("web").add("ai"))
        ), accessToken = session1.accessToken,
            file = imageFile)

        // Acknowledge other item creation events to validate alias creation.
        acknowledgeTestSyncEvents(
            client = client,
            baseUrl = baseUrl,
            itemIds = arrayOf(folder.id, createdPhoto.id),
            accessToken = session2.accessToken,
        )

        val createdAlias = createTestAlias(
            client = client,
            baseUrl = baseUrl,
            accessToken = session1.accessToken,
            attributes = ItemAttributes(
                name = "my image.png",
                eventAt = null,
                parentId = folder.id,
                encrypted = false,
                comment = null,
                appScope = appScopeFromJsonArray(
                    JsonArray().add("cloud").add("notes").add("photos")
                )
            ),
            targetId = createdPhoto.id
        )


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
            // Verify that the synchronized alias matches the created alias.
            testAliasFromJsonObject(it.events[0].item).let { synchronizedAlias ->
                assert(synchronizedAlias.id == createdAlias.id)
                assert(synchronizedAlias.targetId == createdPhoto.id)
            }

            acknowledgeTestSyncEvents(
                client = client,
                baseUrl = baseUrl,
                itemIds = arrayOf(createdAlias.id),
                accessToken = session2.accessToken
            )
        }

        val updateAliasRequestBody = testAliasRequestBody(
            attributes = ItemAttributes(
                name = "image.png",
                eventAt = null,
                parentId = folder.id,
                encrypted = false,
                comment = null,
                appScope = appScopeFromJsonArray(
                    JsonArray().add("cloud").add("notes").add("photos")
                )
            ),
            targetId = folder.id.toString()
        )

        HttpRequest.newBuilder()
            .uri(URI.create("${baseUrl}/aliases/${createdAlias.id}"))
            .headers("Authorization", "Bearer ${session2.accessToken}")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(updateAliasRequestBody))
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)

                    getTestSyncEvents(
                        client = client,
                        baseUrl = baseUrl,
                        accessToken = session1.accessToken
                    ).let {
                        // Verify that the synchronized alias matches the updated alias.
                        testAliasFromJsonObject(it.events[0].item).let { synchronizedAlias ->
                            assert(synchronizedAlias.id == createdAlias.id)
                            assertEquals("image.png",synchronizedAlias.name)
                            assert(synchronizedAlias.targetId == folder.id)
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