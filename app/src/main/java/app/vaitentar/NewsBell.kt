package app.vaitentar

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Sininho de novidades: consulta a última Release do GitHub (no máximo uma vez a cada 6 horas,
 * com cache), mostra um ponto quando há versão nova ainda não vista e abre "Novidades".
 */
object NewsBell {
    const val SIX_HOURS_MS = 6L * 60 * 60 * 1000
    private const val PREFS = "news_bell"

    data class Release(val version: String, val notes: String, val publishedAt: String)

    /** Cores do diálogo e do sininho, para combinar com o visual de cada app. */
    class Style(
        val surface: Int,
        val text: Int,
        val textDim: Int,
        val accent: Int,
        val onAccent: Int,
        val button: Int,
        val border: Int,
        val badge: Int = 0xFFE53935.toInt(),
        val bellBackground: Int = Color.TRANSPARENT,
        val bellStroke: Int = Color.TRANSPARENT,
    )

    fun cleanVersion(raw: String): String = raw.trim().removePrefix("v").removePrefix("V")

    fun isNewer(remote: String, current: String): Boolean = AppUpdater.isNewerVersion(remote, current)

    /** Lê tag_name, body e published_at da resposta de /releases/latest. */
    fun parseRelease(json: String): Release? = runCatching {
        val o = JSONObject(json)
        if (o.optBoolean("draft", false) || o.optBoolean("prerelease", false)) return null
        val tag = o.optString("tag_name", "").trim()
        if (tag.isEmpty()) return null
        val date = o.optString("published_at", "").ifBlank { o.optString("created_at", "") }
        Release(cleanVersion(tag), o.optString("body", "").trim(), date)
    }.getOrNull()

    /** Converte o Markdown das notas em texto simples legível. */
    fun plainNotes(md: String): String {
        var s = md.replace("\r\n", "\n").replace("\r", "\n")
        s = s.replace(Regex("!\\[([^\\]]*)]\\([^)]*\\)"), "$1")
        s = s.replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
        s = s.replace(Regex("(?m)^[ \\t]{0,3}#{1,6}[ \\t]*"), "")
        s = s.replace(Regex("(?m)^[ \\t]*[-*+][ \\t]+"), "• ")
        s = s.replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
        s = s.replace(Regex("__(.+?)__"), "$1")
        s = s.replace(Regex("(?<![\\w*])\\*([^*\\n]+)\\*(?![\\w*])"), "$1")
        s = s.replace("`", "")
        s = s.replace(Regex("(?m)^[ \\t]*>[ \\t]?"), "")
        return s.trim()
    }

    /** "2026-12-31T11:54:54Z" → "31 de dezembro de 2026" (horário de Brasília). */
    fun formatDate(iso: String): String {
        if (iso.isBlank()) return ""
        return runCatching {
            val p = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            val d = p.parse(iso.take(19)) ?: return ""
            SimpleDateFormat("d 'de' MMMM 'de' yyyy", Locale("pt", "BR")).apply {
                timeZone = TimeZone.getTimeZone("America/Sao_Paulo")
            }.format(d)
        }.getOrDefault("")
    }

    fun shouldFetch(lastCheckMs: Long, nowMs: Long): Boolean =
        lastCheckMs <= 0L || nowMs < lastCheckMs || nowMs - lastCheckMs >= SIX_HOURS_MS

    /** Ponto no sininho: a versão publicada é mais nova que a instalada e ainda não foi vista. */
    fun badgeVisible(latest: String?, installed: String, seen: String?): Boolean {
        if (latest.isNullOrBlank()) return false
        if (!isNewer(latest, installed)) return false
        return seen == null || cleanVersion(seen) != cleanVersion(latest)
    }

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun cached(c: Context): Release? {
        val p = prefs(c)
        val v = p.getString("version", null) ?: return null
        return Release(v, p.getString("notes", "") ?: "", p.getString("date", "") ?: "")
    }

    fun badge(c: Context, installed: String): Boolean =
        badgeVisible(cached(c)?.version, installed, prefs(c).getString("seen", null))

    fun markSeen(c: Context) {
        val v = cached(c)?.version ?: return
        prefs(c).edit().putString("seen", v).apply()
    }

    fun installedVersion(a: Activity, fallback: String): String =
        runCatching { a.packageManager.getPackageInfo(a.packageName, 0).versionName }.getOrNull() ?: fallback

    private val main by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var fetching = false

