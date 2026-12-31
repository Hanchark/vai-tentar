package app.vaitentar

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

internal fun smartPct(p: Double): String {
    val v = p * 100
    if (v <= 0) return "0%"
    val digits = if (v >= 1) 2 else min(8, ceil(-log10(v)).toInt() + 1)
    return Ui.pct(v, digits)
}

internal fun invisibleFocus(v: View) {
    v.isFocusable = true
    v.background = Ui.focusDrawable(Color.TRANSPARENT, Color.TRANSPARENT, 8f, 0f)
}

internal fun note(act: MainActivity, text: String, head: String = "Sem ilusão"): View {
    val card = Ui.card(act, true, "$head. $text")
    card.background = Ui.focusDrawable(Color.parseColor("#2A2200"), Ui.ACCENT, 14f, 2f)
    card.addView(Ui.text(act, head, 20f, Ui.ACCENT, true))
    card.addView(Ui.text(act, text, 19f, Ui.FG), Ui.lp(-1, -2, 4))
    return card
}

internal fun tierHeading(lot: Lottery, hits: Int): String {
    val n = lot.tierName(hits)
    return if (n == null || n.endsWith("acertos")) "$hits acertos" else "$n · $hits acertos"
}

internal fun column(act: MainActivity) = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }

/** Lines like "Quina: 41 ganhadores, R$ 38.160,32 cada." for a draw. */
internal fun prizeLines(lot: Lottery, d: Draw): List<String> = lot.prizeHits.mapIndexed { i, h ->
    val w = d.winnersOf(i)
    val name = lot.tierLabel(h)
    if (i == 0 && w == 0) "Ninguém acertou ${if (lot.tierName(h)?.endsWith("acertos") == true) "os $h números" else "a $name"}: o prêmio acumulou."
    else if (w == 0) "$name: ninguém acertou."
    else "$name: ${Ui.int(w)} ${if (w == 1) "ganhador" else "ganhadores"}, ${Ui.money(d.prizeOf(i))} cada."
}

// ───────────────────────────── Home ─────────────────────────────

class HomeScreen(act: MainActivity) : Screen(act) {
    override val title = "Vai Tentar?"
    override val isHome get() = true
    private val lot get() = Lotteries.current

    override fun headerExtra(): View? {
        if (Ui.screenWidthDp < 800) return null
        return lotteryButton().apply { tag = "lotteryBtn" }
    }

    private fun lotteryButton(): View = Ui.button(act, "Loteria: ${lot.name}  ▸", false, 20f) { act.push(LotterySelectScreen(act)) }.apply {
        contentDescription = "Trocar de loteria. Agora: ${lot.name}."
        minHeight = Ui.sdp(52f); minimumHeight = Ui.sdp(52f)
    }

    override fun build(): View {
        val c = act
        val wide = Ui.screenWidthDp >= 800
        val rootRow = LinearLayout(c).apply { orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL }
        val left = column(act)
        val right = column(act)

        val menu = column(act)
        fun item(label: String, sub: String, primary: Boolean = false, s: () -> Screen) {
            val b = Ui.button(c, label, primary, if (wide) 26f else 22f) { act.push(s()) }.apply {
                contentDescription = "$label. $sub"; tag = "menu:$label"
                if (!wide) { minHeight = Ui.sdp(56f); minimumHeight = Ui.sdp(56f); setPadding(Ui.dp(14), Ui.dp(6), Ui.dp(14), Ui.dp(6)) }
            }
            menu.addView(b, Ui.lp(-1, -2, if (wide) 10 else 8))
        }
        // two small buttons side by side keep the whole menu on one phone screen
        fun pair(a: Triple<String, String, () -> Screen>, b: Triple<String, String, () -> Screen>) {
            val btns = listOf(a, b).map { (label, sub, s) ->
                Ui.button(c, label, false, if (wide) 24f else 20f) { act.push(s()) }.apply {
                    contentDescription = "$label. $sub"; tag = "menu:$label"
                    setPadding(Ui.dp(8), Ui.dp(6), Ui.dp(8), Ui.dp(6))
                    if (!wide) { minHeight = Ui.sdp(56f); minimumHeight = Ui.sdp(56f) }
                }
            }
            // each half must fit its label on one line; otherwise (very large text) the two buttons go one under the other
            val half = if (wide) (Ui.dp(Ui.screenWidthDp.toFloat()) / 2 - Ui.dp(120f)) / 2 else (Ui.dp(Ui.screenWidthDp.toFloat()) - Ui.dp(48f)) / 2
            val fits = btns.all { it.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED); it.measuredWidth <= half }
            if (fits) {
                val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
                btns.forEachIndexed { i, btn -> row.addView(btn, Ui.lp(0, -1, 0, 1f).apply { if (i == 0) rightMargin = Ui.dp(8) }) }
                menu.addView(row, Ui.lp(-1, -2, if (wide) 10 else 8))
            } else btns.forEach { menu.addView(it, Ui.lp(-1, -2, if (wide) 10 else 8)) }
        }
        item("Probabilidades", "Chance de ganhar e preço da aposta", true) { OddsScreen(act) }
        item("Estatísticas", "Números que mais saíram e mais atrasados") { StatsScreen(act) }
        item("Meus jogos", "Salvar apostas e conferir os acertos") { GamesScreen(act) }
        pair(Triple("Gerador", "Sortear jogos para se divertir") { GeneratorScreen(act) }, Triple("Bolão", "Dividir o custo e o prêmio de um bolão") { BolaoListScreen(act) })
        pair(Triple("Fechamentos", "Montar jogos que garantem um acerto mínimo") { FechamentoScreen(act) }, Triple("Comparador", "Comparar custo e chance das apostas") { ComparatorScreen(act) })

