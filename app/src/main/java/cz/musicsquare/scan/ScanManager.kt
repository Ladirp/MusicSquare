package cz.musicsquare.scan

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Stav skenování pro UI. */
sealed interface ScanState {
    data object Idle : ScanState
    data object Scanning : ScanState
    data class Analyzing(val done: Int, val total: Int) : ScanState
    data object Finishing : ScanState
    data object Failed : ScanState
}

class ScanManager(context: Context) {
    private val workManager = WorkManager.getInstance(context)

    fun startScan(force: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<LibraryScanWorker>().build()
        workManager.enqueueUniqueWork(
            LibraryScanWorker.UNIQUE_NAME,
            if (force) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request,
        )
    }

    val state: Flow<ScanState> =
        workManager.getWorkInfosForUniqueWorkFlow(LibraryScanWorker.UNIQUE_NAME).map { infos ->
            val info = infos.firstOrNull { !it.state.isFinished } ?: infos.lastOrNull()
            when (info?.state) {
                WorkInfo.State.RUNNING -> {
                    val p = info.progress
                    when (p.getInt(LibraryScanWorker.KEY_PHASE, LibraryScanWorker.PHASE_SCANNING)) {
                        LibraryScanWorker.PHASE_ANALYZING -> ScanState.Analyzing(
                            p.getInt(LibraryScanWorker.KEY_DONE, 0),
                            p.getInt(LibraryScanWorker.KEY_TOTAL, 0),
                        )
                        LibraryScanWorker.PHASE_FINISHING -> ScanState.Finishing
                        else -> ScanState.Scanning
                    }
                }
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> ScanState.Scanning
                WorkInfo.State.FAILED -> ScanState.Failed
                else -> ScanState.Idle
            }
        }
}
