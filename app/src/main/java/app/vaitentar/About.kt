package app.vaitentar

import android.app.Activity
import android.app.Dialog
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView

/** 1.5: tela "Sobre o Vai Tentar?" — ícone, nome, versão, descrição e créditos, no visual preto/amarelo do app. */
object AboutCredits {
    val rows = listOf("Ideias" to "Hanchark", "Desenvolvimento" to "Grok Bot")
    const val NAME = "Vai Tentar?"
    const val DESCRIPTION = "Probabilidades, estatísticas, seus jogos, bolões, gerador, fechamentos e comparador de custo e chance " +
        "da Mega-Sena, Lotofácil e Quina, com resultados oficiais da Caixa."
}

private fun alpha(color: Int, a: Int) = (color and 0x00FFFFFF) or (a shl 24)

fun Activity.showAbout(extraInfo: String): Dialog {
    val a = this
    val d = Dialog(a)
    d.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val panel = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(Ui.dp(18), Ui.dp(18), Ui.dp(18), Ui.dp(16))
        background = GradientDrawable().apply { setColor(Ui.CARD); cornerRadius = Ui.dp(18f).toFloat(); setStroke(Ui.dp(2f), Ui.EDGE) }
    }
    // cabe na tela mesmo com letra grande: o conteudo rola e o OK fica sempre visivel
    val maxScroll = a.resources.displayMetrics.heightPixels - Ui.dp(250)
    val scroll = object : ScrollView(a) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            if (measuredHeight > maxScroll) setMeasuredDimension(measuredWidth, maxScroll)
        }
    }
    val about = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
    scroll.addView(about)

    about.addView(ImageView(a).apply {
        setImageDrawable(a.packageManager.getApplicationIcon(a.packageName))
        scaleType = ImageView.ScaleType.FIT_CENTER
        contentDescription = "Ícone do Vai Tentar?"
    }, LinearLayout.LayoutParams(Ui.dp(104), Ui.dp(104)).apply { topMargin = Ui.dp(2) })

    about.addView(Ui.text(a, AboutCredits.NAME, 32f, Ui.FG, true).apply { gravity = Gravity.CENTER },
        LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dp(10) })

    about.addView(Ui.text(a, "v" + BuildConfig.VERSION_NAME, 15f, Ui.ACCENT, true).apply {
        gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            setColor(alpha(Ui.ACCENT, 30)); cornerRadius = Ui.dp(16f).toFloat()
            setStroke(Ui.dp(1f).coerceAtLeast(1), alpha(Ui.ACCENT, 140))
        }
        setPadding(Ui.dp(14), Ui.dp(4), Ui.dp(14), Ui.dp(4))
        contentDescription = "Versão " + BuildConfig.VERSION_NAME
    }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dp(8) })

    about.addView(Ui.text(a, AboutCredits.DESCRIPTION, 19f, Ui.FG).apply { gravity = Gravity.CENTER; setPadding(Ui.dp(4), 0, Ui.dp(4), 0) },
        LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dp(14) })
    if (extraInfo.isNotBlank()) about.addView(Ui.text(a, extraInfo, 16f, Ui.MUTED).apply { gravity = Gravity.CENTER; setPadding(Ui.dp(4), 0, Ui.dp(4), 0) },
        LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dp(8) })

    val credits = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply { setColor(Color.parseColor("#222222")); cornerRadius = Ui.dp(14f).toFloat(); setStroke(Ui.dp(2f), Ui.EDGE) }
        setPadding(Ui.dp(16), Ui.dp(10), Ui.dp(16), Ui.dp(10))
    }
    credits.addView(Ui.text(a, "CRÉDITOS", 13f, Ui.ACCENT, true).apply { letterSpacing = 0.14f; setPadding(0, 0, 0, Ui.dp(4)) })
    AboutCredits.rows.forEachIndexed { i, (k, v) ->
        if (i > 0) credits.addView(View(a).apply { setBackgroundColor(Color.parseColor("#444444")) }, LinearLayout.LayoutParams(-1, Ui.dp(1f).coerceAtLeast(1)))
        val r = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(8), 0, Ui.dp(8)); minimumHeight = Ui.dp(40)
            contentDescription = k + ": " + v
        }
        r.addView(Ui.text(a, k + ":", 18f, Ui.MUTED), LinearLayout.LayoutParams(0, -2, 1f))
        r.addView(Ui.text(a, v, 18f, Ui.FG, true).apply { gravity = Gravity.END })
        credits.addView(r, LinearLayout.LayoutParams(-1, -2))
    }
    about.addView(credits, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dp(16) })

    val upd = Ui.button(a, "Verificar atualização", false, 19f) {
        val ver = runCatching { a.packageManager.getPackageInfo(a.packageName, 0).versionName }.getOrNull() ?: "1.5.1"
        AppUpdater.checkAndPrompt(a, "vai-tentar", "Vai Tentar?", ver)
    }.apply { tag = "aboutUpdate"; contentDescription = "Verificar atualização no GitHub" }
    about.addView(upd, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dp(14) })

    panel.addView(scroll, LinearLayout.LayoutParams(-1, -2))
    val ok = Ui.button(a, "OK", true, 22f) { d.dismiss() }.apply { tag = "aboutOk"; contentDescription = "OK, fechar Sobre" }
    panel.addView(ok, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dp(14) })

    d.setContentView(panel)
    d.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
    val dm = a.resources.displayMetrics
    val land = a.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val w = if (land) minOf((dm.widthPixels * 0.56f).toInt(), Ui.dp(600)) else (dm.widthPixels * 0.92f).toInt()
    d.window?.setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT)
    d.window?.setDimAmount(0.7f)
    d.setOnShowListener { ok.requestFocus() }
    d.show()
    return d
}