        val gs = gamesSummary()
        if (wide) {
            left.addView(resultCard(false))
            left.addView(act.dataCard())
            right.addView(menu)
            if (gs != null) right.addView(gs)
            rootRow.addView(left, Ui.lp(0, -2, 0, 1f))
            rootRow.addView(View(c), Ui.lp(Ui.dp(20), 1))
            rootRow.addView(right, Ui.lp(0, -2, 0, 1f))
        } else {
            rootRow.addView(lotteryButton().apply { tag = "lotteryBtn" }, Ui.lp(-1, -2, 4))
            rootRow.addView(resultCard(true))
            rootRow.addView(menu)
            if (gs != null) rootRow.addView(gs)
            rootRow.addView(act.dataCard())
        }
        return rootRow
    }

    /** compact = phone: one title line, the balls and one summary line; tap for the full result. */
    private fun resultCard(compact: Boolean): View {
        val c = act
        val data = DrawStore.cur
        val d = data.latest ?: return Ui.card(c).apply { addView(Ui.text(c, "Sem resultados. Toque em Atualizar.", 20f)) }
        val lines = prizeLines(lot, d)
        val nx = data.next
        val nextLine = if (nx != null && nx.date.isNotEmpty() && nx.number == d.number + 1)
            "Próximo sorteio: ${nx.date} (concurso ${nx.number}). Prêmio estimado: ${Ui.money(nx.estimate)}." else null
        val spoken = "Último resultado da ${lot.name}. Concurso ${d.number}, ${d.date}. Números sorteados: ${Ui.spoken(d.nums)}. ${lines.joinToString(" ")} ${nextLine ?: ""}"
        val card = Ui.card(c, true, spoken + if (compact) " Toque para ver os detalhes." else "")
        card.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), Ui.dp(10))
        if (!compact) card.addView(Ui.text(c, "${lot.name.uppercase()} · ÚLTIMO RESULTADO", 16f, Ui.MUTED, true))
        card.addView(Ui.text(c, if (compact) "Último: concurso ${d.number} · ${d.date.take(5)}" else "Concurso ${d.number} · ${d.date}", if (compact) 19f else 24f, Ui.FG, true))
        val f = 1f + (Ui.scale - 1f) * 0.4f
        val wide = Ui.screenWidthDp >= 800
        val perRow = if (lot.drawn > 8) 8 else lot.drawn
        val size = if (wide) min(60f * f, ((Ui.screenWidthDp - 96 - 20) / 2f - 40f) / perRow - 6f)
                   else min(46f * f, (Ui.screenWidthDp - 32f - 8f - 28f) / perRow - 6f).coerceAtLeast(34f)
        card.addView(Ui.balls(c, d.nums, size), Ui.lp(-1, -2, 4))
        if (compact) {
            val short = (if (d.winnersOf(0) == 0) "Acumulou! " else "${Ui.int(d.winnersOf(0))} ${if (d.winnersOf(0) == 1) "ganhador" else "ganhadores"}. ") +
                (if (nx != null && nx.number == d.number + 1 && nx.estimate > 0) "Próx.: ${nx.date.take(5)} · ${Ui.moneyShort(nx.estimate)}" else "")
            card.addView(Ui.text(c, short.trim(), 17f, Ui.ACCENT, true), Ui.lp(-1, -2, 2))
            card.isClickable = true
            card.setOnClickListener { act.push(ResultScreen(act)) }
        } else {
            lines.forEachIndexed { i, s -> card.addView(Ui.text(c, s, 19f, if (i == 0) Ui.ACCENT else Ui.FG, i == 0), Ui.lp(-1, -2, if (i == 0) 8 else 2)) }
            if (nextLine != null) card.addView(Ui.text(c, nextLine, 19f, Ui.MUTED), Ui.lp(-1, -2, 8))
        }
        return card
    }

    private fun gamesSummary(): View? {
        val c = act
        val games = Games.list(c, lot)
        val d = DrawStore.cur.latest
        if (games.isEmpty() || d == null) return null
        val best = games.map { Games.check(it, d) }.maxByOrNull { it.count }!!
        val msg = "Você tem ${games.size} ${if (games.size == 1) "jogo salvo" else "jogos salvos"} da ${lot.name}. No concurso ${d.number}, o melhor foi: ${best.title.lowercase()}."
        val card = Ui.card(c, true, "Meus jogos. $msg Toque para abrir.")
        card.isClickable = true
        card.addView(Ui.text(c, "Meus jogos no último sorteio", 20f, Ui.FG, true))
        card.addView(Ui.text(c, msg, 19f, if (best.wins) Ui.ACCENT else Ui.MUTED), Ui.lp(-1, -2, 4))
        card.setOnClickListener { act.push(GamesScreen(act)) }
        return card
    }
}

