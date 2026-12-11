package com.amqhi.services

import com.amqhi.models.AccessToken
import com.amqhi.models.AppType
import com.amqhi.models.AuthToken
import com.amqhi.models.AuthenticatedUser
import com.amqhi.models.LoginType
import com.amqhi.models.OsType
import com.amqhi.models.TokenPair
import com.amqhi.models.User
import com.amqhi.models.UserDevice
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.password4j.Password
import io.vertx.core.Future
import io.vertx.core.Vertx
import io.vertx.core.WorkerExecutor
import io.vertx.core.json.JsonObject
import io.vertx.ext.auth.JWTOptions
import io.vertx.ext.auth.PubSecKeyOptions
import io.vertx.ext.auth.authentication.TokenCredentials
import io.vertx.ext.auth.jwt.JWTAuth
import io.vertx.ext.auth.jwt.JWTAuthOptions
import io.vertx.ext.auth.oauth2.OAuth2Auth
import io.vertx.ext.auth.oauth2.OAuth2Options
import io.vertx.ext.auth.oauth2.providers.GoogleAuth
import io.vertx.sqlclient.Pool
import io.vertx.sqlclient.Tuple
import java.lang.System
import java.net.URI
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.OffsetDateTime
import java.util.Base64
import java.util.UUID

class AuthService(
    vertx: Vertx,
    private val pool: Pool,
    private val webClientService: WebClientService,
    private val workerExecutor: WorkerExecutor,
    private val googleClientIdWeb: String = System.getenv("GOOGLE_CLIENT_ID_WEB"),
    private val googleClientSecretWeb: String = System.getenv("GOOGLE_CLIENT_SECRET_WEB"),
    googleClientIdAndroid: String = System.getenv("GOOGLE_CLIENT_ID_ANDROID"),
    googleClientIdIOS: String = System.getenv("GOOGLE_CLIENT_ID_IOS")
) {

    private val revokedTokens = vertx.sharedData().getLocalMap<UUID, Long>("revoked_tokens")

    private val config = JWTAuthOptions()
        .setPubSecKeys(
            listOf(
                PubSecKeyOptions()
                    .setAlgorithm("HS256")
                    .setBuffer(System.getenv("JWT_SECRET_KEY"))
            )
        )
    private val jwtAuth: JWTAuth = JWTAuth.create(vertx, config)

    private val googleVerifier = GoogleIdTokenVerifier.Builder(
        NetHttpTransport(),
        GsonFactory()
    )
        .setAudience(listOf(googleClientIdIOS, googleClientIdAndroid))
        .build()
    var oauth2: OAuth2Auth? = null

    fun authenticate(accessToken: String): Future<AuthenticatedUser> {
        return jwtAuth.authenticate(TokenCredentials(accessToken)).compose { jwtUser ->
            val refreshTokenId = UUID.fromString(jwtUser.get("jti"))
            if(isRefreshTokenRevoked(refreshTokenId)) {
                // TODO: Replace with domain exception
                return@compose Future.failedFuture(Exception("Token has been revoked"))
            }
            Future.succeededFuture(
                AuthenticatedUser(
                    id = UUID.fromString(jwtUser.get("sub")),
                    email = jwtUser.get("email"),
                    name = jwtUser.get("name"),
                    deviceId = UUID.fromString(jwtUser.get("device_id")),
                )
            )
        }
    }

    fun init(vertx: Vertx) {
        GoogleAuth.discover(
            vertx,
            OAuth2Options()
                .setClientId(googleClientIdWeb)
                .setClientSecret(googleClientSecretWeb)
                .setSite("https://accounts.google.com")
                .setTokenPath("https://www.googleapis.com/oauth2/v3/token")
                .setAuthorizationPath("/o/oauth2/auth"),
        )
            .onSuccess {
                println("Successfully initialized Google OAuth API")
                oauth2 = it
            }.onFailure {
                println("Failed to initialize Google OAuth API")
                println(it.message)
            }
    }

    fun hashPassword(rawPassword: String) : Future<String> {
        return workerExecutor.executeBlocking {
            Password.hash(rawPassword).withArgon2().result
        }
    }

    fun verifyPassword(password: String, hashedExistingPassword: String) : Future<Void> {
        return workerExecutor.executeBlocking {
            val matches = Password.check(password, hashedExistingPassword).withArgon2()
            if (!matches) {
                // TODO: use domain specific exeption
                throw NoSuchElementException()
            }
        }.mapEmpty()
    }

    fun login(
        email: String,
        password: String,
        deviceName: String?,
        ipAddress: String?,
        osType: String?,
        appType: String
    ): Future<TokenPair> {
        return pool.preparedQuery(
            """
            SELECT password, id, name FROM "users" WHERE email = $1 AND "login_type" = $2
        """.trimIndent()
        )
            .execute(Tuple.of(email, LoginType.NORMAL.toString().lowercase()))
            .compose { rows ->
                if (!rows.any()) {
                    // TODO: Use domain specific exception
                    return@compose Future.failedFuture(NoSuchElementException())
                }

                val row = rows.first()
                val userId = row.getUUID("id")

                verifyPassword(password, row.getString("password"))
                    .compose {
                        generatedUserDevice(
                            userId = userId,
                            name = deviceName,
                            osType = osType?.let { OsType.valueOf(it.uppercase()) },
                            appType = AppType.valueOf(appType),
                        )
                    }
                    .compose { userDevice ->
                        generatedRefreshToken(userId, ipAddress, userDevice.id).map { token ->
                            TokenPair(
                                refreshToken = token,
                                accessToken = generatedAccessToken(
                                    userId = userId,
                                    email = email,
                                    name = row.getString("name"),
                                    refreshTokenId = token.id.toString(),
                                    deviceId = userDevice.id,
                                    deviceBitMask = userDevice.bitMask
                                )
                            )
                        }
                    }
            }

    }

    fun logout(accessToken: String): Future<Void> {
        return jwtAuth.authenticate(TokenCredentials(accessToken)).compose {
            val userId = UUID.fromString(it.get("sub"))
            val deviceId = UUID.fromString(it.get("device_id"))
            val refreshTokenId = UUID.fromString(it.get("jti"))
            // TODO: Cache revoked tokens in case the server becomes unavailable.
            // Keep revoked tokens in memory for 15 minutes.
            // Reject authentication if the access token belongs to a revoked session.
            revokedTokens[refreshTokenId] = System.currentTimeMillis() + 15 * 60 * 1000

            // Tokens are also deleted when their associated device is deleted,
            // because the tokens table references the device ID with ON DELETE CASCADE.
            pool.preparedQuery(
                """
                DELETE FROM "user_devices" WHERE id = $1 AND user_id = $2
            """.trimIndent()
            )
                .execute(Tuple.of(deviceId, userId))
                .mapEmpty()
        }
    }

    /**
     * Checks whether a refresh token has been revoked.
     *
     * Removes the cached entry if it has expired.
     */
    fun isRefreshTokenRevoked(tokenId: UUID): Boolean {
        val expiration = revokedTokens[tokenId] ?: return false

        if (System.currentTimeMillis() >= expiration) {
            revokedTokens.remove(tokenId)
            return false
        }

        return true
    }

    fun generatedUserDevice(userId: UUID, name: String?, osType: OsType?, appType: AppType): Future<UserDevice> {
        return pool.preparedQuery(
            """
                    WITH next_bit AS (
                    SELECT 
                        COALESCE(MAX(bit_mask) * 2, 1) AS new_mask
                    FROM user_devices 
                    WHERE user_id = $1
                    )
                    INSERT INTO user_devices (
                        user_id, 
                        name, 
                        os, 
                        app_type,
                        bit_mask, 
                        registered_at, 
                        last_active_at
                    )
                    SELECT 
                        $1,
                        $2,
                        $3,
                        $4,
                        nb.new_mask,
                        NOW(), 
                        NOW()
                    FROM next_bit nb
                    RETURNING *;
        """.trimIndent()
        )
            .execute(
                Tuple.of(userId, name, osType?.toString()?.lowercase(), appType.toString().lowercase())
            )
            .map {
                val row = it.first()
                UserDevice(
                    id = row.getUUID("id"),
                    userId = row.getUUID("user_id"),
                    name = row.getValue("name") as? String,
                    os = (row.getValue("os") as? String)?.let { data -> OsType.valueOf(data.uppercase()) },
                    appType = AppType.valueOf(row.getString("app_type").uppercase()),
                    bitMask = row.getInteger("bit_mask"),
                    registeredAt = row.getOffsetDateTime("registered_at"),
                    lastActiveAt = row.getOffsetDateTime("last_active_at"),
                )
            }
    }

    fun updateUserDeviceLastActiveAt(deviceId: UUID, userId: UUID): Future<Void> {
        return pool.preparedQuery(
            """
            UPDATE "user_devices" SET "last_active_at" = NOW()
            WHERE "user_id" = $1 AND "id" = $2
        """.trimIndent()
        )
            .execute(
                Tuple.of(
                    userId,
                    deviceId
                )
            )
            .mapEmpty()
    }

    fun generatedRefreshToken(userId: UUID, ipAddress: String?, deviceId: UUID): Future<AuthToken> {
        val rawToken = ByteArray(32).let {
            SecureRandom().nextBytes(it)
            Base64.getUrlEncoder().withoutPadding().encodeToString(it)
        }
        val hashedToken = MessageDigest.getInstance("SHA-256")
            .digest(rawToken.toByteArray())
            .joinToString("") { "%02x".format(it) }

        val expiresAt = OffsetDateTime.now().plusDays(30)

        val query = """
        INSERT INTO tokens (user_id, value, expires_at, created_at, device_id, ip_address)
        VALUES ($1, $2, $3, NOW(), $4, $5)
        RETURNING "id"
    """.trimIndent()
        return pool.preparedQuery(query)
            .execute(Tuple.of(userId, hashedToken, expiresAt, deviceId, ipAddress))
            .map {
                AuthToken(
                    id = it.first().getUUID("id"),
                    userId = userId,
                    value = rawToken,
                    expiresAt = expiresAt,
                    ipAddress = ipAddress,
                    deviceId = deviceId
                )
            }
    }

    fun generatedAccessToken(
        userId: UUID,
        email: String,
        name: String,
        refreshTokenId: String,
        deviceId: UUID,
        deviceBitMask: Int
    ): AccessToken {
        val claims = JsonObject()
            .put("sub", userId.toString())
            .put("email", email)
            .put("name", name)
            .put("jti", refreshTokenId)
            .put("device_id", deviceId.toString())
            .put("device_bit_mask", deviceBitMask)

        val token = jwtAuth.generateToken(
            claims,
            JWTOptions()
                .setExpiresInSeconds(600)
                .setIssuer("Amqhi")
        )
        return AccessToken(
            token,
            600
        )
    }

    private fun refreshedTokenPair(
        userId: UUID,
        refreshTokenId: String,
        deviceId: UUID,
        deviceBitMask: Int,
        refreshToken: AuthToken
    ): Future<TokenPair> {
        return pool.preparedQuery(
            """
            SELECT id, email, name FROM "users" WHERE id = $1
        """.trimIndent()
        ).execute(Tuple.of(userId))
            .map { rows ->
                if (!rows.any()) {
                    // TODO: Use domain specific exception
                    throw NoSuchElementException()
                }
                val row = rows.first()
                TokenPair(
                    refreshToken = refreshToken,
                    accessToken = generatedAccessToken(
                        userId = row.getUUID("id"),
                        name = row.getString("name"),
                        email = row.getString("email"),
                        refreshTokenId = refreshTokenId,
                        deviceId = deviceId,
                        deviceBitMask = deviceBitMask
                    )
                )
            }
    }

    fun refreshToken(refreshToken: String, ipAddress: String?): Future<TokenPair> {
        val hashedToken = MessageDigest.getInstance("SHA-256")
            .digest(refreshToken.toByteArray())
            .joinToString("") { "%02x".format(it) }

        return pool.preparedQuery(
            """
            SELECT 
                t.id,
                t.user_id,
                t.device_id,
                t.expires_at,
                d.bit_mask
            FROM "tokens" t
            JOIN "user_devices" d 
              ON d.id = t.device_id 
             AND d.user_id = t.user_id
            WHERE t.value = $1 
              AND t.revoked_at IS NULL;
        """.trimIndent()
        ).execute(Tuple.of(hashedToken)).compose { rows ->
            if (!rows.any()) {
                // TODO: Use domain specific exception
                return@compose Future.failedFuture(Exception())
            }
            val refreshTokenId = rows.first().getUUID("id")
            val deviceBitMask = rows.first().getInteger("bit_mask")
            val deviceId = rows.first().getUUID("device_id")
            val refreshTokenExpiresAt = rows.first().getOffsetDateTime("expires_at")
            val userId = rows.first().getUUID("user_id")

            if (refreshTokenExpiresAt.isBefore(OffsetDateTime.now().plusHours(6))) {
                pool.preparedQuery(
                    """
            UPDATE "tokens" 
            SET revoked_at = NOW() 
            WHERE value = $1 AND user_id = $2 AND revoked_at IS NULL
            RETURNING "id"
        """.trimIndent()
                )
                    .execute(Tuple.of(hashedToken, userId))
                    .compose { rows ->
                        if (!rows.any()) {
                            // TODO: Use domain specific exception
                            throw NoSuchElementException()
                        }

                        generatedRefreshToken(
                            userId = userId,
                            deviceId = deviceId,
                            ipAddress = ipAddress
                        )
                    }.compose { refreshToken ->
                        updateUserDeviceLastActiveAt(
                            deviceId = deviceId,
                            userId = userId
                        )
                            .compose {
                                refreshedTokenPair(
                                    userId = userId,
                                    refreshTokenId = refreshToken.id.toString(),
                                    deviceId = deviceId,
                                    deviceBitMask = deviceBitMask,
                                    refreshToken = refreshToken
                                )
                            }
                    }
            } else {
                refreshedTokenPair(
                    userId = userId,
                    refreshTokenId = refreshTokenId.toString(),
                    deviceId = deviceId,
                    deviceBitMask = deviceBitMask,
                    refreshToken = AuthToken(
                        id = refreshTokenId,
                        userId = userId,
                        deviceId = deviceId,
                        value = refreshToken,
                        expiresAt = refreshTokenExpiresAt,
                        ipAddress = ipAddress
                    )
                )
            }
        }
    }

    fun getOrCreateUser(email: String, providerId: String, name: String, loginType: LoginType): Future<User> {
        return pool.preparedQuery(
            """
        INSERT INTO users (email, provider_id, name, created_at, login_type)
        VALUES ($1, $2, $3, NOW(), $4)
        ON CONFLICT (provider_id) DO NOTHING
    """
        ).execute(Tuple.of(email, providerId, name, loginType.toString().lowercase()))
            .flatMap {
                pool.preparedQuery("SELECT * FROM users WHERE provider_id = $1")
                    .execute(Tuple.of(providerId))
            }
            .map { rows ->
                val row = rows.first()
                User.from(row)
            }
    }


    fun exchangeGoogleToken(
        idToken: String,
        deviceName: String?,
        ipAddress: String?,
        osType: String?,
        appType: String
    ): Future<TokenPair> {
        return workerExecutor.executeBlocking {
            googleVerifier.verify(idToken)
        }
            .compose { googleIdToken ->
                val payload = googleIdToken.payload
                getOrCreateUser(
                    email = payload.email,
                    providerId = payload.subject,
                    name = payload["name"] as? String ?: "",
                    loginType = LoginType.GOOGLE
                )
            }
            .compose { user ->
                generatedUserDevice(
                    userId = user.id,
                    name = deviceName,
                    osType = osType?.let { OsType.valueOf(it) },
                    appType = AppType.valueOf(appType)
                )
                    .compose { device ->
                        generatedRefreshToken(
                            userId = user.id,
                            deviceId = device.id,
                            ipAddress = ipAddress
                        )
                            .map { authToken ->
                                TokenPair(
                                    accessToken = generatedAccessToken(
                                        userId = user.id,
                                        email = user.email,
                                        name = user.name,
                                        refreshTokenId = authToken.id.toString(),
                                        deviceId = device.id,
                                        deviceBitMask = device.bitMask
                                    ),
                                    refreshToken = authToken
                                )
                            }
                    }
            }

    }

    // TODO: Replace with Vert.x Google Auth provider
    fun googleCallback(
        code: String,
        ipAddress: String?,
        deviceName: String?,
        osType: String?,
        appType: String
    ): Future<TokenPair> {

        val rawFormData =
            """code=${code}&client_id=${googleClientIdWeb}&client_secret=${googleClientSecretWeb}&redirect_uri=http://localhost:8000/auth/google/callback&grant_type=authorization_code"""
        val request = HttpRequest.newBuilder()
            .uri(URI.create("https://oauth2.googleapis.com/token"))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(rawFormData))
            .build()

        val completableFuture = webClientService.fallbackClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())

        return Future.fromCompletionStage(completableFuture).compose { response ->
            val body = JsonObject(response.body())
            val idToken = body.getString("id_token")

            val parts = idToken.split(".")
            if (parts.size == 3) {
                val payload = String(Base64.getUrlDecoder().decode(parts[1]))
                val payloadJson = JsonObject(payload)

                val googleUserId = payloadJson.getString("sub")
                val email = payloadJson.getString("email")
                getOrCreateUser(
                    email = email,
                    providerId = googleUserId,
                    name = payloadJson.getString("name"),
                    loginType = LoginType.GOOGLE
                ).compose { user ->
                    generatedUserDevice(
                        userId = user.id,
                        name = deviceName,
                        osType = osType?.let { OsType.valueOf(it) },
                        appType = AppType.valueOf(appType)
                    )
                        .compose { userDevice ->
                            generatedRefreshToken(user.id, ipAddress, userDevice.id).map { token ->
                                TokenPair(
                                    refreshToken = token,
                                    accessToken = generatedAccessToken(
                                        userId = user.id,
                                        email = user.email,
                                        name = user.name,
                                        refreshTokenId = token.id.toString(),
                                        deviceId = userDevice.id,
                                        deviceBitMask = userDevice.bitMask
                                    )
                                )
                            }
                        }
                }
            } else {
                return@compose Future.failedFuture(Exception())
            }
        }
    }

    fun deleteObsoleteTokens(): Future<Void> {
        return pool.preparedQuery(
            """
            DELETE FROM "tokens"
            WHERE ("revoked_at" IS NOT NULL AND "revoked_at" < NOW() - INTERVAL '7 days')
               OR ("revoked_at" IS NULL AND "expires_at" < NOW())
        """.trimIndent()
        )
            .execute()
            .mapEmpty()
    }

    fun deleteObsoleteUserDevices(): Future<Void> {
        return pool.preparedQuery(
            """
                DELETE FROM "user_devices" AS d
                WHERE NOT EXISTS (
                    SELECT 1 FROM "tokens" AS t WHERE t.device_id = d.id
                )
        """.trimIndent()
        )
            .execute()
            .mapEmpty()
    }

    /**
     * Verifies the current password, updates it with the hashed new password,
     * and invalidates other sessions by deleting their tokens and associated devices.
     */
    fun changePassword(userId: UUID, currentPassword: String, newPassword: String, deviceId: UUID) : Future<Void> {
        return pool.preparedQuery("""
            SELECT password FROM "users" WHERE id = $1 AND "login_type" = $2
        """.trimIndent())
            .execute(Tuple.of(userId, LoginType.NORMAL.toString().lowercase()))
            .compose { rows ->
                if(!rows.any()) {
                    // TODO: Use domain specific exception
                    throw SecurityException()
                }
                verifyPassword(currentPassword, rows.first().getString("password"))
                    .compose {
                        hashPassword(newPassword)
                            .compose { hashedPassword ->
                                pool.preparedQuery("""
                                        WITH updated_user AS (
                                            UPDATE users
                                            SET password = $1
                                            WHERE id = $2
                                            RETURNING id
                                        ),
                                        deleted_tokens AS (
                                            DELETE FROM tokens
                                            WHERE user_id = $2
                                              AND device_id <> $3
                                              AND user_id IN (SELECT id FROM updated_user)
                                            RETURNING id, device_id
                                        ),
                                        deleted_devices AS (
                                            DELETE FROM user_devices
                                            WHERE user_id = $2
                                              AND id IN (SELECT device_id FROM deleted_tokens)
                                            RETURNING id
                                        )
                                        SELECT id FROM deleted_tokens;
                                """.trimIndent())
                                    .execute(Tuple.of(hashedPassword, userId, deviceId))
                                    .map { rows ->
                                        rows.map { row ->
                                            revokedTokens[row.getUUID("id")] = System.currentTimeMillis() + 15 * 60 * 1000
                                        }
                                    }
                            }
                     }
            }.mapEmpty()
    }
}