package com.amqhi.models

import io.vertx.core.json.JsonObject
import io.vertx.sqlclient.Row
import java.util.UUID

data class Preference(
    val userId: UUID,
    val appType: AppType,
    val data: JsonObject
) {
    fun toJson(): JsonObject {
        return JsonObject()
            .put("user_id", userId.toString())
            .put("app_type", appType.toString().lowercase())
            .put("data", data)
    }

    companion object {
        fun from(row: Row): Preference {
            return Preference(
                userId = row.getUUID("user_id"),
                appType = AppType.valueOf(row.getString("app_type").uppercase()),
                data = row.getJsonObject("data")
            )
        }
    }
}