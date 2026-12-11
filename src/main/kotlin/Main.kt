package com.amqhi

import com.amqhi.common.LogConfig
import com.amqhi.common.DatabaseProvider
import com.amqhi.routes.mountAlbumsRouter
import com.amqhi.routes.mountAliasesRouter
import com.amqhi.routes.mountArtistsRouter
import com.amqhi.routes.mountAuthRouter
import com.amqhi.routes.mountFilesRouter
import com.amqhi.routes.mountFoldersRouter
import com.amqhi.routes.mountItemsRouter
import com.amqhi.routes.mountNotesRouter
import com.amqhi.routes.mountPreferencesRouter
import com.amqhi.routes.mountSongsRouter
import com.amqhi.routes.mountSyncRouter
import com.amqhi.routes.mountThemesRouter
import com.amqhi.routes.mountUsersRouter
import com.amqhi.services.*
import io.vertx.core.AbstractVerticle
import io.vertx.core.Future
import io.vertx.core.Vertx
import io.vertx.core.VertxOptions
import io.vertx.core.internal.logging.Logger
import io.vertx.core.internal.logging.LoggerFactory
import io.vertx.core.json.JsonObject
import io.vertx.ext.web.Router
import io.vertx.ext.web.handler.BodyHandler
import io.vertx.pgclient.PgConnectOptions
import io.vertx.sqlclient.PoolOptions

const val VERSION = "0.1.0-alpha.20261031"
val logger: Logger? = LoggerFactory.getLogger(App::class.java)

class App : AbstractVerticle() {

    override fun start() {
        val pgConnectOptions: PgConnectOptions = PgConnectOptions()
            .setPort(System.getenv("DB_PORT").toInt())
            .setHost(System.getenv("DB_HOST"))
            .setDatabase(System.getenv("DB_NAME"))
            .setUser(System.getenv("DB_USER"))
            .setPassword(System.getenv("DB_PASSWORD"))

        val pgPoolOptions: PoolOptions = PoolOptions().setMaxSize(5)
        val databaseProvider = DatabaseProvider(vertx = vertx, connectOptions = pgConnectOptions, poolOptions = pgPoolOptions)
        val webClientService = WebClientService(vertx)
        val storageWorkerPool = vertx.createSharedWorkerExecutor("storage-worker-pool", System.getenv("STORAGE_WORKER_POOL_SIZE")?.toInt() ?: 20)
        val ffmpegWorkerPool = vertx.createSharedWorkerExecutor(
            "ffmpeg-worker-pool",
            System.getenv("FFMPEG_WORKER_POOL_SIZE")?.toInt() ?: Runtime.getRuntime().availableProcessors()
        )
        val passwordWorkerPool = vertx.createSharedWorkerExecutor(
            "password-worker-pool",
            System.getenv("PASSWORD_WORKER_POOL_SIZE")?.toInt() ?: 3
        )

        val albumsService = AlbumsService(databaseProvider.pool)
        val artistsService = ArtistsService(databaseProvider.pool)
        val authService = AuthService(vertx, databaseProvider.pool, webClientService, passwordWorkerPool)
        val syncEventsService = SyncEventsService(databaseProvider.pool)

        val storageService = StorageService(
            workerExecutor = storageWorkerPool
        )
        val fileProcessingService = FileProcessingService(
            fileSystem = vertx.fileSystem(),
            workerExecutor = ffmpegWorkerPool
        )

        val itemsService = ItemsService(
            databaseProvider.pool,
            storageService,
            fileProcessingService
        )

        val router = Router.router(vertx)

        router.route().handler(BodyHandler.create())
        router.route("/version").handler { context ->
            context.response().setStatusCode(200).putHeader("Content-Type", "text/plain").end(VERSION)
        }
        router.route("/health").handler { context ->
            Future.all(
                storageService.isHealthy().recover { Future.succeededFuture(false) },
                databaseProvider.isHealthy().recover { Future.succeededFuture(false) }
            ).onComplete { result ->
                val isStorageHealthy = result.result().resultAt<Boolean>(0)
                val isDbHealthy = result.result().resultAt<Boolean>(1)

                val status = when {
                    isStorageHealthy && isDbHealthy -> "healthy"
                    isStorageHealthy || isDbHealthy -> "degraded"
                    else -> "unhealthy"
                }

                val services = JsonObject()
                    .put(
                        "database",
                        JsonObject()
                            .put("status", if (isDbHealthy) "healthy" else "unhealthy")
                            .apply {
                                if (!isDbHealthy) put("reason", "connection_failed")
                            }
                    )
                    .put(
                        "storage",
                        JsonObject()
                            .put("status", if (isStorageHealthy) "healthy" else "unhealthy")
                            .apply {
                                if (!isStorageHealthy) put("reason", "connection_failed")
                            }
                    )

                context.response()
                    .setStatusCode(if (status == "healthy") 200 else 503)
                    .putHeader("Content-Type", "application/json")
                    .end(
                        JsonObject()
                            .put("status", status)
                            .put("services", services)
                            .toString()
                    )
            }
        }
        router.mountAlbumsRouter(
            authService,
            syncEventsService,
            albumsService
        )
        router.mountAliasesRouter(
            authService,
            syncEventsService,
            AliasesService(databaseProvider.pool)
        )
        router.mountArtistsRouter(
            authService,
            syncEventsService,
            artistsService
        )
        router.mountAuthRouter(
            authService
        )
        router.mountItemsRouter(
            authService,
            syncEventsService,
            itemsService
        )
        router.mountFilesRouter(
                authService,
            syncEventsService,
                FilesService(
                    databaseProvider.pool,
                    storageService
                )
        )
        router.mountFoldersRouter(
            authService,
            FoldersService(
                databaseProvider.pool
            ),
            syncEventsService
        )
        router.mountNotesRouter(
            authService,
            NotesService(
                databaseProvider.pool
            ),
            syncEventsService
        )
        router.mountPreferencesRouter(
            authService,
            syncEventsService,
            PreferencesService(databaseProvider.pool)
        )
        router.mountSongsRouter(
            authService,
            syncEventsService,
            SongsService(databaseProvider.pool)
        )
        router.mountSyncRouter(
            authService,
            SyncEventsService(databaseProvider.pool)
        )
        router.mountThemesRouter(
            authService,
            syncEventsService,
            ThemesService(databaseProvider.pool)
        )
        router.mountUsersRouter(
            authService,
            syncEventsService,
            UsersService(
                databaseProvider.pool
            )
        )

        cleanupObsoleteResources(
            authService = authService,
            itemsService = itemsService
        )
        // 86_400_000 ms = 1 day
        vertx.setPeriodic(86_400_000, {
            cleanupObsoleteResources(
                authService = authService,
                itemsService = itemsService
            )
        })

        vertx.createHttpServer().requestHandler(router).listen(System.getenv("PORT")?.toInt() ?: 8000).onSuccess {
            println("listening on http://localhost:${System.getenv("PORT")?.toInt() ?: 8000}")
        }.onFailure {
            println("failed")
            println(it.message)
        }
    }
}

fun main() {

    LogConfig.setup()

    val vertx = Vertx.vertx(
        VertxOptions()
            .setPreferNativeTransport(true)
            .setEventLoopPoolSize(System.getenv("EVENT_LOOP_POOL_SIZE")?.toInt() ?: Runtime.getRuntime().availableProcessors())
    )

    vertx.deployVerticle(App())
}