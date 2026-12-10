package com.amqhi.services

import com.amqhi.models.LoginType
import com.amqhi.models.User
import com.amqhi.utils.getStringOrNull
import com.password4j.Password
import io.vertx.core.Future
import io.vertx.core.WorkerExecutor
import io.vertx.sqlclient.Pool
import io.vertx.sqlclient.Tuple
import java.time.OffsetDateTime
import java.util.UUID

class UsersService(private val pool: Pool, private val workerExecutor: WorkerExecutor) {

    fun createdUser(email: String, name: String, rawPassword: String) : Future<User> {
        return workerExecutor.executeBlocking {
            Password.hash(rawPassword).withArgon2().result
        }.compose { password ->
            pool.preparedQuery("""
             INSERT INTO "users" (email, name, login_type, password)
        VALUES ($1, $2, $3, $4)
        RETURNING id
        """.trimIndent())
                .execute(Tuple.of(email, name, LoginType.NORMAL.toString().lowercase(), password))
                .map { rows ->
                    User(
                        id = rows.first().getUUID("id"),
                        email = email,
                        name = name,
                        loginType = LoginType.NORMAL
                    )
                }
        }
    }

    fun getUserById(id: UUID) : Future<User> {
        return pool.preparedQuery("""
            SELECT id, email, name, login_type, created_at, updated_at, birth_date, profile_picture_id FROM "users" WHERE id = $1
        """.trimIndent())
            .execute(Tuple.of(id))
            .map { rows ->
                val row = rows.first()
                User(
                    id = row.getUUID("id"),
                    name = row.getString("name"),
                    email = row.getString("email"),
                    loginType = row.getStringOrNull("login_type")?.let { LoginType.valueOf(it.uppercase()) },
                    createdAt =  row.getOffsetDateTime("created_at"),
                    updatedAt = row.getOffsetDateTime("updated_at"),
                    birthDate = row.getValue("birth_date") as? OffsetDateTime,
                    profilePictureId = row.getValue("profile_picture_id") as? UUID
                )
            }
    }

    fun updateUserProfile(userId: UUID, name: String?, birthDate: OffsetDateTime? = null, profilePictureId: UUID? = null) : Future<Void> {
        // TODO: Allow partial profile updates without explicitly passing existing values.
        // TODO: Update updated_at only when at least one value changes.
        return pool.preparedQuery("""
            UPDATE users SET
            "name" = COALESCE($1, "name"),
            "birth_date" = $2,
            "profile_picture_id" = $3,
            updated_at = NOW()
            WHERE "id" = $4;
        """.trimIndent())
            .execute(Tuple.of(name, birthDate, profilePictureId,userId))
            .mapEmpty()
    }

    fun softDeleteUserById(userId: UUID) : Future<Void> {
        return pool.preparedQuery("""
            UPDATE "users" SET deleted_at = NOW() WHERE id = $1
        """.trimIndent())
            .execute(Tuple.of(userId))
            .mapEmpty()
    }

}
