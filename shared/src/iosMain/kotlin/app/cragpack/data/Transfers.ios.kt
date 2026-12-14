package app.cragpack.data

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import platform.Network.nw_path_get_status
import platform.Network.nw_path_is_expensive
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_status_satisfied
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.dispatch_get_global_queue

/*
 * iOS runs transfers while the app is open, one run at a time; a request made during a run gives one more run after it.
 * ponytail: nothing moves with the app closed; a background URLSession (tech spec §4) needs native code tried on an iPhone.
 */
private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
private val runs = Channel<AppGraph>(Channel.CONFLATED).also { ch -> scope.launch { for (g in ch) g.runTransfers() } }
private var lastGraph: AppGraph? = null
private var unmetered = false

@OptIn(ExperimentalForeignApi::class)
private val monitor by lazy {
    nw_path_monitor_create().also { m ->
        nw_path_monitor_set_update_handler(m) { path ->
            val was = unmetered
            unmetered = nw_path_get_status(path) == nw_path_status_satisfied && !nw_path_is_expensive(path)
            if (unmetered && !was) lastGraph?.let { runs.trySend(it) } // Wi-Fi came back: what waited for it goes now
        }
        nw_path_monitor_set_queue(m, dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u))
        nw_path_monitor_start(m)
    }
}

internal actual fun onUnmeteredNetwork(): Boolean {
    monitor
    return unmetered
}

internal actual fun scheduleTransfers(graph: AppGraph, wifiOnly: Boolean, delayMs: Long, restart: Boolean) {
    lastGraph = graph
    monitor
    if (delayMs > 0) scope.launch { delay(delayMs); runs.trySend(graph) } else runs.trySend(graph)
}