    /**
     * Busca a última Release se a última tentativa tiver mais de 6 horas. Falhas (sem internet,
     * limite do GitHub) são silenciosas e mantêm o cache. [onUpdate] roda na thread principal.
     */
    fun refreshIfDue(context: Context, repo: String, onUpdate: () -> Unit) {
        val app = context.applicationContext
        val p = prefs(app)
        val now = System.currentTimeMillis()
        if (!shouldFetch(p.getLong("lastCheck", 0L), now) || fetching) return
        fetching = true
        Thread {
            var rel: Release? = null
            try {
                val conn = (URL("https://api.github.com/repos/Hanchark/$repo/releases/latest").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "$repo-android-news")
                }
                try {
                    if (conn.responseCode in 200..299) {
                        rel = parseRelease(conn.inputStream.bufferedReader().use { it.readText() })
                    }
                } finally {
                    conn.disconnect()
                }
            } catch (_: Throwable) {
            }
            val e = p.edit().putLong("lastCheck", System.currentTimeMillis())
            if (rel != null) e.putString("version", rel.version).putString("notes", rel.notes).putString("date", rel.publishedAt)
            e.apply()
            fetching = false
            if (rel != null) main.post { onUpdate() }
        }.start()
    }

    private fun dp(c: Context, v: Float) = (v * c.resources.displayMetrics.density + 0.5f).toInt()

    /** Cria o botão do sininho (com ponto de novidade) já ligado à busca e ao diálogo. */
    fun createButton(
        activity: Activity,
        repo: String,
        appName: String,
        fallbackVersion: String,
        style: () -> Style,
        sizeDp: Float = 44f,
        onUpdate: () -> Unit,
    ): BellButton {
        val b = BellButton(activity, style)
        b.contentDescription = "Novidades"
        b.setOnClickListener { showDialog(activity, repo, appName, fallbackVersion, style, b) }
        val installed = installedVersion(activity, fallbackVersion)
        b.badge = badge(activity, installed)
        refreshIfDue(activity, repo) {
            if (!activity.isFinishing && !activity.isDestroyed) {
                b.badge = badge(activity, installedVersion(activity, fallbackVersion))
            }
        }
        b.minimumWidth = dp(activity, sizeDp); b.minimumHeight = dp(activity, sizeDp)
        return b
    }

    fun refreshBadge(b: BellButton, activity: Activity, fallbackVersion: String) {
        b.badge = badge(activity, installedVersion(activity, fallbackVersion))
    }

    fun showDialog(activity: Activity, repo: String, appName: String, fallbackVersion: String, style: () -> Style, bell: BellButton?) {
        val st = style()
        val a = activity
        val installed = installedVersion(a, fallbackVersion)
        markSeen(a)
        bell?.badge = false
        val rel = cached(a)
        val newer = rel != null && isNewer(rel.version, installed)

        val d = Dialog(a)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        fun tv(s: CharSequence, sp: Float, color: Int, bold: Boolean = false) = TextView(a).apply {
            text = s; textSize = sp; setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setLineSpacing(0f, 1.15f)
        }
        fun bg(fill: Int, stroke: Int, focused: Boolean) = GradientDrawable().apply {
            setColor(fill); cornerRadius = dp(a, 14f).toFloat()
            if (focused) setStroke(dp(a, 3f), st.accent) else if (stroke != Color.TRANSPARENT) setStroke(dp(a, 1f), stroke)
        }
        fun btn(label: String, primary: Boolean, onClick: () -> Unit) = tv(label, 17f, if (primary) st.onAccent else st.text, true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(a, 48f)
            setPadding(dp(a, 16f), dp(a, 8f), dp(a, 16f), dp(a, 8f))
            isFocusable = true; isClickable = true
            val fill = if (primary) st.accent else st.button
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), bg(fill, st.border, true))
                addState(intArrayOf(android.R.attr.state_pressed), bg(fill, st.border, true))
                addState(intArrayOf(), bg(fill, st.border, false))
            }
            setOnClickListener { onClick() }
        }

        val panel = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(a, 20f), dp(a, 18f), dp(a, 20f), dp(a, 16f))
            background = GradientDrawable().apply {
                setColor(st.surface); cornerRadius = dp(a, 22f).toFloat()
                if (st.border != Color.TRANSPARENT) setStroke(dp(a, 1f), st.border)
            }
        }
        panel.addView(tv("Novidades", 22f, st.accent, true).apply { androidx.core.view.ViewCompat.setAccessibilityHeading(this, true) })

        val body = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        if (rel == null) {
            body.addView(tv("Versão instalada: $installed", 16f, st.textDim), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, 8f) })
            body.addView(tv("Não foi possível carregar as novidades agora. Verifique a internet ou use \"Verificar atualização\" na tela Sobre.", 16f, st.text),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, 10f) })
        } else {
            val head = if (newer) "Nova versão ${rel.version} disponível" else "Versão ${rel.version}"
            body.addView(tv(head, 18f, st.text, true), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, 8f) })
            val date = formatDate(rel.publishedAt)
            if (date.isNotEmpty()) body.addView(tv(date, 14f, st.textDim))
            if (!newer) body.addView(tv("Você está na versão mais recente", 16f, st.accent, true),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, 8f) })
            if (newer) body.addView(tv("Versão instalada: $installed", 14f, st.textDim))
            val notes = plainNotes(rel.notes).ifBlank { "Sem notas para esta versão." }
            body.addView(tv(notes, 16f, st.text), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, 12f) })
        }
        val maxScroll = a.resources.displayMetrics.heightPixels - dp(a, 250f)
        val scroll = object : ScrollView(a) {
            override fun onMeasure(w: Int, h: Int) {
                super.onMeasure(w, h)
                if (measuredHeight > maxScroll) setMeasuredDimension(measuredWidth, maxScroll)
            }
        }
        scroll.addView(body)
        panel.addView(scroll, LinearLayout.LayoutParams(-1, -2))

        val actions = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        val close = btn("Fechar", !newer) { d.dismiss() }
        if (newer) {
            val upd = btn("Atualizar", true) {
                d.dismiss()
                AppUpdater.checkAndPrompt(a, repo, appName, installed)
            }
            actions.addView(close, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(a, 10f) })
            actions.addView(upd, LinearLayout.LayoutParams(0, -2, 1f))
        } else {
            actions.addView(close, LinearLayout.LayoutParams(-1, -2))
        }
        panel.addView(actions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, 14f) })

        d.setContentView(panel)
        d.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val dm = a.resources.displayMetrics
        val land = a.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val w = if (land) minOf((dm.widthPixels * 0.6f).toInt(), dp(a, 560f)) else (dm.widthPixels * 0.92f).toInt()
        d.window?.setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT)
        d.setOnShowListener { (if (newer) actions.getChildAt(1) else close).requestFocus() }
        d.show()

        // Se ainda não há cache (primeira abertura sem internet antes), tenta buscar e reabrir com os dados.
        if (rel == null) {
            prefs(a).edit().putLong("lastCheck", 0L).apply()
            refreshIfDue(a, repo) {
                if (!a.isFinishing && !a.isDestroyed && d.isShowing && cached(a) != null) {
                    d.dismiss()
                    showDialog(a, repo, appName, fallbackVersion, style, bell)
                }
            }
        }
    }
}

