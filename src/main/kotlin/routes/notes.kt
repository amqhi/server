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

    // TODO: Pagination for GET /notes
    get("/notes").handler { context ->
        context.withAuth(authService) { user ->
            notesService.getNotes(user.id)
                .onSuccess { notes ->
                    context.response().setStatusCode(200).end(
                        JsonObject()
                            .put("has_more", false)
                            .put("notes", notes.map { note -> note.toJson() })
                            .toString()
                    )
                }
                .onFailure {
                    // TODO: Implement onFailure block for GET /notes
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }

    get("/notes/:id").handler { context ->
        context.withAuth(authService) { user ->
            val itemId = UUID.fromString(context.pathParam("id"))
            notesService.getNote(
                id = itemId,
                userId = user.id
            )
                .onSuccess { note ->
                    context.response().setStatusCode(200).putHeader("Content-Type", "application/json").end(note.toJson().toString())
                }
                .onFailure {
                    // TODO: Implement onFailure block for GET /notes/:id
                    context.response().putHeader("content-type", "text/plain")
                        .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                }
        }
    }

    post("/notes").handler { context ->
        context.withAuth(authService) { user ->
            val json = context.body().asJsonObject()
            // TODO: Validate required fields and return a failure if any are missing.
            notesService.createNote(
                userId = user.id,
                itemAttributes = ItemAttributes.from(json),
                title = json.getString("title"),
                preview = json.getString("preview"),
                thumbnailId = json.getValue("thumbnail_id") as? UUID,
                content = json.getJsonObject("content"),
                style = json.getValue("style") as? JsonObject,
            ).onSuccess { note ->
                syncEventsService.saveEvent(
                    itemId = note.id,
                    eventType = SyncEventType.CREATE,
                    deviceId = user.deviceId,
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
                preview = json.getValue("preview") as? String,
                thumbnailId = json.getValue("thumbnail_id") as? UUID,
                content = json.getValue("content") as? JsonObject,
                style = json.getValue("style") as? JsonObject,
            ).onSuccess {
                syncEventsService.saveEvent(
                    itemId = itemId,
                    eventType = SyncEventType.UPDATE,
                    deviceId = user.deviceId,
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
