package com.music.bitchord.ui.screens

import com.music.bitchord.ui.uiText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Speed
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.onboarding.OnboardingState

/** The Advanced category. */
@Composable
internal fun AdvancedSettings(
    search: SettingsSearch,
) {
    val nerdStats by AppSettings.showNerdStats.collectAsStateWithLifecycle()
    val perfMonitor by AppSettings.perfMonitor.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val saveScope = rememberCoroutineScope()
    SearchableSettingsGroup(search, SettingsCategory.ADVANCED, header = "Troubleshooting") {
        // The way back into the first-run flow, for anybody who wants to
        // see it again — a tester, or a listener showing somebody what the
        // app does on the first launch. It forgets the flow has been seen
        // and then asks the activity to raise it: settings cannot show a
        // full-screen flow itself, and the activity is the thing that owns
        // the composition it would sit on.
        val replayContext = LocalContext.current
        val showNerdStatsTitle = stringResource(R.string.show_nerd_stats)
        row(showNerdStatsTitle, "debug", "bitrate", "codec") {
            SettingsRow(
                icon = Icons.Rounded.BarChart,
                title = showNerdStatsTitle,
                subtitle = stringResource(R.string.show_nerd_stats_subtitle),
                trailing = {
                    SettingsSwitch(
                        checked = nerdStats,
                        onCheckedChange = AppSettings::setShowNerdStats,
                    )
                },
                onClick = { AppSettings.setShowNerdStats(!nerdStats) },
            )
        }
        val perfMonitorTitle = stringResource(R.string.perf_monitor)
        row(perfMonitorTitle, "performance", "cpu", "debug", "log") {
            SettingsRow(
                icon = Icons.Rounded.Speed,
                title = perfMonitorTitle,
                subtitle = stringResource(R.string.perf_monitor_help),
                trailing = {
                    SettingsSwitch(
                        checked = perfMonitor,
                        onCheckedChange = AppSettings::setPerfMonitor,
                    )
                },
                onClick = { AppSettings.setPerfMonitor(!perfMonitor) },
            )
        }
        if (perfMonitor) {
            // Collected only while the monitor is on: with it off the reading
            // is a constant zero and the row it feeds is not shown.
            val perfCpu by com.music.bitchord.perf.PerfMonitor.cpuPercent.collectAsStateWithLifecycle()
            row(
                stringResource(R.string.perf_save_log),
                "performance",
                "log",
                "save",
            ) {
                SettingsRow(
                    icon = Icons.Rounded.FileDownload,
                    title = stringResource(R.string.perf_save_log),
                    subtitle = stringResource(
                        R.string.perf_save_log_help,
                        perfCpu.roundToInt(),
                    ),
                    onClick = {
                        // Writing the report is file I/O, so not on the main
                        // thread; the toast with its path waits for it.
                        //
                        // A failed write (a full disk, storage that went away)
                        // is said in the toast rather than thrown out of the
                        // coroutine. Only IOException is caught: anything else
                        // is a bug, and is still thrown.
                        saveScope.launch {
                            val message = try {
                                withContext(Dispatchers.IO) {
                                    com.music.bitchord.perf.PerfMonitor.save(context)
                                }.absolutePath
                            } catch (e: IOException) {
                                context.getString(
                                    R.string.perf_save_log_failed,
                                    e.message ?: context.getString(R.string.unknown_error),
                                )
                            }
                            android.widget.Toast.makeText(
                                context,
                                message,
                                android.widget.Toast.LENGTH_LONG,
                            ).show()
                        }
                    },
                )
            }
        }
        // The report a listener can send when something is wrong: the app's
        // own log, what it cost, and the system's own account of it.
        val systemLogTitle = stringResource(R.string.system_log_title)
        var showSystemLog by remember { mutableStateOf(false) }
        row(systemLogTitle, "log", "diagnostics", "bug", "report", "crash") {
            SettingsRow(
                icon = Icons.Rounded.BugReport,
                title = systemLogTitle,
                subtitle = stringResource(R.string.system_log_subtitle),
                onClick = { showSystemLog = true },
            )
        }
        if (showSystemLog) {
            SystemLogSheet(onDismiss = { showSystemLog = false })
        }
        val replayOnboardingTitle = uiText("Show the introduction again")
        row(replayOnboardingTitle, "debug", "onboarding", "setup", "first run") {
            SettingsRow(
                icon = Icons.Rounded.AutoAwesome,
                title = replayOnboardingTitle,
                subtitle = "Show the first-run flow again",
                onClick = {
                    OnboardingState.reset(replayContext)
                    OnboardingState.requestReplay()
                },
            )
        }
    }
}