class LotterySelectScreen(act: MainActivity) : Screen(act) {
    override val title = "Escolher loteria"
    override val initialFocusTag get() = "lot:${Lotteries.current.id}"

    override fun build(): View {
        val c = act
        val col = column(act)
        col.addView(Ui.title(c, title))
        col.addView(Ui.text(c, "Cada loteria tem suas próprias regras, preços, estatísticas, jogos e gerador.", 19f, Ui.MUTED))
        for (l in Lotteries.all) {
            val sel = l == Lotteries.current
            val last = DrawStore.of(l).latest
            val desc = "${l.name}. Aposta de ${l.minPick} a ${l.maxPick} números, de 1 a ${l.pool}; sorteiam ${l.drawn}. Aposta simples ${Ui.moneyCents(l.basePriceCents)}." +
                (if (last != null) " Último concurso: ${last.number}." else "") + if (sel) " Em uso." else ""
            val card = Ui.card(c, true, desc)
            card.isClickable = true; card.tag = "lot:${l.id}"
            card.background = Ui.focusDrawable(if (sel) Color.parseColor("#2A2200") else Ui.CARD, if (sel) Ui.ACCENT else Ui.EDGE, 14f, if (sel) 3f else 2f)
            val head = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val dot = View(c).apply { background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(l.color); setStroke(Ui.dp(2f), Ui.FG) } }
            head.addView(dot, Ui.lp(Ui.sdp(30f), Ui.sdp(30f)).apply { rightMargin = Ui.dp(12) })
            head.addView(Ui.text(c, l.name, 28f, Ui.FG, true), Ui.lp(0, -2, 0, 1f))
            card.addView(head)
            if (sel) card.addView(Ui.text(c, "✓ EM USO", 18f, Ui.ACCENT, true))
            card.addView(Ui.text(c, "Escolha de ${l.minPick} a ${l.maxPick} números (de 1 a ${l.pool}), saem ${l.drawn}.", 19f, Ui.FG), Ui.lp(-1, -2, 6))
            card.addView(Ui.text(c, "Aposta simples: ${Ui.moneyCents(l.basePriceCents)} · prêmios de ${l.minHits} a ${l.drawn} acertos", 18f, Ui.MUTED))
            if (last != null) card.addView(Ui.text(c, "Último resultado: concurso ${last.number}, ${last.date}", 18f, Ui.MUTED))
            card.setOnClickListener { Settings.saveCurrentLottery(act, l); act.toast("${l.name} escolhida"); act.pop() }
            col.addView(card)
        }
        return col
    }
}

class ResultScreen(act: MainActivity) : Screen(act) {
    override val title = "Último resultado"
    override fun build(): View {
        val c = act
        val lot = Lotteries.current
        val data = DrawStore.cur
        val col = column(act)
        col.addView(Ui.title(c, "${lot.name}: $title"))
        val d = data.latest ?: return col.also { it.addView(Ui.text(c, "Sem resultados.", 20f)) }
        val lines = prizeLines(lot, d)
        val card = Ui.card(c, true, "Concurso ${d.number}, ${d.date}. Números: ${Ui.spoken(d.nums)}. ${lines.joinToString(" ")}")
        card.addView(Ui.text(c, "Concurso ${d.number} · ${d.date}", 26f, Ui.FG, true))
        card.addView(Ui.balls(c, d.nums, 60f * (1f + (Ui.scale - 1f) * 0.4f)), Ui.lp(-1, -2, 8))
        lines.forEachIndexed { i, s -> card.addView(Ui.text(c, s, 20f, if (i == 0) Ui.ACCENT else Ui.FG, i == 0), Ui.lp(-1, -2, if (i == 0) 10 else 4)) }
        col.addView(card)
        val nx = data.next
        if (nx != null && nx.date.isNotEmpty() && nx.number == d.number + 1) {
            val t = "Próximo sorteio: ${nx.date} (concurso ${nx.number}). Prêmio estimado: ${Ui.money(nx.estimate)}."
            col.addView(Ui.card(c, true, t).apply { addView(Ui.text(c, t, 20f, Ui.FG)) })
        }
        col.addView(act.dataCard())
        return col
    }
}

