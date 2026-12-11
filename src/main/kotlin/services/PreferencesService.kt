package com.amqhi.services

import com.amqhi.models.AppType
import com.amqhi.models.Preference
import io.vertx.core.Future
import io.vertx.core.json.JsonObject
import io.vertx.sqlclient.Pool
import io.vertx.sqlclient.Tuple
import java.util.UUID

class PreferencesService(private val pool: Pool) {

    fun getPreference(userId: UUID, appType: AppType) : Future<Preference>{
        return pool.preparedQuery("""
            SELECT * FROM preferences WHERE user_id = $1 AND app_type = $2;
        """.trimIndent())
            .execute(Tuple.of(userId, appType.toString().lowercase()))
            .map {
                if(!it.any()) {
                    // TODO: use domain specific exception
                    throw Exception()
                }

                Preference.from(it.first())
            }
    }

    fun savePreference(userId: UUID, appType: AppType, data: JsonObject) : Future<Void> {
        return pool.preparedQuery("""
            INSERT INTO preferences (user_id, app_type, data)
            VALUES ($1, $2, $3)
            RETURNING *
        """.trimIndent())
            .execute(Tuple.of(userId, appType.toString().lowercase(), data))
            .mapEmpty()
    }

}