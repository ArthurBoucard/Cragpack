package app.cragpack.data

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import app.cragpack.data.db.CragpackDb

/** The application context, for the platform pieces that need one (video compression, transfers). Set before anything runs. */
internal lateinit var appContext: Context
    private set

private var graph: AppGraph? = null

/** The one graph of this process, made on first call: by the app, or by the transfer worker when it starts the process. */
@Synchronized
fun createAppGraph(context: Context): AppGraph = graph ?: run {
    appContext = context.applicationContext
    AppGraph(AndroidSqliteDriver(CragpackDb.Schema, context, "cragpack.db")).also { graph = it; it.startSync() }
}
