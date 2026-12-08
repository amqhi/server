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

class NoteSyncTest {

    @Test
    fun `created note must be retrieved`() {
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
                JsonArray().add("cloud").add("notes").add("music").add("web")
            )
        )

        val createdNote = createTestNote(
            client = client,
            baseUrl = baseUrl,
            accessToken = session.accessToken,
            attributes = itemAttributes,
            title = "My Note",
            subtitle = null,
            content = """ 
                {
                    "version": 1,
                    "blocks": [
                         {
                            "type": "text",
                            "kind": "paragraph",
                            "text": "This is my note"
                         }
                    ]
                }
            """.trimIndent(),
            style = null
        )

        HttpRequest.newBuilder()
            .uri(URI.create("${baseUrl}/notes"))
            .headers("Authorization", "Bearer ${session.accessToken}")
            .GET()
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)

                    val responseBody = JsonObject(response.body())

                    assert(responseBody.getBoolean("has_more") == false)
                    assert(responseBody.getJsonArray("notes").size() == 1)
                    testNoteFromJsonObject(responseBody.getJsonArray("notes").getJsonObject(0)).let {
                        assert(it.id == createdNote.id)
                    }
                }
            }

        HttpRequest.newBuilder()
            .uri(URI.create("${baseUrl}/notes/${createdNote.id}"))
            .headers("Authorization", "Bearer ${session.accessToken}")
            .GET()
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)

                    testNoteFromJsonObject(JsonObject(response.body())).let {
                        assert(it.id == createdNote.id)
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
    fun `note creation and updates must be synchronized across sessions`() {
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
            deviceName = "HP OHMAN",
            deviceOs = "windows",
            appType = AppType.NOTES
        )
        val session2 = testLogin(
            client = client,
            baseUrl = baseUrl,
            user = user,
            deviceName = "Lenovo Thinktwice",
            deviceOs = "linux",
            appType = AppType.NOTES
        )

        val itemAttributes = ItemAttributes(
            name = "My Note",
            eventAt = null,
            parentId = null,
            encrypted = false,
            comment = null,
            appScope = appScopeFromJsonArray(
                JsonArray().add("cloud").add("notes").add("music").add("photos").add("web").add("ai")
            )
        )

        val createdNote = createTestNote(
            client = client,
            baseUrl = baseUrl,
            accessToken = session1.accessToken,
            attributes = itemAttributes,
            title = "My Note",
            subtitle = null,
            content = """ 
                {
                    "version": 1,
                    "blocks": [
                         {
                            "type": "text",
                            "kind": "paragraph",
                            "text": "This is my note"
                         }
                    ]
                }
            """.trimIndent(),
            style = null
        )

        // The other session must receive the note creation event.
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
            // Verify that the synchronized note matches the created note.
            testNoteFromJsonObject(it.events[0].item).let { synchronizedNote ->
                assert(synchronizedNote.id == createdNote.id)
                assert(synchronizedNote.title == createdNote.title)
                assert(synchronizedNote.subtitle == synchronizedNote.subtitle)
                assert(synchronizedNote.style == synchronizedNote.style)
                assert(
                    synchronizedNote.content.getJsonArray("blocks").getJsonObject(0)
                        .getString("text") == createdNote.content.getJsonArray("blocks").getJsonObject(0)
                        .getString("text")
                )
            }

            acknowledgeTestSyncEvents(
                client = client,
                baseUrl = baseUrl,
                itemIds = arrayOf(createdNote.id),
                accessToken = session2.accessToken
            )
        }

        val updateNoteRequestBody = testNoteRequestBody(
            attributes = itemAttributes,
            title = "Updated Note",
            subtitle = "This is updated note",
            content = """ 
                {
                    "version": 1,
                    "blocks": [
                         {
                            "type": "text",
                            "kind": "paragraph",
                            "text": "This is my note"
                         },
                         {
                            "type": "text",
                            "kind": "paragraph",
                            "text": "It's a second line"
                         }
                    ]
                }
            """.trimIndent(),
            style = """ 
                {
                    "color": "#F0F0F0F0"
                }
            """.trimIndent(),
        )

        HttpRequest.newBuilder()
            .uri(URI.create("${baseUrl}/notes/${createdNote.id}"))
            .headers("Authorization", "Bearer ${session2.accessToken}")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(updateNoteRequestBody))
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assert(response.statusCode() == 200)

                    getTestSyncEvents(
                        client = client,
                        baseUrl = baseUrl,
                        accessToken = session1.accessToken
                    ).let {
                        // Verify that the synchronized note matches the updated note.
                        testNoteFromJsonObject(it.events[0].item).let { synchronizedNote ->
                            assert(synchronizedNote.id == createdNote.id)
                            assert(synchronizedNote.title != null)
                            assert(synchronizedNote.subtitle != null)
                            assert(synchronizedNote.style != null)
                            assert(synchronizedNote.content.getJsonArray("blocks").size() > 1)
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