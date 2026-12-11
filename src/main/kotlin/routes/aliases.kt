package com.amqhi.routes

import com.amqhi.common.success
import com.amqhi.common.withAuth
import com.amqhi.models.ItemAttributes
import com.amqhi.models.ItemType
import com.amqhi.models.SyncEventType
import com.amqhi.services.AliasesService
import com.amqhi.services.AuthService
import com.amqhi.services.SyncEventsService
import io.netty.handler.codec.http.HttpResponseStatus
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router
import java.util.UUID

fun Router.mountAliasesRouter(
    authService: AuthService,
    syncEventsService: SyncEventsService,
    aliasesService: AliasesService
) {

    // TODO: Pagination for GET /aliases
    get("/aliases").handler { context ->
        context.withAuth(authService) { user ->
            aliasesService.getAliases(user.id)
                .onSuccess { aliases ->
                    context.response().setStatusCode(200).end(
                        JsonObject()
                            .put("has_more", false)
                            .put("aliases", aliases.map { alias -> alias.toJson() })
                            .toString()
                    )
                }
                .onFailure {
                    // TODO: Implement onFailure block for GET /aliases
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }

    get("/aliases/:id").handler { context ->
        context.withAuth(authService) { user ->
            val itemId = UUID.fromString(context.pathParam("id"))
            aliasesService.getAlias(
                id = itemId,
                userId = user.id
            )
                .onSuccess { alias ->
                    context.response().setStatusCode(200).putHeader("Content-Type", "application/json").end(alias.toJson().toString())
                }
                .onFailure {
                    // TODO: Implement onFailure block for GET /aliases/:id
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }

    post("/aliases").handler { context ->
        context.withAuth(authService) { user ->
            val body = context.body().asJsonObject()
            aliasesService.createAlias(
                userId = user.id,
                itemAttributes = ItemAttributes.from(body),
                targetId = body.getString("target_id").let { UUID.fromString(it) },
            ).onSuccess { alias ->
                syncEventsService.saveEvent(
                    itemId = alias.id,
                    eventType = SyncEventType.CREATE,
                    deviceId = user.deviceId,
                    userId = user.id,
                    itemType = ItemType.ALIAS,
                ).onComplete {
                    context.response().putHeader("content-type", "application/json").setStatusCode(HttpResponseStatus.CREATED.code()).end(alias.toJson()
                        .toString()
                    )
                }
            }
                .onFailure {
                    // TODO: Implement onFailure block for POST /aliases
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }

    patch("/aliases/:id").handler { context ->
        context.withAuth(authService) { user ->
            val body = context.body().asJsonObject()
            val itemId = UUID.fromString(context.pathParam("id"))
            aliasesService.updateAlias(
                id = itemId,
                userId = user.id,
                itemAttributes = ItemAttributes.from(body),
                targetId = body.getString("target_id").let { UUID.fromString(it) },
            ).onSuccess {
                syncEventsService.saveEvent(
                    itemId = itemId,
                    eventType = SyncEventType.UPDATE,
                    deviceId = user.deviceId,
                    userId = user.id,
                    itemType = ItemType.ALIAS,
                ).onComplete {
                    context.success()
                }
            }
                .onFailure {
                    // TODO: Implement onFailure block for PATCH /aliases/:id
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }
}