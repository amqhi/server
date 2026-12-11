package com.amqhi

import com.amqhi.common.LogConfig
import com.amqhi.models.AppType
import io.vertx.core.Vertx
import io.vertx.core.json.JsonObject
import org.junit.jupiter.api.Test
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.assertEquals

class PreferenceTest {

    @Test
    fun `preferences must be saved and retrieved for each app`() {
        LogConfig.setup()
        val vertx = Vertx.vertx()
        vertx.deployVerticle(App()).await()

        val baseUrl = "http://localhost:${System.getenv("PORT")?.toInt() ?: 8000}"

        val client = HttpClient.newHttpClient()

        val user = TestUser(
            email = "iLoveToSavePreferences${System.nanoTime()}@amqhi.com",
            password = "MyStrongPassword1234!!!",
            name = "iLoveToSavePreferences",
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
            deviceName = "Bedora",
            deviceOs = "linux",
            appType = AppType.NOTES
        )

        AppType.entries.forEach { appType ->
            val requestBody = """
                {
                    "search_engine": "dogdoggo",
                    "media_engine": "vic"
                }
            """.trimIndent()

            HttpRequest.newBuilder()
                .uri(URI.create("${baseUrl}/preferences/${appType.toString().lowercase()}"))
                .headers("Authorization", "Bearer ${session.accessToken}")
                .PUT(HttpRequest.BodyPublishers.ofString(requestBody))
                .build().let { request ->
                    client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                        assertEquals(200, response.statusCode())
                    }
                }

            HttpRequest.newBuilder()
                .uri(URI.create("${baseUrl}/preferences/${appType.toString().lowercase()}"))
                .headers("Authorization", "Bearer ${session.accessToken}")
                .GET()
                .build().let { request ->
                    client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                        assertEquals(200, response.statusCode())
                        val preferenceData = JsonObject(response.body()).getJsonObject("data")
                        assertEquals("dogdoggo", preferenceData.getString("search_engine"))
                        assertEquals("vic", preferenceData.getString("media_engine"))
                    }
                }

        }

        deleteTestUser(client = client, baseUrl = baseUrl, accessToken = session.accessToken)
    }

}