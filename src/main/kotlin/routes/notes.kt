package com.amqhi.routes

import com.amqhi.common.success
import com.amqhi.common.withAuth
import com.amqhi.models.ItemAttributes
import com.amqhi.models.ItemType
import com.amqhi.models.SyncEventType
import com.amqhi.services.AuthService
import com.amqhi.services.NotesService
import com.amqhi.services.SyncEventsService
import io.netty.handler.codec.http.HttpResponseStatus
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router
import java.util.UUID

fun Router.mountNotesRouter(authService: AuthService, notesService: NotesService, syncEventsService: SyncEventsService) {
    post("/notes").handler { context ->
        context.withAuth(authService) { user ->
            val json = context.body().asJsonObject()
            notesService.createNote(
                userId = user.id,
                itemAttributes = ItemAttributes.from(json),
                title = json.getValue("title") as? String,
                subtitle = json.getValue("subtitle") as? String,
                content = json.getJsonObject("content"),
                style = json.getValue("style") as? JsonObject,
            ).onSuccess { note ->
                syncEventsService.saveEvent(
                    itemId = note.id,
                    eventType = SyncEventType.CREATE,
                    bitMask = user.deviceBitMask,
                    userId = user.id,
                    itemType = ItemType.NOTE,
                ).onComplete {
                    context.response().putHeader("content-type", "application/json").setStatusCode(HttpResponseStatus.CREATED.code()).end(note.toJson()
                        .toString()
                    )
                }
            }
                .onFailure {
                    // TODO: Implement onFailure block for POST /notes
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }

    patch("/notes/:id").handler { context ->
        context.withAuth(authService) { user ->
            val json = context.body().asJsonObject()
            val itemId = UUID.fromString(context.pathParam("id"))
            notesService.updateNote(
                id = itemId,
                userId = user.id,
                itemAttributes = ItemAttributes.from(json),
                title = json.getValue("title") as? String,
                subtitle = json.getValue("subtitle") as? String,
                content = json.getValue("content") as? JsonObject,
                style = json.getValue("style") as? JsonObject,
            ).onSuccess {
                syncEventsService.saveEvent(
                    itemId = itemId,
                    eventType = SyncEventType.UPDATE,
                    bitMask = user.deviceBitMask,
                    userId = user.id,
                    itemType = ItemType.NOTE,
                ).onComplete {
                    context.success()
                }
            }
                .onFailure {
                    // TODO: Implement onFailure block for PATCH /notes/:id
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }
}
