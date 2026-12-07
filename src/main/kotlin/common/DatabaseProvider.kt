package com.amqhi.common

import io.vertx.core.Future
import io.vertx.core.Vertx
import io.vertx.pgclient.PgBuilder
import io.vertx.pgclient.PgConnectOptions
import io.vertx.sqlclient.Pool
import io.vertx.sqlclient.PoolOptions
import java.util.concurrent.TimeUnit

class DatabaseProvider(vertx: Vertx, connectOptions: PgConnectOptions, poolOptions: PoolOptions) {

    val pool: Pool = PgBuilder
        .pool()
        .with(poolOptions)
        .connectingTo(connectOptions)
        .using(vertx)
        .build()

    fun isHealthy(): Future<Boolean> {
        return pool.query("SELECT 1")
            .execute()
            .timeout(2_000, TimeUnit.MILLISECONDS)
            .map { true }
            .otherwise { false }
    }
}