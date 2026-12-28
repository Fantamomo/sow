package com.fantamomo.sow.server

import com.fantamomo.sow.server.data.Config
import com.fantamomo.sow.server.data.config.ConfigException
import com.fantamomo.sow.server.http.module
import com.fantamomo.sow.server.managers.DatabaseManager
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import kotlinx.coroutines.*
import org.slf4j.LoggerFactory
import kotlin.io.path.Path
import kotlin.system.exitProcess

object App {
    private val logger = LoggerFactory.getLogger(App::class.java)

    val scope = CoroutineScope(Dispatchers.Default + SupervisorJob() + CoroutineExceptionHandler { context, throwable ->
        logger.error("Coroutine exception in $context", throwable)
    })

    private lateinit var server: EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration>

    fun init(args: Array<String>) {
        val report = try {
            val path = System.getProperty("CONFIG_FILE")
                ?.ifBlank { null }
                ?.let { path ->
                    runCatching { Path(path) }
                        .onFailure { logger.warn("Could not parse CONFIG_FILE='$path' to path") }
                        .getOrNull()
                }
                ?: Path("config.yml")

            Config.load(path)
        } catch (e: ConfigException) {
            logger.error("Error loading config: ${e.message}")
            exitProcess(1)
        } catch (e: Exception) {
            logger.error("An unexpected error occurred while loading config", e)
            exitProcess(1)
        }
        if (report.warnings.isNotEmpty()) {
            logger.warn("Config loaded from ${report.source} with warnings:")
            for (warning in report.warnings) {
                logger.warn(warning)
            }
        } else {
            logger.info("Config loaded from ${report.source}")
        }
    }

    suspend fun start(args: Array<String>) {
        val job = scope.launch {
            run(args)
        }
        job.join()
    }

    private suspend fun run(args: Array<String>) = coroutineScope {
        DatabaseManager.init()

        launch(CoroutineName("server")) { startServer() }
    }

    private suspend fun startServer() = coroutineScope {
        server = embeddedServer(
            factory = Netty,
            port = Config.Server.port(),
            host = Config.Server.host(),
            module = Application::module
        )

        server.startSuspend()
    }
}