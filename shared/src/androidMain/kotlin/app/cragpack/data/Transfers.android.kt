package app.cragpack.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

internal actual fun onUnmeteredNetwork(): Boolean {
    val connectivity = appContext.getSystemService(ConnectivityManager::class.java)
    val network = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
    return network.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
}

/**
 * One unique chain: a new request runs after the current one (APPEND), so nothing added mid-run is missed.
 * ponytail: WorkManager gives a run about 10 minutes; a big queue on a slow line finishes in the next run.
 */
internal actual fun scheduleTransfers(graph: AppGraph, wifiOnly: Boolean, delayMs: Long, restart: Boolean) {
    val request = OneTimeWorkRequestBuilder<TransferWorker>()
        .setConstraints(Constraints.Builder().setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
        .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
        .build()
    val work = WorkManager.getInstance(appContext)
    if (delayMs > 0) work.enqueueUniqueWork("media-retry", ExistingWorkPolicy.REPLACE, request)
    else work.enqueueUniqueWork("media", if (restart) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE, request)
}

/** Runs with the app closed too; the process may have been started just for it, so it builds the graph if needed. */
class TransferWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        createAppGraph(applicationContext).runTransfers()
        return Result.success()
    }
}
