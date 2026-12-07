package com.buzbuz.smartautoclicker.engine.arrows

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import com.buzbuz.smartautoclicker.engine.AndroidExecutor
import com.hien.arrowsgoauto.SharedFrameSolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow

/** Preferences independent of the two existing debugging toggles. */
object ArrowsConfig {
    private const val PREF = "SolveArrowsPreferences"
    private const val KEY = "enabled"
    val changes = MutableStateFlow(false)
    fun enabled(context: Context): Boolean = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(KEY, false)
    fun setEnabled(context: Context, enabled: Boolean) { context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean(KEY, enabled).apply(); changes.value = enabled }
}

/** One instance per existing ScenarioProcessor; no second MediaProjection or worker. */
internal class ArrowsIntegration(private val executor: AndroidExecutor, private val canRun: () -> Boolean) {
    private val solver = SharedFrameSolver()
    private var lastStatus = ""
    private var lastScan = -1000L
    fun reset() { solver.reset(); lastScan = -1000L; lastStatus = "" }
    suspend fun process(bitmap: Bitmap, timestamp: Long, enabled: Boolean, originalMatched: Boolean) {
        if (!enabled) { reset(); return }
        if (!canRun() || originalMatched) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastScan < 120) return
        lastScan = now
        val target = withContext(Dispatchers.Main) { canRun() && executor.isSolveArrowsTarget() }
        if (!canRun()) return
        try {
            val rgb = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(rgb, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            val move = solver.frame(rgb, bitmap.width, bitmap.height, timestamp, now, target, !originalMatched)
            if (move != null) {
                // Same dispatcher and gesture executor as the original app, no concurrent gesture.
                val sent = withContext(Dispatchers.Main) {
                    if (!canRun() || !executor.isSolveArrowsTarget() || SystemClock.elapsedRealtime()-now>1500) false
                    else {
                        val path = Path().apply { moveTo(move.x.toFloat(), move.y.toFloat()) }
                        executor.executeSolveArrowsGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path,0,60)).build())
                    }
                }
                if (!sent) solver.reject("Gesture rejected or cancelled; restart detection")
            }
            if (solver.status() != lastStatus) { lastStatus = solver.status(); Log.i("SolveArrows", lastStatus) }
        } catch (cancel: CancellationException) { throw cancel }
        catch (error: Exception) { solver.reject("Error: " + error.javaClass.simpleName); Log.e("SolveArrows", "Frame processing", error) }
    }
}