// ───────────────────────────── Probabilidades ─────────────────────────────

class OddsScreen(act: MainActivity) : Screen(act) {
    override val title = "Probabilidades"
    private val lot = Lotteries.current
    private var n = lot.minPick

    override fun build(): View {
        val c = act
        val col = column(act)
        col.addView(Ui.title(c, "${lot.name}: $title"))
        col.addView(note(act, "Cada sorteio é independente. Nenhum número, estatística ou sistema aumenta a chance de ganhar. Marcar mais números aumenta a chance, mas o preço sobe na mesma proporção."))
        val label = "Quantos números na aposta?"
        col.addView(Ui.stepper(c, label, n, lot.minPick, lot.maxPick, "números") { n = it; act.render("plus:$label") })

        val simples = lot.simpleBets(n)
        val cost = Ui.card(c, true, "Custo da aposta de $n números: ${Ui.moneyCents(lot.costCents(n))}. Equivale a $simples ${if (simples == 1L) "aposta simples" else "apostas simples"}.")
        cost.addView(Ui.text(c, "Custo da aposta", 20f, Ui.MUTED))
        cost.addView(Ui.text(c, Ui.moneyCents(lot.costCents(n)), 40f, Ui.ACCENT, true))
        cost.addView(Ui.text(c, (if (simples == 1L) "1 aposta simples" else "${Ui.int(simples)} apostas simples de ${lot.drawn} números") +
            ". Preço oficial: ${Ui.moneyCents(lot.basePriceCents)} por aposta simples, conferido em ${Lottery.PRICE_CHECKED_ON} em loterias.caixa.gov.br.", 18f, Ui.MUTED))
        col.addView(cost)

        for (hits in lot.prizeHits) {
            val x = lot.oneIn(n, hits)
            val p = lot.probability(n, hits)
            val name = tierHeading(lot, hits)
            val card = Ui.card(c, true, "$name com $n números: chance de ${Ui.oneInText(x)}, ou ${smartPct(p)}.")
            card.addView(Ui.text(c, name, 20f, Ui.MUTED))
            card.addView(Ui.text(c, Ui.oneInText(x), 30f, Ui.FG, true))
            card.addView(Ui.text(c, "ou ${smartPct(p)} de chance", 18f, Ui.MUTED))
            col.addView(card)
        }

        col.addView(Ui.title(c, "Tabela de ${lot.minPick} a ${lot.maxPick} números"))
        for (k in lot.minPick..lot.maxPick) {
            val parts = lot.prizeHits.map { h -> "${lot.tierLabel(h)} ${Ui.oneInText(lot.oneIn(k, h))}" }
            val row = Ui.card(c, true, "$k números: ${Ui.moneyCents(lot.costCents(k))}. ${parts.joinToString(". ")}.")
            if (k == n) row.background = Ui.focusDrawable(Color.parseColor("#2A2200"), Ui.ACCENT, 14f, 3f)
            row.addView(Ui.text(c, "$k números · ${Ui.moneyCents(lot.costCents(k))}", 21f, Ui.FG, true))
            row.addView(Ui.text(c, parts.joinToString("\n"), 18f, Ui.MUTED))
            col.addView(row)
        }
        return col
    }
}

// ───────────────────────────── Estatísticas ─────────────────────────────

class StatsScreen(act: MainActivity) : Screen(act) {
    override val title = "Estatísticas"
    private val lot = Lotteries.current
    private var period = 0
    private var showAll = false

