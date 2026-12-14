package com.gituploader.app.util

import com.gituploader.app.data.WorkflowArtifact
import com.gituploader.app.data.WorkflowRun

/** Pure helpers for "build and install" and "what changed since the last good build". */
object BuildWatch {
    /** The run that a just-sent workflow_dispatch created: newest dispatch run of that workflow started after [startedAtMs]. */
    fun pickRun(runs: List<WorkflowRun>, workflowId: Long, startedAtMs: Long, skewMs: Long = 120_000): WorkflowRun? =
        runs.filter { it.workflowId == workflowId && it.event == "workflow_dispatch" && (TimeUtil.epochMillis(it.createdAt) ?: 0L) >= startedAtMs - skewMs }
            .maxByOrNull { it.id }

    /** The APK artifact to install: a non-expired artifact named like an APK, else the first non-expired one. */
    fun pickArtifact(artifacts: List<WorkflowArtifact>): WorkflowArtifact? {
        val ok = artifacts.filter { !it.expired }
        return ok.firstOrNull { it.name.contains("apk", ignoreCase = true) || it.name.contains("signed", ignoreCase = true) } ?: ok.firstOrNull()
    }

    fun isFinished(run: WorkflowRun) = run.status == "completed"

    /** Latest successful run of the same workflow that came before [run]. */
    fun lastGoodBefore(runs: List<WorkflowRun>, run: WorkflowRun): WorkflowRun? =
        runs.filter { it.workflowId == run.workflowId && it.conclusion == "success" && it.runNumber < run.runNumber && !it.headSha.isNullOrEmpty() }
            .maxByOrNull { it.runNumber }
}

/** Looks for credentials that were ADDED by past commits (they stay visible in history even after deletion). */
object HistoryScan {
    data class Finding(val sha: String, val path: String, val kind: String, val preview: String)

    fun scanPatch(sha: String, path: String, patch: String?): List<Finding> {
        if (patch.isNullOrEmpty()) return emptyList()
        val added = patch.lineSequence().filter { it.startsWith("+") && !it.startsWith("+++") }.joinToString("\n") { it.substring(1) }
        return SecretScanner.scan(path, added, maxFindings = 5).map { Finding(sha, path, it.kind, it.preview) }
    }
}
