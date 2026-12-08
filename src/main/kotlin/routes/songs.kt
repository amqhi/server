package com.amqhi.routes

import com.amqhi.common.success
import com.amqhi.common.withAuth
import com.amqhi.models.ItemAttributes
import com.amqhi.models.ItemType
import com.amqhi.models.SyncEventType
import com.amqhi.services.SongsService
import com.amqhi.services.AuthService
import com.amqhi.services.SyncEventsService
import io.netty.handler.codec.http.HttpResponseStatus
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router
import java.util.UUID

fun Router.mountSongsRouter(
    authService: AuthService,
    syncEventsService: SyncEventsService,
    songsService: SongsService
) {

    // TODO: Pagination for GET /songs
    get("/songs").handler { context ->
        context.withAuth(authService) { user ->
            songsService.getSongs(user.id)
                .onSuccess { songs ->
                    context.response().setStatusCode(200).end(
                        JsonObject()
                            .put("has_more", false)
                            .put("songs", songs.map { song -> song.toJson() })
                            .toString()
                    )
                }
                .onFailure {
                    // TODO: Implement onFailure block for GET /songs
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }

    get("/songs/:id").handler { context ->
        context.withAuth(authService) { user ->
            val itemId = UUID.fromString(context.pathParam("id"))
            songsService.getSong(
                id = itemId,
                userId = user.id
            )
                .onSuccess { song ->
                    context.response().setStatusCode(200).putHeader("Content-Type", "application/json").end(song.toJson().toString())
                }
                .onFailure {
                    // TODO: Implement onFailure block for GET /songs/:id
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }

    post("/songs").handler { context ->
        context.withAuth(authService) { user ->
            val body = context.body().asJsonObject()
            songsService.createSong(
                userId = user.id,
                itemAttributes = ItemAttributes.from(body),
                metadata = body.getJsonObject("metadata")
            ).onSuccess { song ->
                syncEventsService.saveEvent(
                    itemId = song.id,
                    eventType = SyncEventType.CREATE,
                    bitMask = user.deviceBitMask,
                    userId = user.id,
                    itemType = ItemType.SONG,
                ).onComplete {
                    context.response().putHeader("content-type", "application/json").setStatusCode(HttpResponseStatus.CREATED.code()).end(song.toJson()
                        .toString()
                    )
                }
            }
                .onFailure {
                    // TODO: Implement onFailure block for POST /songs
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }

    patch("/songs/:id").handler { context ->
        context.withAuth(authService) { user ->
            val body = context.body().asJsonObject()
            val itemId = UUID.fromString(context.pathParam("id"))
            songsService.updateSong(
                id = itemId,
                userId = user.id,
                itemAttributes = ItemAttributes.from(body),
                metadata = body.getJsonObject("metadata")
            ).onSuccess {
                syncEventsService.saveEvent(
                    itemId = itemId,
                    eventType = SyncEventType.UPDATE,
                    bitMask = user.deviceBitMask,
                    userId = user.id,
                    itemType = ItemType.SONG,
                ).onComplete {
                    context.success()
                }
            }
                .onFailure {
                    // TODO: Implement onFailure block for PATCH /songs/:id
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }
}