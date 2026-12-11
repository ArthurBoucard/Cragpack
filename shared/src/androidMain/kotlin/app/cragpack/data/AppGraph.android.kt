package app.cragpack.data

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import app.cragpack.data.db.CragpackDb

/** The application context, for the platform pieces that need one (video compression). Set before anything runs. */
internal lateinit var appContext: Context
    private set

fun createAppGraph(context: Context): AppGraph {
    appContext = context.applicationContext
    return AppGraph(AndroidSqliteDriver(CragpackDb.Schema, context, "cragpack.db")).also { it.startSync() }
}
