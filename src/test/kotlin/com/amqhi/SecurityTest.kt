package com.amqhi

import com.amqhi.common.LogConfig
import com.amqhi.models.AppType
import io.vertx.core.Vertx
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.LocalDateTime
import kotlin.test.assertNotEquals

class SecurityTest {

    @Test
    fun revokedAccessTokenCannotBeUsed() {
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
        createTestUser(client = client, baseUrl = baseUrl, user = user)

        val session = testLogin(client, baseUrl = baseUrl, user = user, deviceName = "LOWHP Laptop", deviceOs = "windows", appType = AppType.NOTES)

        val logoutRequest = HttpRequest.newBuilder()
            .uri(URI.create("$baseUrl/auth/logout"))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer ${session.accessToken}")
            .POST(HttpRequest.BodyPublishers.noBody())
            .build()

        val logoutResponse = client.send(logoutRequest, HttpResponse.BodyHandlers.ofString())

        assert(logoutResponse.statusCode() == 200)

        val getItemsRequest = HttpRequest.newBuilder()
            .uri(URI.create("$baseUrl/items"))
            .headers("Authorization", "Bearer ${session.accessToken}")
            .GET()
            .build()

        val getItemsResponse = client.send(getItemsRequest, HttpResponse.BodyHandlers.ofString())

        assert(getItemsResponse.statusCode() == 401)

        val session2 = testLogin(client, baseUrl = baseUrl, user = user, deviceName = "LOWHP Laptop", deviceOs = "windows", appType = AppType.NOTES)

        deleteTestUser(client = client, baseUrl = baseUrl, accessToken = session2.accessToken)
    }

    @Test
    fun `user password must be changed with right password`() {
        LogConfig.setup()
        val vertx = Vertx.vertx()
        vertx.deployVerticle(App()).await()

        val baseUrl = "http://localhost:${System.getenv("PORT")?.toInt() ?: 8000}"

        val client = HttpClient.newHttpClient()

        val user = TestUser(
            email = "userPasswordMustBeChanged${System.nanoTime()}@amqhi.com",
            password = "1234",
            name = "user password must be changed with right password",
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

        val wrongPasswordRequestBody = """
            {
                "current_password": "HAHAHA IM GONNA HACK YOU",
                "new_password": "123456789"
            }
        """.trimIndent()

        HttpRequest.newBuilder()
            .uri(URI.create("${baseUrl}/users/me/password"))
            .headers("Authorization", "Bearer ${session.accessToken}")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(wrongPasswordRequestBody))
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    // TODO: Assert 401 once failure handling is implemented for the password change API.
                    assertNotEquals(200, response.statusCode())
                }
            }

        val rightPasswordRequestBody = """
            {
                "current_password": "1234",
                "new_password": "123456789"
            }
        """.trimIndent()

        HttpRequest.newBuilder()
            .uri(URI.create("${baseUrl}/users/me/password"))
            .headers("Authorization", "Bearer ${session.accessToken}")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(rightPasswordRequestBody))
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assertEquals(200, response.statusCode())
                }
            }

        val wrongPasswordUser = TestUser(
            email = user.email,
            password = "1234",
            name = "user password must be changed with right password",
        )
        val wrongPasswordLoginRequest = testLoginRequest(client, baseUrl, wrongPasswordUser, "Hacker", "linux", AppType.MUSIC)

        val wrongPasswordLoginResponse = client.send(wrongPasswordLoginRequest, HttpResponse.BodyHandlers.ofString())

        assertEquals(401, wrongPasswordLoginResponse.statusCode())

        val rightPasswordUser = TestUser(
            email = user.email,
            password = "123456789",
            name = "user password must be changed with right password",
        )

        val rightPasswordLoginRequest = testLoginRequest(client, baseUrl, rightPasswordUser, "My Desktop", "linux", AppType.MUSIC)

        val rightPasswordLoginResponse = client.send(rightPasswordLoginRequest, HttpResponse.BodyHandlers.ofString())

        assertEquals(200, rightPasswordLoginResponse.statusCode())

        deleteTestUser(
            client = client,
            baseUrl = baseUrl,
            accessToken = session.accessToken
        )
    }

    @Test
    fun `other sessions must be logged out when user password changes`() {
        LogConfig.setup()
        val vertx = Vertx.vertx()
        vertx.deployVerticle(App()).await()

        val baseUrl = "http://localhost:${System.getenv("PORT")?.toInt() ?: 8000}"

        val client = HttpClient.newHttpClient()

        val user = TestUser(
            email = "otherSessionsMustBeLoggedOut${System.nanoTime()}@amqhi.com",
            password = "1234",
            name = "other sessions must be logged out",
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

        val otherSession1 = testLogin(
            client = client,
            baseUrl = baseUrl,
            user = user,
            deviceName = "Deskbelow",
            deviceOs = "windows",
            appType = AppType.CLOUD
        )

        val otherSession2 = testLogin(
            client = client,
            baseUrl = baseUrl,
            user = user,
            deviceName = "Cell ZPS",
            deviceOs = "linux",
            appType = AppType.NOTES
        )

        val otherSession3 = testLogin(
            client = client,
            baseUrl = baseUrl,
            user = user,
            deviceName = "Bold",
            deviceOs = "ios",
            appType = AppType.PHOTOS
        )

        val changePasswordRequestBody = """
            {
                "current_password": "1234",
                "new_password": "123456789"
            }
        """.trimIndent()

        HttpRequest.newBuilder()
            .uri(URI.create("${baseUrl}/users/me/password"))
            .headers("Authorization", "Bearer ${session.accessToken}")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(changePasswordRequestBody))
            .build().let { request ->
                client.send(request, HttpResponse.BodyHandlers.ofString()).let { response ->
                    assertEquals(200, response.statusCode())
                }
            }

        // Verify that the current session remains active after changing the password.
        getTestSyncEventsRaw(
            client = client,
            baseUrl = baseUrl,
            accessToken = session.accessToken
        ).let {
            assertEquals(200, it.statusCode())
        }

        // Verify that other sessions are invalidated after changing the password.
        getTestSyncEventsRaw(
            client = client,
            baseUrl = baseUrl,
            accessToken = otherSession1.accessToken
        ).let {
            assertEquals(401, it.statusCode())
        }

        getTestSyncEventsRaw(
            client = client,
            baseUrl = baseUrl,
            accessToken = otherSession2.accessToken
        ).let {
            assertEquals(401, it.statusCode())
        }

        getTestSyncEventsRaw(
            client = client,
            baseUrl = baseUrl,
            accessToken = otherSession3.accessToken
        ).let {
            assertEquals(401, it.statusCode())
        }

        deleteTestUser(
            client = client,
            baseUrl = baseUrl,
            accessToken = session.accessToken
        )
    }

}