    override fun build(): View {
        val c = act
        val all = DrawStore.of(lot).draws
        val periodList = when (period) { 1 -> all.takeLast(500); 2 -> all.takeLast(100); else -> all }
        val st = Stats(lot, periodList, all)
        val col = column(act)
        col.addView(Ui.title(c, "${lot.name}: $title"))
        col.addView(note(act, "Estas contas descrevem o passado. Cada sorteio é independente: número “atrasado” ou “quente” não tem mais chance de sair."))

        col.addView(Ui.text(c, "Período analisado", 20f, Ui.MUTED).apply { setPadding(0, Ui.dp(12), 0, 0) })
        val narrow = Ui.screenWidthDp < 600 && Ui.scale > 1.3f
        val sel = LinearLayout(c).apply { orientation = if (narrow) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL }
        listOf("Todos", "Últimos 500", "Últimos 100").forEachIndexed { i, l ->
            val b = Ui.button(c, l, period == i, 18f) { period = i; act.render("period$i") }.apply {
                tag = "period$i"; contentDescription = "$l${if (period == i) ", selecionado" else ""}"
            }
            sel.addView(b, if (narrow) Ui.lp(-1, -2, 6) else Ui.lp(0, -1, 6, 1f).apply { rightMargin = Ui.dp(8) })
        }
        col.addView(sel)
        col.addView(Ui.text(c, "Analisando ${Ui.int(st.total)} sorteios.", 18f, Ui.MUTED).apply { setPadding(0, Ui.dp(8), 0, 0) })

        col.addView(Ui.title(c, "Números que mais saíram"))
        col.addView(Ui.text(c, "Barra: quantas vezes saiu. Traço branco: o esperado se fosse puro acaso.", 17f, Ui.MUTED))
        val freq = st.mostFrequent
        val shown = if (showAll) freq else freq.take(10)
        val maxCount = max(1, freq.first().count)
        val expectedCount = st.total * lot.drawn.toDouble() / lot.pool
        for (s in shown) {
            col.addView(numberRow(s.number, (s.count.toFloat() / maxCount), (expectedCount / maxCount).toFloat(),
                "${Ui.int(s.count)} vezes · ${Ui.pct(s.percent)}",
                "Número ${s.number}: saiu ${s.count} vezes, ${Ui.pct(s.percent)} dos sorteios. Esperado ao acaso: cerca de ${Ui.int(Math.round(expectedCount).toInt())} vezes."))
        }
        col.addView(Ui.button(c, if (showAll) "Mostrar só os 10 primeiros" else "Ver os ${lot.pool} números", false, 20f) { showAll = !showAll; act.render("showAll") }.apply { tag = "showAll" }, Ui.lp(-1, -2, 10))

        col.addView(Ui.title(c, "Números mais atrasados"))
        col.addView(Ui.text(c, "Quantos concursos se passaram desde a última vez que saiu (sempre sobre todos os sorteios).", 17f, Ui.MUTED))
        val od = st.mostOverdue.take(10)
        val maxOd = max(1, od.first().sinceLast)
        for (s in od) {
            val t = if (s.sinceLast == 0) "saiu no último concurso" else "${Ui.int(s.sinceLast)} concursos sem sair"
            col.addView(numberRow(s.number, s.sinceLast.toFloat() / maxOd, -1f, "$t · recorde: ${Ui.int(s.maxGap)}",
                "Número ${s.number}: $t. Maior atraso da história: ${s.maxGap} concursos."))
        }

        col.addView(Ui.title(c, "Pares e ímpares"))
        col.addView(Ui.text(c, "Quantos números pares saíram em cada sorteio. Traço branco: o esperado ao acaso.", 17f, Ui.MUTED))
        val maxEo = max(st.evenOdd.maxOf { it.percent }, st.evenOdd.maxOf { it.expected }).coerceAtLeast(1.0)
        for (b in st.evenOdd) col.addView(bucketRow(b, maxEo))

        col.addView(Ui.title(c, "Soma dos ${lot.drawn} números"))
        col.addView(Ui.text(c, "Soma média: ${String.format(Ui.ptBR, "%.1f", st.averageSum)} (ao acaso, a média é ${String.format(Ui.ptBR, "%.1f", st.expectedAverageSum)}). Traço branco: o esperado ao acaso.", 17f, Ui.MUTED))
        val maxSum = max(st.sums.maxOf { it.percent }, st.sums.maxOf { it.expected }).coerceAtLeast(1.0)
        for (b in st.sums) col.addView(bucketRow(b, maxSum))

        col.addView(act.dataCard())
        return col
    }

    private fun numberRow(n: Int, frac: Float, exp: Float, label: String, desc: String): View {
        val c = act
        val row = Ui.card(c, true, desc).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(Ui.ball(c, n, Ui.ballsSize() * 0.95f))
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
        col.addView(Ui.text(c, label, 19f, Ui.FG, true))
        col.addView(BarView(c, frac, exp), Ui.lp(-1, -2, 4))
        row.addView(col, Ui.lp(0, -2, 0, 1f).apply { leftMargin = Ui.dp(10) })
        return row
    }