/** Botão com um sino desenhado e um ponto de novidade no canto. */
class BellButton(context: Context, private val style: () -> NewsBell.Style) : View(context) {
    var badge: Boolean = false
        set(v) { field = v; invalidate(); contentDescription = if (v) "Novidades: nova versão disponível" else "Novidades" }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    init {
        isClickable = true
        isFocusable = true
        contentDescription = "Novidades"
    }

    private fun dpf(v: Float) = v * resources.displayMetrics.density

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val s = dpf(44f).toInt()
        setMeasuredDimension(resolveSize(s, widthMeasureSpec), resolveSize(s, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        val st = style()
        val w = width.toFloat(); val h = height.toFloat()
        val cx = w / 2f; val cy = h / 2f
        if (st.bellBackground != Color.TRANSPARENT || st.bellStroke != Color.TRANSPARENT) {
            val r = minOf(w, h) / 2f - dpf(1f)
            paint.style = Paint.Style.FILL; paint.color = st.bellBackground
            canvas.drawCircle(cx, cy, r, paint)
            if (st.bellStroke != Color.TRANSPARENT) {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = dpf(1f); paint.color = st.bellStroke
                canvas.drawCircle(cx, cy, r, paint)
            }
        }
        if (isFocused) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = dpf(2.5f); paint.color = st.accent
            canvas.drawRoundRect(RectF(dpf(2f), dpf(2f), w - dpf(2f), h - dpf(2f)), dpf(12f), dpf(12f), paint)
        }
        // sino
        val u = minOf(w, h) / 44f * 0.92f
        val col = if (badge) st.text else st.textDim
        paint.color = col
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.9f * u
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        path.reset()
        path.moveTo(cx - 8f * u, cy + 5f * u)
        path.lineTo(cx - 8f * u, cy - 1f * u)
        path.cubicTo(cx - 8f * u, cy - 7.5f * u, cx - 4.5f * u, cy - 10f * u, cx, cy - 10f * u)
        path.cubicTo(cx + 4.5f * u, cy - 10f * u, cx + 8f * u, cy - 7.5f * u, cx + 8f * u, cy - 1f * u)
        path.lineTo(cx + 8f * u, cy + 5f * u)
        path.lineTo(cx + 10f * u, cy + 7f * u)
        path.lineTo(cx - 10f * u, cy + 7f * u)
        path.close()
        canvas.drawPath(path, paint)
        // alça de cima e badalo
        canvas.drawLine(cx, cy - 10f * u, cx, cy - 12f * u, paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy + 10f * u, 1.8f * u, paint)
        if (badge) {
            val bx = cx + 9f * u; val by = cy - 9f * u
            paint.color = st.surface
            canvas.drawCircle(bx, by, 5.2f * u, paint)
            paint.color = st.badge
            canvas.drawCircle(bx, by, 3.8f * u, paint)
        }
    }

    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
}
