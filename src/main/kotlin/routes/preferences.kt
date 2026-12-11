package com.amqhi.routes

import com.amqhi.common.notFound
import com.amqhi.common.success
import com.amqhi.common.withAuth
import com.amqhi.models.AppType
import com.amqhi.services.AuthService
import com.amqhi.services.PreferencesService
import com.amqhi.services.SyncEventsService
import io.netty.handler.codec.http.HttpResponseStatus
import io.vertx.ext.web.Router

fun Router.mountPreferencesRouter(authService: AuthService, syncEventsService: SyncEventsService, preferencesService: PreferencesService) {
    get("/preferences/:appType").handler { context ->
        context.withAuth(authService) { user ->
            val appTypeValue = context.pathParam("appType").uppercase()
            if(!AppType.entries.map { it.toString() }.contains(appTypeValue)) {
                context.notFound()
            }
            else {
                preferencesService.getPreference(
                    userId = user.id,
                    appType = AppType.valueOf(appTypeValue),
                ).onSuccess { preference ->
                    context.response().putHeader("content-type", "application/json").setStatusCode(HttpResponseStatus.OK.code()).end(preference.toJson().toString())
                }
                    .onFailure {
                        // TODO: Implement onFailure block for GET /preferences/:appType
                        context.response().putHeader("content-type", "text/plain")
                            .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                    }
            }
        }
    }

    put("/preferences/:appType").handler { context ->
        context.withAuth(authService) { user ->
            val body = context.body().asJsonObject()
            val appTypeValue = context.pathParam("appType").uppercase()
            if(!AppType.entries.map { it.toString() }.contains(appTypeValue)) {
                context.notFound()
            }
            else {
                preferencesService.savePreference(
                    userId = user.id,
                    appType = AppType.valueOf(appTypeValue),
                    data = body
                ).onSuccess {
                    context.success()
                }
                    .onFailure {
                        // TODO: Implement onFailure block for PUT /preferences/:appType
                        context.response().putHeader("content-type", "text/plain")
                            .setStatusCode(HttpResponseStatus.INTERNAL_SERVER_ERROR.code()).end("OMG")
                    }
            }
        }
    }
}