package com.amqhi.routes

import com.amqhi.common.success
import com.amqhi.common.withAuth
import com.amqhi.models.ItemType
import com.amqhi.models.SyncEventType
import com.amqhi.services.AuthService
import com.amqhi.services.SyncEventsService
import com.amqhi.services.UsersService
import io.netty.handler.codec.http.HttpResponseStatus
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router
import java.time.OffsetDateTime
import java.util.UUID

fun Router.mountUsersRouter(authService: AuthService, syncEventsService: SyncEventsService, usersService: UsersService) {
    post("/users").handler { context ->
        val body = context.body().asJsonObject()
        val email = body.getString("email")
        val name = body.getString("name")
        val rawPassword = body.getString("password")
        authService.hashPassword(rawPassword).compose { hashedPassword ->
            usersService.createdUser(
                email = email,
                name = name,
                hashedPassword = hashedPassword
            )
        }.onSuccess {
            context.success()
        }.onFailure { throwable ->
            throwable.printStackTrace()
            // TODO: Implement onFailure block for POST /users
            context.response().putHeader("content-type", "text/plain")
                .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
        }
    }

    get("/users/me").handler { context ->
        context.withAuth(authService) { authenticatedUser ->
            usersService.getUserById(authenticatedUser.id)
                .onSuccess { user ->
                    context.response().setStatusCode(HttpResponseStatus.OK.code()).end(JsonObject()
                        .put("id", user.id.toString())
                        .put("email", user.email)
                        .put("name", user.name)
                        .put("login_type", user.loginType?.toString()?.lowercase())
                        .put("created_at", user.createdAt?.toString())
                        .put("updated_at", user.updatedAt?.toString())
                        .put("birth_date", user.birthDate?.toString())
                        .put("profile_picture_id", user.profilePictureId?.toString())
                        .toString())
                }
            .onFailure { throwable ->
                // TODO: Implement onFailure block for GET /users/me
                context.response().putHeader("content-type", "text/plain")
                    .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
            }
        }
    }

    patch("/users/me").handler { context ->
        context.withAuth(authService) { authenticatedUser ->
            val body = context.body().asJsonObject()
            usersService.updateUserProfile(
                userId = authenticatedUser.id,
                name = body.getValue("name") as? String,
                birthDate = (body.getValue("birth_date") as? String)?.let { OffsetDateTime.parse(it)},
                profilePictureId = (body.getValue("profile_picture_id") as? String)?.let { UUID.fromString(it) }
            ).onSuccess {
                syncEventsService.saveEvent(
                    itemId = authenticatedUser.id,
                    eventType = SyncEventType.UPDATE_PROFILE,
                    deviceId = authenticatedUser.deviceId,
                    userId = authenticatedUser.id,
                    itemType = ItemType.NOTE
                ).onSuccess {
                    context.success()
                }
            }
                .onFailure {
                    // TODO: Implement onFailure block for PATCH /users/me
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }

    patch("/users/me/password").handler { context ->
        context.withAuth(authService) { user ->
            val body = context.body().asJsonObject()
            val currentPassword = body.getString("current_password")
            val newRawPassword = body.getString("new_password")
            authService.changePassword(
                userId = user.id,
                currentPassword = currentPassword,
                newPassword = newRawPassword,
                // Device ID is required to preserve the current session while invalidating others.
                deviceId = user.deviceId
            ).onSuccess {
                context.success()
            }
            .onFailure {
                // TODO: Implement onFailure block for PATCH /users/me/password
                context.response().putHeader("content-type", "text/plain")
                    .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
            }
        }
    }

    delete("/users").handler { context ->
        context.withAuth(authService) { authenticatedUser ->
            usersService.softDeleteUserById(authenticatedUser.id).onSuccess {
                context.response().setStatusCode(HttpResponseStatus.OK.code()).end("success")
            }
                .onFailure { throwable ->
                    throwable.printStackTrace()
                    // TODO: Implement onFailure block for DELETE /users
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }
}