package com.amqhi

import com.amqhi.common.LogConfig
import com.amqhi.models.AppType
import com.amqhi.models.ItemAttributes
import com.amqhi.models.SyncEventType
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
import java.time.OffsetDateTime

class UpdateUserTest {

    @Test
    fun `user name must be updated across sessions`() {
        LogConfig.setup()
        val vertx = Vertx.vertx()
        vertx.deployVerticle(App()).await()

        val baseUrl = "http://localhost:${System.getenv("PORT")?.toInt() ?: 8000}"

        val client = HttpClient.newHttpClient()

        val user = TestUser(
            email = "userNameMustBe${System.nanoTime()}@amqhi.com",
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
            deviceName = "oPhone",
            deviceOs = "ios",
            appType = AppType.PHOTOS
        )

        val session2 = testLogin(
            client = client,
            baseUrl = baseUrl,
            user = user,
            deviceName = "Bixel 3A",
            deviceOs = "android",
            appType = AppType.AI
        )

        val session3 = testLogin(
            client = client,
            baseUrl = baseUrl,
            user = user,
            deviceName = "Macaroni Studio",
            deviceOs = "macos",
            appType = AppType.WEB
        )

        HttpRequest.newBuilder()
            .uri(URI.create("$baseUrl/users/me"))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer ${session.accessToken}")
            .GET()
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)

                    val responseBody = JsonObject(response.body())

                    assert(responseBody.getString("name") == "me")
                }
            }

        val requestBody = """
            {
                "name": "meh"
            }
        """.trimIndent()

        HttpRequest.newBuilder()
            .uri(URI.create("$baseUrl/users/me"))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer ${session.accessToken}")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(requestBody))
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)
                }
            }

        HttpRequest.newBuilder()
            .uri(URI.create("$baseUrl/users/me"))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer ${session.accessToken}")
            .GET()
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)

                    val responseBody = JsonObject(response.body())

                    assert(responseBody.getString("name") == "meh")
                }
            }

        getTestSyncEvents(
            client = client,
            baseUrl = baseUrl,
            accessToken = session.accessToken,
        ).let { response ->
            assert(response.events.isEmpty())
        }

        getTestSyncEvents(
            client = client,
            baseUrl = baseUrl,
            accessToken = session2.accessToken,
        ).let { response ->
            assert(response.events.size == 1)
            assert(response.events.first().type == SyncEventType.UPDATE_PROFILE)
            assert(response.events.first().profile.getString("name") == "meh")
        }

        getTestSyncEvents(
            client = client,
            baseUrl = baseUrl,
            accessToken = session3.accessToken,
        ).let { response ->
            assert(response.events.size == 1)
        }

        deleteTestUser(
            client = client,
            baseUrl = baseUrl,
            accessToken = session.accessToken,
        )

    }

    @Test
    fun `user profile picture id must be updated across sessions`() {
        LogConfig.setup()
        val vertx = Vertx.vertx()
        vertx.deployVerticle(App()).await()

        val baseUrl = "http://localhost:${System.getenv("PORT")?.toInt() ?: 8000}"

        val client = HttpClient.newHttpClient()

        val user = TestUser(
            email = "userProfilePictureIdMustBe${System.nanoTime()}@amqhi.com",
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
            deviceName = "oPhone",
            deviceOs = "ios",
            appType = AppType.PHOTOS
        )

        val session2 = testLogin(
            client = client,
            baseUrl = baseUrl,
            user = user,
            deviceName = "Bixel 3A",
            deviceOs = "android",
            appType = AppType.AI
        )

        val session3 = testLogin(
            client = client,
            baseUrl = baseUrl,
            user = user,
            deviceName = "Macaroni Studio",
            deviceOs = "macos",
            appType = AppType.WEB
        )

        val imageFile = File(System.getenv("IMAGE_FILE_PATH") ?: "path/to/image.png")
        val createdFile = createTestFile(client = client, baseUrl = baseUrl, attributes = ItemAttributes(
            name = "image.png",
            eventAt = null,
            parentId = null,
            encrypted = false,
            comment = null,
            appScope = appScopeFromJsonArray(JsonArray().add("cloud").add("notes").add("music").add("photos").add("web").add("ai"))
        ), accessToken = session.accessToken,
            file = imageFile)

        acknowledgeTestSyncEvents(
            client = client,
            baseUrl = baseUrl,
            itemIds = arrayOf(createdFile.id),
            accessToken = session2.accessToken,
        )

        acknowledgeTestSyncEvents(
            client = client,
            baseUrl = baseUrl,
            itemIds = arrayOf(createdFile.id),
            accessToken = session3.accessToken,
        )

        val requestBody = """
            {
                "profile_picture_id": "${createdFile.id}"
            }
        """.trimIndent()

        HttpRequest.newBuilder()
            .uri(URI.create("$baseUrl/users/me"))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer ${session.accessToken}")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(requestBody))
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)
                }
            }

        HttpRequest.newBuilder()
            .uri(URI.create("$baseUrl/users/me"))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer ${session.accessToken}")
            .GET()
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)

                    val responseBody = JsonObject(response.body())

                    assert(responseBody.getString("profile_picture_id") == createdFile.id.toString())
                }
            }

        getTestSyncEvents(
            client = client,
            baseUrl = baseUrl,
            accessToken = session.accessToken,
        ).let { response ->
            assert(response.events.isEmpty())
        }

        getTestSyncEvents(
            client = client,
            baseUrl = baseUrl,
            accessToken = session2.accessToken,
        ).let { response ->
            assert(response.events.size == 1)
            assert(response.events.first().type == SyncEventType.UPDATE_PROFILE)
            assert(response.events.first().profile.getString("profile_picture_id") == createdFile.id.toString())
        }

        getTestSyncEvents(
            client = client,
            baseUrl = baseUrl,
            accessToken = session3.accessToken,
        ).let { response ->
            assert(response.events.size == 1)
            assert(response.events.first().type == SyncEventType.UPDATE_PROFILE)
            assert(response.events.first().profile.getString("profile_picture_id") == createdFile.id.toString())
        }

        deleteTestUser(
            client = client,
            baseUrl = baseUrl,
            accessToken = session.accessToken,
        )

    }

    @Test
    fun `user birth date must be updated`() {
        LogConfig.setup()
        val vertx = Vertx.vertx()
        vertx.deployVerticle(App()).await()

        val baseUrl = "http://localhost:${System.getenv("PORT")?.toInt() ?: 8000}"

        val client = HttpClient.newHttpClient()

        val user = TestUser(
            email = "userProfilePictureIdMustBe${System.nanoTime()}@amqhi.com",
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
            deviceName = "oPhone",
            deviceOs = "ios",
            appType = AppType.PHOTOS
        )

        val requestBody = """
            {
                "birth_date": "2026-12-10T16:08:00+09:00"
            }
        """.trimIndent()

        HttpRequest.newBuilder()
            .uri(URI.create("$baseUrl/users/me"))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer ${session.accessToken}")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(requestBody))
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)
                }
            }

        HttpRequest.newBuilder()
            .uri(URI.create("$baseUrl/users/me"))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer ${session.accessToken}")
            .GET()
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)

                    val responseBody = JsonObject(response.body())

                    assert(OffsetDateTime.parse(responseBody.getString("birth_date")).isEqual(OffsetDateTime.parse("2026-12-10T16:08:00+09:00")))
                }
            }

        deleteTestUser(
            client = client,
            baseUrl = baseUrl,
            accessToken = session.accessToken,
        )
    }

}