    private fun bucketRow(b: Bucket, maxPct: Double): View {
        val c = act
        val desc = "${b.label}: ${Ui.pct(b.percent)} dos sorteios, ${b.count} vezes. Esperado ao acaso: ${Ui.pct(b.expected)}."
        val row = Ui.card(c, true, desc)
        row.addView(Ui.text(c, b.label, 20f, Ui.FG, true))
        row.addView(BarView(c, (b.percent / maxPct).toFloat(), (b.expected / maxPct).toFloat()), Ui.lp(-1, -2, 4))
        row.addView(Ui.text(c, "Saiu em ${Ui.pct(b.percent)} (${Ui.int(b.count)}). Esperado: ${Ui.pct(b.expected)}", 18f, Ui.MUTED), Ui.lp(-1, -2, 4))
        return row
    }
}

// ───────────────────────────── Meus jogos ─────────────────────────────

class GamesScreen(act: MainActivity) : Screen(act) {
    override val title = "Meus jogos"
    override val initialFocusTag get() = "new"
    private val lot = Lotteries.current
    private var target: Int? = null // null = latest

    private fun draw(): Draw? = target?.let { DrawStore.of(lot).byNumber(it) } ?: DrawStore.of(lot).latest

    override fun build(): View {
        val c = act
        val col = column(act)
        col.addView(Ui.title(c, "${lot.name}: $title"))
        val d = draw()
        val games = Games.list(c, lot)

        if (d != null) {
            val card = Ui.card(c, true, "Conferindo com o concurso ${d.number}, ${d.date}. Números sorteados: ${Ui.spoken(d.nums)}.")
            card.addView(Ui.text(c, "Conferir com o concurso", 18f, Ui.MUTED))
            card.addView(Ui.text(c, "${d.number} · ${d.date}${if (d.number == DrawStore.of(lot).latest?.number) " (o último)" else ""}", 24f, Ui.FG, true))
            card.addView(Ui.balls(c, d.nums, Ui.ballsSize()), Ui.lp(-1, -2, 6))
            col.addView(card)
            val maxN = DrawStore.of(lot).latest?.number ?: d.number
            val r1 = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
            r1.addView(Ui.button(c, "◀ Anterior", false, 20f) { target = max(1, d.number - 1); act.render("prev") }.apply { tag = "prev"; isEnabled = d.number > 1; contentDescription = "Concurso anterior" }, Ui.lp(0, -1, 8, 1f).apply { rightMargin = Ui.dp(8) })
            r1.addView(Ui.button(c, "Próximo ▶", false, 20f) { target = min(maxN, d.number + 1); act.render("next") }.apply { tag = "next"; isEnabled = d.number < maxN; contentDescription = "Próximo concurso" }, Ui.lp(0, -1, 8, 1f))
            col.addView(r1)
            val r2 = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
            r2.addView(Ui.button(c, "Outro número", false, 20f) {
                act.askNumber("Qual concurso? (1 a $maxN)", maxN) { target = it; act.render("prev") }
            }.apply { contentDescription = "Digitar o número de outro concurso" }, Ui.lp(0, -1, 8, 1f).apply { rightMargin = Ui.dp(8) })
            r2.addView(Ui.button(c, "O último", false, 20f) { target = null; act.render("prev") }.apply { contentDescription = "Voltar para o último concurso" }, Ui.lp(0, -1, 8, 1f))
            col.addView(r2)
        }

        col.addView(Ui.button(c, "＋ Novo jogo", true, 24f) { act.push(PickerScreen(act)) }.apply { tag = "new" }, Ui.lp(-1, -2, 16))

        if (games.isEmpty()) {
            col.addView(note(act, "Você ainda não salvou nenhum jogo da ${lot.name}. Toque em “Novo jogo”, ou sorteie jogos no Gerador e salve os que gostar.", "Nada por aqui ainda"))
        }
        games.forEachIndexed { i, g -> col.addView(gameCard(i + 1, g, d)) }
        return col
    }

