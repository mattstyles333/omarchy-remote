package dev.mattstyles333.omarchyremote

import android.os.Handler
import android.os.Looper

/** Contract between the Kotlin shell and the Blood UI (`blood/phone`). */
object Bridge {
    const val SLICE_CONN = 10
    const val SLICE_STATE = 11
    const val SLICE_CLIPBOARD = 12
    const val SLICE_PREFS = 13
    const val SLICE_MULTI = 20

    private val main = Handler(Looper.getMainLooper())

    @Volatile
    internal var loaded: Boolean = false

    internal var activity: MainActivity? = null

    /**
     * Blood calls this from its own thread with one UTF-8 JSON object: `{"do": ...}`.
     * Dispatched onto the main thread for `MainActivity`.
     */
    @JvmStatic
    fun command(bytes: ByteArray) {
        val copy = bytes.copyOf()
        main.post { activity?.onCommand(copy) }
    }

    /**
     * Returns the packed trackpad rect from `libremote.so`:
     * `(x16 << 48) | (y16 << 32) | (w16 << 16) | h16` in sixteenths of a dp,
     * or `0L` when the trackpad is not visible or the library is not loaded.
     */
    @JvmStatic
    external fun padRect(): Long

    fun safePadRect(): Long {
        if (!loaded) return 0L
        return try {
            padRect()
        } catch (_: UnsatisfiedLinkError) {
            0L
        }
    }
}
