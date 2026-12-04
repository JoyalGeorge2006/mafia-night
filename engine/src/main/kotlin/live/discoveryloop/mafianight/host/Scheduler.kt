package live.discoveryloop.mafianight.host

import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

interface Cancellable { fun cancel() }

interface Scheduler {
    fun now(): Long
    fun schedule(delayMs: Long, block: () -> Unit): Cancellable
}

class RealScheduler : Scheduler {
    private val ex = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "mafia-timer").also { it.isDaemon = true } }
    override fun now() = System.currentTimeMillis()
    override fun schedule(delayMs: Long, block: () -> Unit): Cancellable {
        val f: ScheduledFuture<*> = ex.schedule({ try { block() } catch (_: Throwable) {} }, delayMs, TimeUnit.MILLISECONDS)
        return object : Cancellable { override fun cancel() { f.cancel(false) } }
    }
    fun shutdown() = ex.shutdownNow()
}
