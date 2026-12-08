package com.amqhi.routes

import com.amqhi.common.success
import com.amqhi.common.withAuth
import com.amqhi.models.ItemAttributes
import com.amqhi.models.ItemType
import com.amqhi.models.SyncEventType
import com.amqhi.services.ArtistsService
import com.amqhi.services.AuthService
import com.amqhi.services.SyncEventsService
import io.netty.handler.codec.http.HttpResponseStatus
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router
import java.util.UUID

fun Router.mountArtistsRouter(authService: AuthService, syncEventsService: SyncEventsService, artistsService: ArtistsService) {
    // TODO: Pagination for GET /artists
    get("/artists").handler { context ->
        context.withAuth(authService) { user ->
            artistsService.getArtists(user.id)
                .onSuccess { artists ->
                    context.response().setStatusCode(200).end(
                        JsonObject()
                            .put("has_more", false)
                            .put("artists", artists.map { artist -> artist.toJson() })
                            .toString()
                    )
                }
                .onFailure {
                    // TODO: Implement onFailure block for GET /artists
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }

    get("/artists/:id").handler { context ->
        context.withAuth(authService) { user ->
            val itemId = UUID.fromString(context.pathParam("id"))
            artistsService.getArtist(
                id = itemId,
                userId = user.id
            )
                .onSuccess { artist ->
                    context.response().setStatusCode(200).putHeader("Content-Type", "application/json").end(artist.toJson().toString())
                }
                .onFailure {
                    // TODO: Implement onFailure block for GET /artists/:id
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }

    post("/artists").handler { context ->
        context.withAuth(authService) { user ->
            val body = context.body().asJsonObject()
            artistsService.createArtist(
                userId = user.id,
                itemAttributes = ItemAttributes.from(body),
                metadata = body.getJsonObject("metadata")
            ).onSuccess { artist ->
                syncEventsService.saveEvent(
                    itemId = artist.id,
                    eventType = SyncEventType.CREATE,
                    bitMask = user.deviceBitMask,
                    userId = user.id,
                    itemType = ItemType.ARTIST,
                ).onComplete {
                    context.response().putHeader("content-type", "application/json").setStatusCode(HttpResponseStatus.CREATED.code()).end(artist.toJson()
                        .toString()
                    )
                }
            }
                .onFailure {
                    // TODO: Implement onFailure block for POST /artists
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }

    patch("/artists/:id").handler { context ->
        context.withAuth(authService) { user ->
            val body = context.body().asJsonObject()
            val itemId = UUID.fromString(context.pathParam("id"))
            artistsService.updateArtist(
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
                    itemType = ItemType.ARTIST,
                ).onComplete {
                    context.success()
                }
            }
                .onFailure {
                    // TODO: Implement onFailure block for PATCH /artists/:id
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }
}