    private fun gameCard(idx: Int, g: SavedGame, d: Draw?): View {
        val c = act
        val res = d?.let { Games.check(g, it) }
        val card = Ui.card(c, focusable = false)
        val info = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        invisibleFocus(info)
        info.setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4))
        info.addView(Ui.text(c, "Jogo $idx · ${g.nums.size} números · ${Ui.moneyCents(lot.costCents(g.nums.size))}", 20f, Ui.FG, true))
        val hits = res?.hits?.toSet()
        info.addView(Ui.balls(c, g.nums, Ui.ballsSize(), hits), Ui.lp(-1, -2, 4))
        var spoken = "Jogo $idx, ${g.nums.size} números: ${Ui.spoken(g.nums)}."
        if (res != null && d != null) {
            val prize = if (g.nums.size == lot.drawn && res.wins) d.prizeOf(lot.tierIndex(res.count)) else 0.0
            val line = res.title + (if (prize > 0) ". Prêmio nesse concurso: ${Ui.money(prize)}" else "")
            info.addView(Ui.text(c, line, 22f, if (res.wins) Ui.ACCENT else Ui.FG, true).apply { setPadding(0, Ui.dp(4), 0, 0) })
            if (res.hits.isNotEmpty()) info.addView(Ui.text(c, "Números que acertaram: ${res.hits.joinToString(", ")}", 18f, Ui.MUTED))
            spoken += " $line. " + (if (res.hits.isNotEmpty()) "Acertaram: ${Ui.spoken(res.hits)}." else "")
        }
        val h = Games.history(g, DrawStore.of(lot).draws)
        val histLine = "No histórico inteiro, esse jogo teria feito: " + lot.prizeHits.joinToString(", ") { "${lot.tierLabel(it)} ${h[it]}×" } + "."
        info.addView(Ui.text(c, histLine, 17f, Ui.MUTED).apply { setPadding(0, Ui.dp(4), 0, 0) })
        info.contentDescription = "$spoken $histLine"
        card.addView(info)
        card.addView(Ui.button(c, "Excluir jogo $idx", false, 18f) {
            act.confirm("Excluir o jogo $idx (${Ui.spoken(g.nums)})?", "Excluir") { Games.remove(act, g.id); act.toast("Jogo excluído"); act.render("new") }
        }.apply { contentDescription = "Excluir o jogo $idx" }, Ui.lp(-1, -2, 8))
        return card
    }
}

class PickerScreen(act: MainActivity) : Screen(act) {
    override val title = "Novo jogo"
    private val lot = Lotteries.current
    private val picked = sortedSetOf<Int>()

    override fun build(): View {
        val c = act
        val col = column(act)
        col.addView(Ui.title(c, "${lot.name}: $title"))
        val n = picked.size
        val ok = n in lot.minPick..lot.maxPick
        val summary = if (n < lot.minPick) "Escolhidos: $n. Escolha pelo menos ${lot.minPick} (máximo ${lot.maxPick})."
        else "Escolhidos: $n de ${lot.maxPick} · Custo ${Ui.moneyCents(lot.costCents(n))}"
        val card = Ui.card(c, true, summary).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        card.addView(Ui.text(c, summary, 22f, if (ok) Ui.ACCENT else Ui.FG, true))
        if (ok) card.addView(Ui.text(c, "Chance de acertar tudo: ${Ui.oneInText(lot.oneIn(n, lot.drawn))}", 18f, Ui.MUTED))
        col.addView(card)

        val wide = Ui.screenWidthDp >= 700
        val cols = if (wide) 10 else if (lot.pool == 60) 6 else 5
        val avail = Ui.screenWidthDp - (if (Ui.isTv) 96 else 32) - 8
        val cell = min(76f, avail / cols.toFloat() - 6f)
        val rows = (lot.pool + cols - 1) / cols
        for (r in 0 until rows) {
            val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_HORIZONTAL }
            for (k in 1..cols) {
                val num = r * cols + k
                if (num > lot.pool) { row.addView(View(c), Ui.lp(Ui.dp(cell + 6f), 1)); continue }
                val sel = num in picked
                row.addView(Ui.ball(c, num, cell, if (sel) Ui.BallStyle.PICK else Ui.BallStyle.FREE).apply {
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                    isFocusable = true; isClickable = true; tag = "n:$num"
                    contentDescription = "Número $num, ${if (sel) "escolhido" else "não escolhido"}"
                    setOnClickListener {
                        if (sel) picked.remove(num) else if (picked.size >= lot.maxPick) act.toast("O máximo é ${lot.maxPick} números") else picked.add(num)
                        act.render("n:$num")
                    }
                })
            }
            col.addView(row, Ui.lp(-1, -2, if (r == 0) 12 else 0))
        }

        col.addView(Ui.button(c, "Salvar jogo", true, 24f) {
            Games.add(act, lot, picked.toIntArray()); act.toast("Jogo salvo!"); act.pop()
        }.apply { isEnabled = ok; tag = "save"; contentDescription = if (ok) "Salvar jogo com $n números" else "Salvar jogo. Escolha de ${lot.minPick} a ${lot.maxPick} números primeiro." }, Ui.lp(-1, -2, 14))
        val r = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        r.addView(Ui.button(c, "Surpresinha", false, 20f) {
            val want = max(lot.minPick, picked.size)
            val pool = (1..lot.pool).filter { it !in picked }.shuffled()
            picked.addAll(pool.take(want - picked.size)); act.render("save")
        }.apply { contentDescription = "Surpresinha: completar com números sorteados até ter pelo menos ${lot.minPick}" }, Ui.lp(0, -1, 8, 1f).apply { rightMargin = Ui.dp(8) })
        r.addView(Ui.button(c, "Limpar", false, 20f) { picked.clear(); act.render("n:1") }.apply { contentDescription = "Limpar a escolha" }, Ui.lp(0, -1, 8, 1f))
        col.addView(r)
        return col
    }
}

