package com.amqhi.routes

import com.amqhi.common.success
import com.amqhi.common.withAuth
import com.amqhi.models.ItemAttributes
import com.amqhi.models.ItemType
import com.amqhi.models.SyncEventType
import com.amqhi.services.AlbumsService
import com.amqhi.services.AuthService
import com.amqhi.services.SyncEventsService
import io.netty.handler.codec.http.HttpResponseStatus
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router
import java.util.UUID

fun Router.mountAlbumsRouter(
    authService: AuthService,
    syncEventsService: SyncEventsService,
    albumsService: AlbumsService
) {

    // TODO: Pagination for GET /albums
    get("/albums").handler { context ->
        context.withAuth(authService) { user ->
            albumsService.getAlbums(user.id)
                .onSuccess { albums ->
                    context.response().setStatusCode(200).end(
                        JsonObject()
                            .put("has_more", false)
                            .put("albums", albums.map { album -> album.toJson() })
                            .toString()
                    )
                }
                .onFailure {
                    // TODO: Implement onFailure block for GET /albums
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }

    get("/albums/:id").handler { context ->
        context.withAuth(authService) { user ->
            val itemId = UUID.fromString(context.pathParam("id"))
            albumsService.getAlbum(
                id = itemId,
                userId = user.id
            )
                .onSuccess { album ->
                    context.response().setStatusCode(200).putHeader("Content-Type", "application/json").end(album.toJson().toString())
                }
                .onFailure {
                    // TODO: Implement onFailure block for GET /albums/:id
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }

    post("/albums").handler { context ->
        context.withAuth(authService) { user ->
            val body = context.body().asJsonObject()
            albumsService.createAlbum(
                userId = user.id,
                itemAttributes = ItemAttributes.from(body),
                metadata = body.getJsonObject("metadata")
            ).onSuccess { album ->
                syncEventsService.saveEvent(
                    itemId = album.id,
                    eventType = SyncEventType.CREATE,
                    bitMask = user.deviceBitMask,
                    userId = user.id,
                    itemType = ItemType.ALBUM,
                ).onComplete {
                    context.response().putHeader("content-type", "application/json").setStatusCode(HttpResponseStatus.CREATED.code()).end(album.toJson()
                        .toString()
                    )
                }
            }
                .onFailure {
                    // TODO: Implement onFailure block for POST /albums
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }

    patch("/albums/:id").handler { context ->
        context.withAuth(authService) { user ->
            val body = context.body().asJsonObject()
            val itemId = UUID.fromString(context.pathParam("id"))
            albumsService.updateAlbum(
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
                    itemType = ItemType.ALBUM,
                ).onComplete {
                    context.success()
                }
            }
                .onFailure {
                    // TODO: Implement onFailure block for PATCH /albums/:id
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }
}