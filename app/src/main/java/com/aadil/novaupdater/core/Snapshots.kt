package com.aadil.novaupdater.core

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File

/** One recorded change: an app moved from one version to another since the last scan. */
data class ChangeRecord(
    val packageName: String,
    val label: String,
    val time: Long,
    val diff: AppDiff,
)

/**
 * Keeps a small analysis snapshot of every installed app. When an app's version changes,
 * the difference is saved to the change history, so you can see what each update changed.
 */
class SnapshotStore(context: Context) {

    private val pm = context.packageManager
    private val dir = File(context.filesDir, "snapshots").apply { mkdirs() }
    private val historyDir = File(context.filesDir, "history").apply { mkdirs() }

    fun load(pkg: String): AppAnalysis? {
        val f = File(dir, "$pkg.txt")
        return if (f.exists()) AppAnalysis.fromLines(f.readLines()) else null
    }

    fun save(a: AppAnalysis) {
        File(dir, "${a.packageName}.txt").writeText(a.toLines().joinToString("\n"))
    }

    /**
     * Compares every installed app with its last snapshot. First run only records snapshots.
     * Returns the new change records found in this pass.
     */
    fun scan(onProgress: (Int, Int) -> Unit = { _, _ -> }): List<ChangeRecord> {
        val pkgs = if (Build.VERSION.SDK_INT >= 33) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0)
        }
        val found = ArrayList<ChangeRecord>()
        pkgs.forEachIndexed { i, pi ->
            onProgress(i, pkgs.size)
            val code = AppScanner.longVersionCode(pi)
            val old = load(pi.packageName)
            if (old != null && old.versionCode == code) return@forEachIndexed
            val now = AppAnalyzer.analyzeInstalled(pm, pi.packageName) ?: return@forEachIndexed
            if (old != null) {
                val d = AppAnalyzer.diff(old, now)
                val label = pi.applicationInfo?.loadLabel(pm)?.toString() ?: pi.packageName
                val rec = ChangeRecord(pi.packageName, label, System.currentTimeMillis(), d)
                record(rec)
                found += rec
            }
            save(now)
        }
        return found
    }

    private fun record(r: ChangeRecord) {
        val f = File(historyDir, "${r.time}_${r.packageName}.txt")
        val lines = buildList {
            add("pkg=${r.packageName}"); add("label=${r.label}"); add("time=${r.time}")
            add("from=${r.diff.from}"); add("to=${r.diff.to}")
            r.diff.sections.forEach { s ->
                s.added.forEach { add("+${s.title}=$it") }
                s.removed.forEach { add("-${s.title}=$it") }
            }
        }
        f.writeText(lines.joinToString("\n"))
    }

    fun history(limit: Int = 200): List<ChangeRecord> =
        historyDir.listFiles().orEmpty().sortedByDescending { it.name }.take(limit).mapNotNull { f ->
            runCatching {
                var pkg = ""; var label = ""; var time = 0L; var from = ""; var to = ""
                val added = LinkedHashMap<String, MutableList<String>>()
                val removed = LinkedHashMap<String, MutableList<String>>()
                f.readLines().forEach { l ->
                    val i = l.indexOf('=')
                    if (i <= 0) return@forEach
                    val k = l.substring(0, i); val v = l.substring(i + 1)
                    when {
                        k == "pkg" -> pkg = v
                        k == "label" -> label = v
                        k == "time" -> time = v.toLongOrNull() ?: 0
                        k == "from" -> from = v
                        k == "to" -> to = v
                        k.startsWith("+") -> added.getOrPut(k.substring(1)) { mutableListOf() }.add(v)
                        k.startsWith("-") -> removed.getOrPut(k.substring(1)) { mutableListOf() }.add(v)
                    }
                }
                val titles = (added.keys + removed.keys).distinct()
                ChangeRecord(
                    pkg, label, time,
                    AppDiff(from, to, titles.map { DiffSection(it, added[it].orEmpty(), removed[it].orEmpty()) }),
                )
            }.getOrNull()
        }
}
