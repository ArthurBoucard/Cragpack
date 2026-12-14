package app.cragpack.data

/** Whether this phone is on Wi-Fi or another network that isn't metered (what Wi-Fi only waits for). */
internal expect fun onUnmeteredNetwork(): Boolean

/**
 * Has the platform run [AppGraph.runTransfers] once the network allows: any connection, or an unmetered one with
 * [wifiOnly]. [delayMs] > 0 is an upload's backoff. [restart] when Wi-Fi only changed: a run waiting under the
 * old rule starts over under the new one.
 * Android: WorkManager, which runs it with the app closed. iOS: while the app is open only.
 */
internal expect fun scheduleTransfers(graph: AppGraph, wifiOnly: Boolean, delayMs: Long = 0, restart: Boolean = false)
