package com.amqhi.routes

import com.amqhi.common.success
import com.amqhi.common.withAuth
import com.amqhi.models.ItemAttributes
import com.amqhi.models.ItemType
import com.amqhi.models.SyncEventType
import com.amqhi.services.ThemesService
import com.amqhi.services.AuthService
import com.amqhi.services.SyncEventsService
import io.netty.handler.codec.http.HttpResponseStatus
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router
import java.util.UUID

fun Router.mountThemesRouter(
    authService: AuthService,
    syncEventsService: SyncEventsService,
    themesService: ThemesService
) {

    // TODO: Pagination for GET /themes
    get("/themes").handler { context ->
        context.withAuth(authService) { user ->
            themesService.getThemes(user.id)
                .onSuccess { themes ->
                    context.response().setStatusCode(200).end(
                        JsonObject()
                            .put("has_more", false)
                            .put("themes", themes.map { theme -> theme.toJson() })
                            .toString()
                    )
                }
                .onFailure {
                    // TODO: Implement onFailure block for GET /themes
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }

    get("/themes/:id").handler { context ->
        context.withAuth(authService) { user ->
            val itemId = UUID.fromString(context.pathParam("id"))
            themesService.getTheme(
                id = itemId,
                userId = user.id
            )
                .onSuccess { theme ->
                    context.response().setStatusCode(200).putHeader("Content-Type", "application/json").end(theme.toJson().toString())
                }
                .onFailure {
                    // TODO: Implement onFailure block for GET /themes/:id
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }

    post("/themes").handler { context ->
        context.withAuth(authService) { user ->
            val body = context.body().asJsonObject()
            themesService.createTheme(
                userId = user.id,
                itemAttributes = ItemAttributes.from(body),
                data = body.getJsonObject("data")
            ).onSuccess { theme ->
                syncEventsService.saveEvent(
                    itemId = theme.id,
                    eventType = SyncEventType.CREATE,
                    bitMask = user.deviceBitMask,
                    userId = user.id,
                    itemType = ItemType.THEME,
                ).onComplete {
                    context.response().putHeader("content-type", "application/json").setStatusCode(HttpResponseStatus.CREATED.code()).end(theme.toJson()
                        .toString()
                    )
                }
            }
                .onFailure {
                    // TODO: Implement onFailure block for POST /themes
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }

    patch("/themes/:id").handler { context ->
        context.withAuth(authService) { user ->
            val body = context.body().asJsonObject()
            println(body)
            val itemId = UUID.fromString(context.pathParam("id"))
            themesService.updateTheme(
                id = itemId,
                userId = user.id,
                itemAttributes = ItemAttributes.from(body),
                data = body.getJsonObject("data")
            ).onSuccess {
                syncEventsService.saveEvent(
                    itemId = itemId,
                    eventType = SyncEventType.UPDATE,
                    bitMask = user.deviceBitMask,
                    userId = user.id,
                    itemType = ItemType.THEME,
                ).onComplete {
                    context.success()
                }
            }
                .onFailure {
                    // TODO: Implement onFailure block for PATCH /themes/:id
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }
}