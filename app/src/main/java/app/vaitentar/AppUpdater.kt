package app.vaitentar

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/** Verifica e instala atualizações a partir das Releases públicas no GitHub. */
object AppUpdater {
    data class ReleaseInfo(
        val tagName: String,
        val version: String,
        val notes: String,
        val htmlUrl: String,
        val apkUrl: String?,
        val apkName: String?,
    )

    fun cleanVersion(raw: String): String = raw.trim().removePrefix("v").removePrefix("V")

    /** Comparação semântica simples: retorna true se remoteTag for mais nova que currentVersion. */
    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val r = parseParts(cleanVersion(remoteTag))
        val c = parseParts(cleanVersion(currentVersion))
        val max = maxOf(r.size, c.size)
        for (i in 0 until max) {
            val rv = if (i < r.size) r[i] else 0
            val cv = if (i < c.size) c[i] else 0
            if (rv != cv) return rv > cv
        }
        return false
    }

    private fun parseParts(v: String): List<Int> =
        v.split(".").map { part ->
            val digits = part.takeWhile { it.isDigit() }
            digits.toIntOrNull() ?: 0
        }

    fun checkAndPrompt(activity: Activity, repo: String, appName: String, currentVersion: String) {
        val main = Handler(Looper.getMainLooper())
        val fallbackUrl = "https://github.com/Hanchark/$repo/releases/latest"
        val checking = AlertDialog.Builder(activity)
            .setTitle("Verificar atualização")
            .setMessage("Consultando o GitHub...")
            .setCancelable(true)
            .create()
        val cancelled = AtomicBoolean(false)
        checking.setOnCancelListener { cancelled.set(true) }
        checking.show()

        Thread {
            try {
                val url = URL("https://api.github.com/repos/Hanchark/$repo/releases/latest")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12_000
                    readTimeout = 12_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "$repo-android/$currentVersion")
                }
                val code = conn.responseCode
                val body = try {
                    (if (code in 200..299) conn.inputStream else conn.errorStream)
                        ?.bufferedReader()?.use { it.readText() } ?: ""
                } finally {
                    conn.disconnect()
                }
                if (cancelled.get()) return@Thread

                main.post {
                    if (activity.isFinishing || activity.isDestroyed) return@post
                    runCatching { checking.dismiss() }
                    when {
                        code == 403 || code == 429 -> showError(
                            activity,
                            "Limite de consultas ao GitHub atingido. Tente novamente em alguns minutos ou abra a página de Releases.",
                            fallbackUrl,
                        )
                        code !in 200..299 -> showError(
                            activity,
                            "Não foi possível verificar atualizações agora (código $code).",
                            fallbackUrl,
                        )
                        else -> {
                            val rel = parseRelease(body, fallbackUrl)
                            if (rel == null) {
                                showError(activity, "Não foi possível ler os dados da versão mais recente.", fallbackUrl)
                            } else if (!isNewerVersion(rel.tagName, currentVersion)) {
                                AlertDialog.Builder(activity)
                                    .setTitle("Atualização")
                                    .setMessage("Você já está na versão mais recente ($currentVersion).")
                                    .setPositiveButton("OK", null)
                                    .show()
                            } else {
                                showAvailable(activity, appName, rel)
                            }
                        }
                    }
                }
            } catch (_: IOException) {
                if (cancelled.get()) return@Thread
                main.post {
                    if (activity.isFinishing || activity.isDestroyed) return@post
                    runCatching { checking.dismiss() }
                    showError(activity, "Sem conexão com a internet. Verifique sua rede e tente novamente.", fallbackUrl)
                }
            } catch (_: Exception) {
                if (cancelled.get()) return@Thread
                main.post {
                    if (activity.isFinishing || activity.isDestroyed) return@post
                    runCatching { checking.dismiss() }
                    showError(activity, "Não foi possível verificar atualizações agora.", fallbackUrl)
                }
            }
        }.start()
    }

    private fun parseRelease(json: String, fallbackUrl: String): ReleaseInfo? = runCatching {
        val obj = JSONObject(json)
        val tag = obj.optString("tag_name", "").trim()
        if (tag.isEmpty()) return null
        val notes = obj.optString("body", "").trim()
        val htmlUrl = obj.optString("html_url", fallbackUrl).ifBlank { fallbackUrl }
        var apkUrl: String? = null
        var apkName: String? = null
        val assets = obj.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val name = a.optString("name", "")
                val dl = a.optString("browser_download_url", "")
                if (name.endsWith(".apk", ignoreCase = true) && dl.isNotBlank()) {
                    apkUrl = dl
                    apkName = name
                    break
                }
            }
        }
        ReleaseInfo(tag, cleanVersion(tag), notes, htmlUrl, apkUrl, apkName)
    }.getOrNull()

    private fun showError(activity: Activity, msg: String, fallbackUrl: String) {
        AlertDialog.Builder(activity)
            .setTitle("Verificar atualização")
            .setMessage(msg)
            .setPositiveButton("OK", null)
            .setNeutralButton("Abrir Releases") { _, _ -> openBrowser(activity, fallbackUrl) }
            .show()
    }

    private fun showAvailable(activity: Activity, appName: String, rel: ReleaseInfo) {
        val notes = rel.notes.take(800).ifBlank { "Nova versão pronta para instalar." }
        val b = AlertDialog.Builder(activity)
            .setTitle("Nova versão ${rel.version} disponível")
            .setMessage(notes)
            .setNegativeButton("Agora não", null)
            .setNeutralButton("Abrir no navegador") { _, _ -> openBrowser(activity, rel.htmlUrl) }
        if (rel.apkUrl != null) {
            b.setPositiveButton("Baixar e instalar") { _, _ ->
                downloadAndInstall(activity, appName, rel.apkUrl, rel.apkName ?: "update.apk", rel.htmlUrl)
            }
        } else {
            b.setPositiveButton("Abrir Releases") { _, _ -> openBrowser(activity, rel.htmlUrl) }
        }
        b.show()
    }

    private fun downloadAndInstall(
        activity: Activity,
        appName: String,
        apkUrl: String,
        fileName: String,
        fallbackUrl: String,
    ) {
        val main = Handler(Looper.getMainLooper())
        val pad = (18 * activity.resources.displayMetrics.density).toInt()
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad / 2)
        }
        val status = TextView(activity).apply { text = "Iniciando download..." }
        val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            max = 100
        }
        box.addView(status)
        box.addView(bar)

        val cancelled = AtomicBoolean(false)
        val dlg = AlertDialog.Builder(activity)
            .setTitle("Baixando atualização")
            .setView(box)
            .setCancelable(false)
            .setNegativeButton("Cancelar") { _, _ -> cancelled.set(true) }
            .create()
        dlg.show()

        Thread {
            try {
                val updatesDir = File(activity.cacheDir, "updates").apply { mkdirs() }
                updatesDir.listFiles()?.forEach { if (it.name.endsWith(".apk")) it.delete() }
                val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val target = File(updatesDir, safeName)

                val conn = openFollowingRedirects(apkUrl)
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    FileOutputStream(target).use { output ->
                        val buf = ByteArray(16 * 1024)
                        var readTotal = 0L
                        var lastPost = 0L
                        while (true) {
                            if (cancelled.get()) break
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            readTotal += n
                            val now = System.currentTimeMillis()
                            if (now - lastPost >= 150) {
                                lastPost = now
                                val mb = readTotal / (1024.0 * 1024.0)
                                val pct = if (total > 0) ((readTotal * 100) / total).toInt().coerceIn(0, 100) else -1
                                main.post {
                                    if (pct >= 0) {
                                        bar.isIndeterminate = false
                                        bar.progress = pct
                                        status.text = String.format("%.1f MB (%d%%)", mb, pct)
                                    } else {
                                        status.text = String.format("%.1f MB baixados...", mb)
                                    }
                                }
                            }
                        }
                    }
                }
                conn.disconnect()

                if (cancelled.get()) {
                    target.delete()
                    return@Thread
                }
                main.post {
                    if (activity.isFinishing || activity.isDestroyed) return@post
                    runCatching { dlg.dismiss() }
                    installApk(activity, appName, target, fallbackUrl)
                }
            } catch (_: Exception) {
                if (cancelled.get()) return@Thread
                main.post {
                    if (activity.isFinishing || activity.isDestroyed) return@post
                    runCatching { dlg.dismiss() }
                    showError(activity, "Erro ao baixar o arquivo de atualização.", fallbackUrl)
                }
            }
        }.start()
    }

    private fun openFollowingRedirects(startUrl: String): HttpURLConnection {
        var current = startUrl
        repeat(6) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "Hanchark-AppUpdater/1.0")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location") ?: throw IOException("Redirect sem destino")
                conn.disconnect()
                current = URL(URL(current), loc).toString()
            } else if (code in 200..299) {
                return conn
            } else {
                conn.disconnect()
                throw IOException("HTTP $code")
            }
        }
        throw IOException("Muitos redirecionamentos")
    }

    private fun installApk(activity: Activity, appName: String, apkFile: File, fallbackUrl: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(activity)
                .setTitle("Permissão para instalar")
                .setMessage("Para instalar a atualização, ative \"Permitir desta fonte\" para o $appName nas configurações do Android e volte para tentar novamente.")
                .setPositiveButton("Abrir configurações") { _, _ ->
                    runCatching {
                        activity.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:${activity.packageName}"),
                            ),
                        )
                    }.onFailure { openBrowser(activity, fallbackUrl) }
                }
                .setNegativeButton("Cancelar", null)
                .show()
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(intent)
        }.onFailure {
            showError(activity, "Não foi possível abrir o instalador. Baixe pelo navegador.", fallbackUrl)
        }
    }

    private fun openBrowser(activity: Activity, url: String) {
        runCatching {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }
}
