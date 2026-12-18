package app.orchard.tv.lite

import android.util.Log

/** Lightweight diagnostics for the shared full-app sources used by Lite. */
object DiagLog {
    fun i(message: String) = Log.i("HLineLite", message)
    fun w(message: String, error: Throwable? = null) {
        if (error == null) Log.w("HLineLite", message) else Log.w("HLineLite", message, error)
    }
    fun e(message: String, error: Throwable? = null) {
        if (error == null) Log.e("HLineLite", message) else Log.e("HLineLite", message, error)
    }
}