// ───────────────────────────── Gerador ─────────────────────────────

class GeneratorScreen(act: MainActivity) : Screen(act) {
    override val title = "Gerador"
    private val lot = Lotteries.current
    private var count = lot.minPick
    private var games = 3
    private var avoidSeq = false
    private var balance = false
    private var noPast = false
    private var result: List<IntArray> = emptyList()
    private val saved = HashSet<Int>()
    private var msg = ""

    override fun build(): View {
        val c = act
        val col = column(act)
        col.addView(Ui.title(c, "${lot.name}: $title"))
        col.addView(note(act, "O gerador é só diversão, não é estratégia. Todo jogo, bonito ou feio, tem exatamente a mesma chance de sair: ${Ui.oneInText(lot.oneIn(lot.minPick, lot.drawn))} com ${lot.minPick} números.", "Só por diversão"))
        col.addView(Ui.stepper(c, "Números por jogo", count, lot.minPick, lot.maxPick, "números") { count = it; act.render("plus:Números por jogo") })
        col.addView(Ui.stepper(c, "Quantos jogos", games, 1, 10, "jogos") { games = it; act.render("plus:Quantos jogos") })
        col.addView(Ui.text(c, "Filtros (opcionais)", 22f, Ui.FG, true).apply { setPadding(0, Ui.dp(14), 0, 0); Ui.accessibilityHeading(this) })
        val rl = Generator.runLimit(lot)
        col.addView(Ui.toggle(c, "Evitar sequências", "Sem $rl números seguidos, como ${(10..10 + rl - 1).joinToString(", ")}.", avoidSeq) { avoidSeq = it; act.render() }.apply { tag = "f1" })
        col.addView(Ui.toggle(c, "Equilibrar pares e ímpares", "Quantidade parecida de pares e de ímpares.", balance) { balance = it; act.render() }.apply { tag = "f2" })
        col.addView(Ui.toggle(c, "Não repetir sorteio já premiado", "Não deixa sair os ${lot.drawn} números de algum sorteio passado (${Ui.int(DrawStore.of(lot).draws.size)} sorteios).", noPast) { noPast = it; act.render() }.apply { tag = "f3" })

        col.addView(Ui.button(c, "Gerar jogos", true, 26f) {
            val f = GenFilters(avoidSeq, balance, noPast)
            result = Generator.many(lot, games, count, f, DrawStore.of(lot).draws); saved.clear()
            msg = if (result.size < games) "Com esses filtros só consegui gerar ${result.size} ${if (result.size == 1) "jogo diferente" else "jogos diferentes"}. Tente desligar um filtro." else ""
            act.render("generate")
        }.apply { tag = "generate" }, Ui.lp(-1, -2, 16))

        if (msg.isNotEmpty()) col.addView(Ui.text(c, msg, 19f, Ui.ACCENT, true).apply { setPadding(0, Ui.dp(8), 0, 0) })
        if (result.isNotEmpty()) col.addView(Ui.title(c, "Jogos sorteados"))
        result.forEachIndexed { i, g ->
            val card = Ui.card(c, focusable = false)
            val info = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
            invisibleFocus(info)
            info.setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4))
            info.addView(Ui.text(c, "Jogo ${i + 1} · ${g.size} números · ${Ui.moneyCents(lot.costCents(g.size))}", 20f, Ui.FG, true))
            info.addView(Ui.balls(c, g, Ui.ballsSize()), Ui.lp(-1, -2, 4))
            info.contentDescription = "Jogo ${i + 1}, ${g.size} números: ${Ui.spoken(g)}."
            card.addView(info)
            val isSaved = i in saved
            card.addView(Ui.button(c, if (isSaved) "Salvo em Meus jogos ✓" else "Salvar em Meus jogos", false, 20f) {
                Games.add(act, lot, g); saved.add(i); act.toast("Jogo salvo em Meus jogos"); act.render("save$i")
            }.apply { isEnabled = !isSaved; tag = "save$i"; contentDescription = if (isSaved) "Jogo ${i + 1} já salvo" else "Salvar o jogo ${i + 1} em Meus jogos" }, Ui.lp(-1, -2, 8))
            col.addView(card)
        }
        if (result.isNotEmpty()) col.addView(Ui.text(c, "Lembrete: é diversão. Nenhum desses jogos tem mais chance que outro.", 18f, Ui.MUTED).apply { setPadding(0, Ui.dp(12), 0, 0); invisibleFocus(this) })
        return col
    }
}
