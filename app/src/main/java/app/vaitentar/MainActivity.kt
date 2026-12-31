package app.vaitentar

import android.Manifest
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings as AndroidSettings
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import java.text.SimpleDateFormat
import java.util.Date
import java.util.concurrent.Executors

abstract class Screen(val act: MainActivity) {
    abstract val title: String
    open val isHome get() = false
    /** Tag of the view that gets D-pad focus when the screen opens (TV); null = first focusable view. */
    open val initialFocusTag: String? get() = null
    /** Optional extra view in the header (home on wide screens). */
    open fun headerExtra(): View? = null
    abstract fun build(): View
}

class MainActivity : ComponentActivity() {
    private val stack = ArrayList<Screen>()
    private lateinit var root: LinearLayout
    private lateinit var header: LinearLayout
    private lateinit var scroll: ScrollView
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()

    var updating = false; private set
    var updateMessage: String = ""; private set
    /** Short status lines shown in Ajustes (backup result, notification state...). */
    var backupMessage: String = ""; private set
    var notifyMessage: String = ""; private set

    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) writeBackup(uri) }
    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) readBackup(uri) }
    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) enableNotify() else {
            notifyMessage = "Sem a permissão, o Android não deixa o app mostrar avisos. Toque em “Abrir configurações de notificação” para liberar."
            render("notify")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        DrawStore.load(this)
        Settings.loadCurrentLottery(this)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG) }
        header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        scroll = ScrollView(this).apply { isFillViewport = true; isVerticalScrollBarEnabled = true; clipToPadding = false }
        root.addView(header, Ui.lp(-1, -2))
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        applyInsets()
        stack.add(HomeScreen(this))
        handleIntent(intent, false)
        render()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (stack.size > 1) pop() else finish() }
        })
        if (Settings.notifyOn(this)) Notify.schedule(this)
        // Quietly refresh results when the saved copy is older than 12 hours.
        if (System.currentTimeMillis() - DrawStore.cur.lastUpdatedMs > 12 * 3600_000L) update(silent = true)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent, true)
    }

    /** A tap on a result notification opens "Meus jogos" of that lottery. */
    private fun handleIntent(i: Intent?, rebuild: Boolean) {
        val id = i?.getStringExtra(Notify.EXTRA_LOTTERY) ?: return
        i.removeExtra(Notify.EXTRA_LOTTERY)
        DrawStore.load(this)
        Settings.saveCurrentLottery(this, Lotteries.byId(id))
        while (stack.size > 1) stack.removeAt(stack.size - 1)
        stack.add(GamesScreen(this))
        if (rebuild) render()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        Ui.refresh(this); applyInsets(); render()
    }

    override fun onResume() {
        super.onResume()
        // Coming back from the Android notification settings: refresh the Ajustes state.
        if (::scroll.isInitialized && stack.last() is SettingsScreen) render()
        bell?.let { b ->
            NewsBell.refreshBadge(b, this, "1.5.2")
            NewsBell.refreshIfDue(this, "vai-tentar") { NewsBell.refreshBadge(b, this, "1.5.2") }
        }
    }

    private fun applyInsets() {
        val side = if (Ui.isTv) Ui.dp(48) else Ui.dp(16)
        val vert = if (Ui.isTv) Ui.dp(27) else Ui.dp(8)
        root.setPadding(side, vert, side, vert)
        root.setOnApplyWindowInsetsListener { v, ins ->
            val t = if (Build.VERSION.SDK_INT >= 30) ins.getInsets(android.view.WindowInsets.Type.systemBars()).top else ins.systemWindowInsetTop
            val b = if (Build.VERSION.SDK_INT >= 30) ins.getInsets(android.view.WindowInsets.Type.systemBars()).bottom else ins.systemWindowInsetBottom
            v.setPadding(side, vert + t, side, vert + b)
            ins
        }
    }

    fun push(s: Screen) { stack.add(s); scroll.scrollTo(0, 0); render() }
    fun pop() { if (stack.size > 1) { stack.removeAt(stack.size - 1); scroll.scrollTo(0, 0); render() } }
    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    fun isCurrent(s: Screen) = stack.lastOrNull() === s
    /** Runs heavy work off the main thread; `done` runs back on the main thread. */
    fun <T> background(work: () -> T, done: (T) -> Unit) {
        Thread { val r = work(); main.post { done(r) } }.start()
    }

    /** Rebuilds the current screen (screens are plain views built in code). Optionally puts focus on the view tagged `focusTag`. */
    fun render(focusTag: String? = null) {
        val y = scroll.scrollY
        val top = stack.last()
        buildHeader(top)
        scroll.removeAllViews()
        val content = top.build()
        val pad = Ui.dp(4)
        content.setPadding(pad, Ui.dp(4), pad, Ui.dp(28))
        scroll.addView(content, android.view.ViewGroup.LayoutParams(-1, -2))
        scroll.post {
            scroll.scrollTo(0, y)
            val target = focusTag?.let { content.findViewWithTag<View>(it) }
            if (target != null) { target.requestFocus() } else if (y == 0 && Ui.isTv) focusContent()
        }
    }

    private fun focusContent() {
        val content = scroll.getChildAt(0) ?: return
        val tag = stack.last().let { if (it.isHome) "menu:Probabilidades" else it.initialFocusTag }
        val first = (tag?.let { content.findViewWithTag<View>(it) }) ?: content
        first.requestFocus()
    }

    private var focusedOnce = false
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // On TV the system hands focus to the first view in the window (the header button); move it into the content once.
        if (hasFocus && Ui.isTv && !focusedOnce) { focusedOnce = true; scroll.post { focusContent() } }
    }

    private var bell: BellButton? = null

    private fun newsBell(): BellButton = NewsBell.createButton(
        this, "vai-tentar", "Vai Tentar?", "1.5.2",
        {
            NewsBell.Style(
                surface = Ui.CARD, text = Ui.FG, textDim = Ui.MUTED, accent = Ui.ACCENT,
                onAccent = Color.BLACK, button = Ui.CARD, border = Ui.EDGE,
                badge = 0xFFFF5252.toInt(),
            )
        },
    ) { }.also { bell = it }

    private fun buildHeader(top: Screen) {
        header.removeAllViews()
        val inSettings = top is SettingsScreen
        val back = if (!top.isHome) Ui.button(this, "◀ Voltar", false, 20f) { pop() }.apply { contentDescription = "Voltar" } else null
        val t = Ui.text(this, if (top.isHome) top.title else "", if (Ui.screenWidthDp < 600) 28f else 32f, Ui.ACCENT, true).apply { gravity = Gravity.CENTER_VERTICAL; Ui.accessibilityHeading(this) }
        val extra = top.headerExtra()
        val size = Ui.button(this, "Aa", false, 22f) {
            Ui.cycleLevel(this); toast("Tamanho do texto: ${Ui.scaleNames[Ui.level]}"); render("size")
        }.apply {
            contentDescription = "Tamanho do texto: ${Ui.scaleNames[Ui.level]}. Toque para mudar."; tag = "size"
        }
        // Ajustes sits right next to Aa, in the same header spot on phone and TV (focusable with the D-pad).
        val settings = Ui.button(this, "Ajustes", inSettings, 20f) { if (!inSettings) push(SettingsScreen(this)) }.apply {
            contentDescription = if (inSettings) "Ajustes, tela aberta" else "Ajustes: backup, avisos de resultado e texto"; tag = "settings"
        }
        // Sininho de novidades só na tela inicial, antes de Aa.
        val bell = if (top.isHome) newsBell() else null
        val gap = Ui.dp(8)
        fun measured(v: View): Int { v.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED); return v.measuredWidth }
        val avail = Ui.dp(Ui.screenWidthDp.toFloat()) - root.paddingLeft - root.paddingRight
        val need = (back?.let { measured(it) + gap } ?: 0) + measured(t) + (extra?.let { measured(it) + gap } ?: 0) + (bell?.let { measured(it) + gap } ?: 0) + measured(size) + gap + measured(settings)
        val stack = need > avail
        if (!stack) {
            header.orientation = LinearLayout.HORIZONTAL
            back?.let { header.addView(it, Ui.lp(-2, -2)) }
            header.addView(t, Ui.lp(0, -2, 0, 1f))
            extra?.let { header.addView(it, Ui.lp(-2, -2).apply { rightMargin = gap }) }
            bell?.let { header.addView(it, Ui.lp(Ui.dp(46), -2).apply { rightMargin = gap / 2 }) }
            header.addView(size, Ui.lp(-2, -2).apply { rightMargin = gap })
            header.addView(settings, Ui.lp(-2, -2))
        } else {
            // not enough width at this text size: title on one line, Aa + Ajustes right below it
            header.orientation = LinearLayout.VERTICAL
            val r1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            back?.let { r1.addView(it, Ui.lp(-2, -2)) }
            r1.addView(t, Ui.lp(0, -2, 0, 1f))
            header.addView(r1, Ui.lp(-1, -2))
            val r2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            extra?.let { r2.addView(it, Ui.lp(-2, -2).apply { rightMargin = gap }) }
            r2.addView(View(this), Ui.lp(0, 1, 0, 1f))
            bell?.let { r2.addView(it, Ui.lp(Ui.dp(46), -2).apply { rightMargin = gap / 2 }) }
            r2.addView(size, Ui.lp(-2, -2).apply { rightMargin = gap })
            r2.addView(settings, Ui.lp(-2, -2))
            header.addView(r2, Ui.lp(-1, -2, 4))
        }
    }

    // ───────── results ─────────

    /** Updates every lottery from the official Caixa API (current one first). */
    fun update(silent: Boolean = false, done: (() -> Unit)? = null) {
        if (updating) return
        updating = true; updateMessage = "Atualizando…"; render(if (silent) null else "update")
        io.execute {
            val order = listOf(Lotteries.current) + Lotteries.all.filter { it != Lotteries.current }
            val added = ArrayList<String>(); var failed = 0; var firstErr = ""
            var total = 0
            for (l in order) {
                val r = DrawStore.of(l).update(this)
                r.onSuccess { n -> total += n; if (n > 0) added += "${l.name} $n" }
                r.onFailure { e -> failed++; if (firstErr.isEmpty()) firstErr = e.message ?: "sem conexão" }
            }
            main.post {
                updating = false
                updateMessage = when {
                    failed == order.size -> if (silent) "" else "Não consegui atualizar agora ($firstErr). Os dados salvos continuam valendo."
                    failed > 0 -> "Atualizei parte dos dados. ${if (total > 0) "Novos: ${added.joinToString(", ")}." else ""} Algumas loterias falharam ($firstErr)."
                    total > 0 -> "Pronto! ${if (total == 1) "1 resultado novo" else "$total resultados novos"} (${added.joinToString(", ")})."
                    else -> "Pronto! Você já tem os últimos resultados."
                }
                render(if (silent) null else "update"); done?.invoke()
            }
        }
    }

    // ───────── dialogs ─────────

    /** Shows a dialog with text and buttons scaled to the user's text-size setting (system dialogs ignore it). */
    private fun show(b: AlertDialog.Builder): AlertDialog {
        val d = b.create()
        d.show()
        val sp = android.util.TypedValue.COMPLEX_UNIT_SP
        for (which in intArrayOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)) {
            d.getButton(which)?.apply { setTextSize(sp, 18f * Ui.scale); minHeight = Ui.sdp(48f); minimumHeight = Ui.sdp(48f) }
        }
        d.findViewById<android.widget.TextView>(android.R.id.message)?.setTextSize(sp, 18f * Ui.scale)
        d.findViewById<android.widget.TextView>(resources.getIdentifier("alertTitle", "id", "android"))?.setTextSize(sp, 22f * Ui.scale)
        return d
    }

    fun askNumber(title: String, max: Int, onOk: (Int) -> Unit) {
        val et = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 28f)
            hint = "1 a $max"
        }
        show(AlertDialog.Builder(this).setTitle(title).setView(et)
            .setPositiveButton("Conferir") { _, _ ->
                val n = et.text.toString().toIntOrNull()
                if (n == null || n < 1 || n > max) toast("Digite um número de 1 a $max") else onOk(n)
            }.setNegativeButton("Cancelar", null))
    }

    fun askMoney(title: String, initialCents: Long, onOk: (Long) -> Unit) {
        val et = EditText(this).apply {
            // accept both "," and "." whatever the phone's language (the default decimal keyboard follows the locale)
            keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789.,")
            setRawInputType(android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 28f)
            hint = "Ex.: 1.500.000,00"
            if (initialCents > 0) setText(String.format(Ui.ptBR, "%.2f", initialCents / 100.0))
            setSelectAllOnFocus(true)
        }
        show(AlertDialog.Builder(this).setTitle(title).setView(et)
            .setPositiveButton("OK") { _, _ ->
                val v = BolaoCalc.parseMoneyCents(et.text.toString())
                if (v == null) toast("Digite um valor como 1500000,00") else onOk(v)
            }.setNegativeButton("Cancelar", null))
    }

    fun askText(title: String, initial: String, onOk: (String) -> Unit) {
        val et = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 26f)
            setText(initial); setSelection(initial.length)
        }
        show(AlertDialog.Builder(this).setTitle(title).setView(et)
            .setPositiveButton("OK") { _, _ -> onOk(et.text.toString().trim().take(40)) }
            .setNegativeButton("Cancelar", null))
    }

    fun confirm(msg: String, yes: String, onYes: () -> Unit) {
        show(AlertDialog.Builder(this).setMessage(msg).setPositiveButton(yes) { _, _ -> onYes() }.setNegativeButton("Cancelar", null))
    }

    // ───────── backup (local file via the Android file picker) ─────────

    fun exportBackup() {
        try { exportLauncher.launch(Backup.fileName()) } catch (e: ActivityNotFoundException) {
            backupMessage = "Este aparelho não tem um seletor de arquivos. Não dá para salvar o backup aqui."; render("backup")
        }
    }

    fun importBackup() {
        try { importLauncher.launch(arrayOf("*/*")) } catch (e: ActivityNotFoundException) {
            backupMessage = "Este aparelho não tem um seletor de arquivos. Não dá para abrir um backup aqui."; render("backup")
        }
    }

    private fun writeBackup(uri: Uri) {
        try {
            val json = Backup.export(this)
            contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray(Charsets.UTF_8)) } ?: throw java.io.IOException("não consegui abrir o arquivo")
            val g = Games.all(this).size; val b = Boloes.all(this).size
            backupMessage = "Backup salvo: $g ${if (g == 1) "jogo" else "jogos"} e $b ${if (b == 1) "bolão" else "bolões"}, mais os ajustes."
        } catch (e: Exception) {
            backupMessage = "Não consegui salvar o backup (${e.message ?: "erro"}). Tente outra pasta."
        }
        render("backup")
    }

    private fun readBackup(uri: Uri) {
        val text = try {
            contentResolver.openInputStream(uri)?.use { s ->
                val bytes = s.readNBytesCompat(5_000_000)
                String(bytes, Charsets.UTF_8)
            } ?: throw java.io.IOException("arquivo vazio")
        } catch (e: Exception) { backupMessage = "Não consegui ler o arquivo (${e.message ?: "erro"})."; render("backup"); return }
        val parsed = try { Backup.parse(text) } catch (e: Backup.BadFile) { backupMessage = e.message ?: "Arquivo inválido."; render("backup"); return }
        val g = parsed.second.size; val b = parsed.third.size
        val msg = "O arquivo tem $g ${if (g == 1) "jogo" else "jogos"} e $b ${if (b == 1) "bolão" else "bolões"}.\n\n" +
            "Juntar: mantém o que já está no aparelho e acrescenta o que falta.\nSubstituir: apaga o que está no aparelho e usa só o arquivo."
        show(AlertDialog.Builder(this).setTitle("Importar backup").setMessage(msg)
            .setPositiveButton("Juntar") { _, _ -> finishImport(text, true) }
            .setNegativeButton("Substituir") { _, _ -> finishImport(text, false) }
            .setNeutralButton("Cancelar", null))
    }

    private fun finishImport(text: String, merge: Boolean) {
        try {
            val s = Backup.apply(this, text, merge)
            backupMessage = "Backup ${if (merge) "juntado" else "restaurado"}: ${s.games} ${if (s.games == 1) "jogo" else "jogos"} e ${s.boloes} ${if (s.boloes == 1) "bolão" else "bolões"} do arquivo."
            if (Settings.notifyOn(this)) Notify.schedule(this)
            Ui.level = Settings.textLevel(this).coerceIn(0, 3)
        } catch (e: Exception) { backupMessage = e.message ?: "Não consegui importar." }
        render("backup")
    }

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192); var total = 0
        while (true) { val n = read(buf); if (n < 0) break; total += n; if (total > max) throw java.io.IOException("arquivo grande demais"); out.write(buf, 0, n) }
        return out.toByteArray()
    }

    // ───────── notifications ─────────

    fun setNotify(on: Boolean) {
        notifyMessage = ""
        if (!on) { Settings.setNotify(this, false); Notify.cancel(this); render("notify"); return }
        if (Notify.needsPermissionPrompt(this)) {
            show(AlertDialog.Builder(this).setTitle("Avisar quando sair o resultado?")
                .setMessage("Depois de cada sorteio, o app mostra uma notificação com o resultado e diz se algum jogo seu premiou.\n\nPara isso o Android vai pedir sua permissão para mostrar notificações. Você pode desligar a qualquer momento.")
                .setPositiveButton("Continuar") { _, _ -> permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                .setNegativeButton("Agora não", null))
        } else enableNotify()
    }

    private fun enableNotify() {
        if (!Notify.canPost(this)) {
            notifyMessage = "As notificações do Vai Tentar? estão bloqueadas no Android. Toque em “Abrir configurações de notificação” para liberar."
            render("notify"); return
        }
        Notify.ensureChannel(this); Notify.markCurrentAsSeen(this)
        Settings.setNotify(this, true); Notify.schedule(this)
        notifyMessage = "Avisos ligados. O app confere os resultados depois do horário dos sorteios."
        render("notify")
    }

    fun openNotificationSettings() {
        val i = if (Build.VERSION.SDK_INT >= 26) Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, packageName)
        else Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
        try { startActivity(i) } catch (e: Exception) { toast("Não consegui abrir as configurações") }
    }

    fun sendTestNotification() {
        if (!Notify.canPost(this)) { notifyMessage = "Ligue os avisos e libere a permissão primeiro."; render("notify"); return }
        notifyMessage = "Buscando o último resultado…"; render("test")
        io.execute {
            val lot = Lotteries.current
            val notices = Notify.check(this, true, lot)
            Notify.post(this, notices)
            main.post {
                notifyMessage = if (notices.isEmpty()) "Não consegui buscar o resultado agora. Confira a internet e tente de novo."
                else "Aviso de teste enviado. Veja a barra de notificações."
                render("test")
            }
        }
    }

    // ───────── data card ─────────

    /** Card with the data range, last-update date and the "Atualizar" button (current lottery). */
    fun dataCard(): View {
        val c = this
        val lot = Lotteries.current
        val data = DrawStore.of(lot)
        val ds = data.draws
        val card = Ui.card(c, focusable = false)
        val first = ds.firstOrNull(); val last = ds.lastOrNull()
        card.addView(Ui.text(c, "Dados oficiais da Caixa · ${lot.name}", 20f, Ui.FG, true))
        val range = if (first != null && last != null) "Concursos ${first.number} a ${last.number} (${first.date} a ${last.date}), ${Ui.int(ds.size)} sorteios." else "Sem dados."
        val upd = if (data.lastUpdatedMs > 0) "Atualizado em " + SimpleDateFormat("dd/MM/yyyy 'às' HH:mm", Ui.ptBR).format(Date(data.lastUpdatedMs)) + "."
        else "Usando a cópia que vem no app, baixada em ${data.snapshotDate}. Toque em Atualizar para buscar os resultados mais novos."
        val info = Ui.text(c, "$range\n$upd", 18f, Ui.MUTED).apply { isFocusable = true; contentDescription = "Dados oficiais da Caixa, ${lot.name}. $range $upd"; background = Ui.focusDrawable(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT, 8f, 0f); setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4)) }
        card.addView(info, Ui.lp(-1, -2, 4))
        if (updateMessage.isNotEmpty()) {
            card.addView(Ui.text(c, updateMessage, 18f, Ui.ACCENT, true).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }, Ui.lp(-1, -2, 6))
        }
        card.addView(Ui.button(c, if (updating) "Atualizando…" else "Atualizar", true) { update() }.apply { isEnabled = !updating; tag = "update" }, Ui.lp(-1, -2, 10))
        return card
    }
}
