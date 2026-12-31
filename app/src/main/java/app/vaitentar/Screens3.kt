package app.vaitentar

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import kotlin.math.max
import kotlin.math.min

// ───────────────────────────── Fechamentos (1.4) ─────────────────────────────

internal fun prizeLabel(lot: Lottery, m: Int): String {
    val n = lot.tierName(m)
    return if (n == null || n.endsWith("acertos")) "$m acertos" else n
}

internal fun conditionText(lot: Lottery, t: Int, n: Int): String =
    if (t == lot.drawn) "os ${lot.drawn} números sorteados estiverem entre os seus $n" else "pelo menos $t dos ${lot.drawn} números sorteados estiverem entre os seus $n"

/** A grid of 1..pool; tapping a ball calls onTap. */
internal fun numberGrid(act: MainActivity, lot: Lottery, picked: Set<Int>, onTap: (Int) -> Unit): View {
    val c = act
    val col = column(act)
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
                setOnClickListener { onTap(num) }
            })
        }
        col.addView(row, Ui.lp(-1, -2, if (r == 0) 10 else 0))
    }
    return col
}

class FechamentoScreen(act: MainActivity) : Screen(act) {
    override val title = "Fechamento"
    private val lot = Lotteries.current
    private var m = Fechamentos.prizes(lot).first()
    private var t = Fechamentos.conditions(lot, m).first()
    private val picked = sortedSetOf<Int>()
    override val initialFocusTag: String? get() = "prize:$m"

    private fun choiceRow(items: List<Pair<String, Boolean>>, desc: (Int) -> String, tagOf: (Int) -> String, onPick: (Int) -> Unit): View {
        val flow = FlowLayout(act)
        items.forEachIndexed { i, (label, on) ->
            val b = Ui.button(act, label, on, 20f) { onPick(i) }.apply {
                tag = tagOf(i); contentDescription = desc(i) + if (on) ", escolhido" else ""
                layoutParams = android.view.ViewGroup.MarginLayoutParams(-2, -2).apply { setMargins(0, Ui.dp(4), Ui.dp(8), Ui.dp(4)) }
            }
            flow.addView(b)
        }
        return flow
    }

    override fun build(): View {
        val c = act
        val col = column(act)
        col.addView(Ui.title(c, "${lot.name}: $title"))
        col.addView(note(act, "Você escolhe vários números e o app monta alguns jogos que, juntos, garantem um acerto mínimo SE uma condição acontecer. " +
            "Isso não aumenta a chance do prêmio principal por real gasto: é só uma forma organizada de distribuir os mesmos jogos.", "Como funciona"))

        val prizes = Fechamentos.prizes(lot)
        col.addView(Ui.text(c, "1. Qual acerto você quer garantir?", 22f, Ui.FG, true).apply { setPadding(0, Ui.dp(14), 0, 0); Ui.accessibilityHeading(this) })
        col.addView(choiceRow(prizes.map { prizeLabel(lot, it) to (it == m) }, { "Garantir ${prizeLabel(lot, prizes[it])}, ${prizes[it]} acertos" }, { "prize:${prizes[it]}" }) {
            m = prizes[it]
            val ts = Fechamentos.conditions(lot, m)
            if (t !in ts) t = ts.first()
            act.render("prize:$m")
        })

        val ts = Fechamentos.conditions(lot, m)
        col.addView(Ui.text(c, "2. Condição para a garantia valer", 22f, Ui.FG, true).apply { setPadding(0, Ui.dp(14), 0, 0); Ui.accessibilityHeading(this) })
        if (ts.size > 1) {
            col.addView(Ui.text(c, "Quantos dos ${lot.drawn} sorteados precisam estar entre os seus números? Quanto menos, mais fácil a condição acontecer, mas mais jogos.", 18f, Ui.MUTED))
            col.addView(choiceRow(ts.map { (if (it == lot.drawn) "Todos os $it" else "Pelo menos $it") to (it == t) }, { "Condição: ${if (ts[it] == lot.drawn) "todos os" else "pelo menos"} ${ts[it]} dos ${lot.drawn} sorteados entre os seus números" }, { "cond:${ts[it]}" }) {
                t = ts[it]; act.render("cond:$t")
            })
        } else {
            col.addView(Ui.text(c, "A garantia vale se todos os ${lot.drawn} números sorteados estiverem entre os seus.", 18f, Ui.MUTED))
        }

        val opt = Fechamentos.option(lot, t, m)!!
        val minN = Fechamentos.minN(lot)
        col.addView(Ui.text(c, "3. Escolha os seus números", 22f, Ui.FG, true).apply { setPadding(0, Ui.dp(14), 0, 0); Ui.accessibilityHeading(this) })
        val n = picked.size
        val ok = n in minN..opt.maxN
        val summary = when {
            n < minN -> "Escolhidos: $n. Escolha de $minN a ${opt.maxN} números."
            n > opt.maxN -> "Escolhidos: $n. Para essa garantia o máximo é ${opt.maxN} números (mais que isso daria mais de ${Fechamentos.MAX_GAMES} jogos). Tire alguns."
            else -> "Escolhidos: $n de ${opt.maxN} possíveis."
        }
        val card = Ui.card(c, true, summary).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE; tag = "count" }
        card.addView(Ui.text(c, summary, 20f, if (ok) Ui.ACCENT else Ui.FG, true))
        col.addView(card)
        col.addView(numberGrid(act, lot, picked) { num ->
            if (num in picked) picked.remove(num) else if (picked.size >= Covering.MAX_N) act.toast("O máximo é ${Covering.MAX_N} números") else picked.add(num)
            act.render("n:$num")
        })

        col.addView(Ui.button(c, "Calcular fechamento", true, 24f) {
            act.push(FechamentoResultScreen(act, lot, picked.toIntArray(), t, m))
        }.apply { isEnabled = ok; tag = "calc"; contentDescription = if (ok) "Calcular o fechamento com $n números" else "Calcular fechamento. $summary" }, Ui.lp(-1, -2, 14))
        val r = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        r.addView(Ui.button(c, "Surpresinha", false, 20f) {
            val want = max(minN, picked.size)
            val pool = (1..lot.pool).filter { it !in picked }.shuffled()
            picked.addAll(pool.take(want - picked.size)); act.render("calc")
        }.apply { contentDescription = "Surpresinha: completar com números sorteados até ter $minN" }, Ui.lp(0, -1, 8, 1f).apply { rightMargin = Ui.dp(8) })
        r.addView(Ui.button(c, "Limpar", false, 20f) { picked.clear(); act.render("n:1") }.apply { contentDescription = "Limpar a escolha" }, Ui.lp(0, -1, 8, 1f))
        col.addView(r)
        return col
    }
}

class FechamentoResultScreen(act: MainActivity, private val lot: Lottery, private val picked: IntArray, private val t: Int, private val m: Int) : Screen(act) {
    override val title = "Fechamento"
    private var games: List<IntArray>? = null
    private var verified = false
    private var started = false
    private var showAll = false
    private var saved = false
    override val initialFocusTag: String? get() = if (games == null) null else "saveall"

    private fun start() {
        if (started) return
        started = true
        val spec = Fechamentos.spec(lot, picked.size, t, m)
        act.background({
            val masks = Covering.build(spec)
            val ok = Covering.firstViolation(masks, picked.size, t, m) == -1
            val list = masks.map { Covering.toNumbers(it, picked) }.sortedWith { a, b ->
                var r = 0
                for (i in 0 until min(a.size, b.size)) { r = a[i].compareTo(b[i]); if (r != 0) break }
                r
            }
            list to ok
        }) { (list, ok) ->
            games = list; verified = ok
            if (act.isCurrent(this)) act.render("saveall")
        }
    }

    override fun build(): View {
        val c = act
        start()
        val col = column(act)
        val n = picked.size
        col.addView(Ui.title(c, "${lot.name}: fechamento de $n números"))
        val list = games
        if (list == null) {
            val card = Ui.card(c, true, "Calculando o fechamento. Pode levar alguns segundos.").apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
            card.addView(Ui.text(c, "Calculando…", 26f, Ui.ACCENT, true))
            card.addView(Ui.text(c, "Montando os jogos e conferindo a garantia. Pode levar alguns segundos.", 19f, Ui.MUTED), Ui.lp(-1, -2, 4))
            col.addView(card)
            return col
        }
        val g = list.size
        val unit = lot.costCents(lot.drawn)
        val cost = unit * g
        val prize = prizeLabel(lot, m)
        val sumSpoken = "$g ${if (g == 1) "jogo" else "jogos"} de ${lot.drawn} números. Custo total ${Ui.moneyCents(cost)}."
        val sum = Ui.card(c, true, sumSpoken)
        sum.addView(Ui.text(c, if (g == 1) "1 jogo" else "$g jogos", 36f, Ui.ACCENT, true))
        sum.addView(Ui.text(c, "Custo total ${Ui.moneyCents(cost)}", 26f, Ui.FG, true))
        sum.addView(Ui.text(c, "${Ui.moneyCents(unit)} por jogo de ${lot.drawn} números (preço conferido em ${Lottery.PRICE_CHECKED_ON}).", 17f, Ui.MUTED))
        col.addView(sum)

        val guarantee = "Se ${conditionText(lot, t, n)} números, pelo menos um destes $g jogos acerta ${m} números ou mais (${prize})."
        val gc = Ui.card(c, true, "Garantia. $guarantee ${if (verified) "Conferido em todas as combinações possíveis." else "Atenção: a conferência falhou."}")
        gc.background = Ui.focusDrawable(Color.parseColor("#2A2200"), Ui.ACCENT, 14f, 2f)
        gc.addView(Ui.text(c, "A garantia", 20f, Ui.ACCENT, true))
        gc.addView(Ui.text(c, guarantee, 20f, Ui.FG), Ui.lp(-1, -2, 4))
        gc.addView(Ui.text(c, if (verified) "✓ Conferido: testei todas as ${Ui.int(Covering.count(n, t))} formas de ${if (t == lot.drawn) "os sorteados" else "$t sorteados"} caírem entre os seus $n números." else "Atenção: a conferência falhou. Não confie neste resultado.", 17f, if (verified) Ui.MUTED else Ui.ACCENT), Ui.lp(-1, -2, 6))
        col.addView(gc)

        col.addView(Ui.button(c, if (saved) "Salvos em Meus jogos ✓" else "Salvar os $g jogos em Meus jogos", true, 22f) {
            val doSave = { Games.addAll(act, lot, list); saved = true; act.toast("$g jogos salvos em Meus jogos"); act.render("saveall") }
            if (g > 20) act.confirm("Salvar $g jogos em Meus jogos?", "Salvar") { doSave() } else doSave()
        }.apply { isEnabled = !saved; tag = "saveall"; contentDescription = if (saved) "Os $g jogos já foram salvos" else "Salvar os $g jogos em Meus jogos" }, Ui.lp(-1, -2, 12))

        val pc = Fechamentos.conditionChance(lot, n, t)
        val cc = Ui.card(c, true, "A condição só acontece em ${smartPct(pc)} dos sorteios, ou ${Ui.oneInText(1.0 / pc)}. Fora disso não há garantia nenhuma.")
        cc.addView(Ui.text(c, "Chance da condição acontecer", 18f, Ui.MUTED))
        cc.addView(Ui.text(c, Ui.oneInText(1.0 / pc), 28f, Ui.FG, true))
        cc.addView(Ui.text(c, "ou ${smartPct(pc)} dos sorteios. Se a condição não acontecer, a garantia não vale.", 18f, Ui.MUTED))
        col.addView(cc)

        val senaOne = lot.totalCombinations.toDouble() / g
        col.addView(note(act, "Com esses $g jogos a chance de acertar ${if (lot.tierName(lot.drawn)?.endsWith("acertos") == true) "os ${lot.drawn} números" else "a ${lot.tierLabel(lot.drawn)}"} é ${Ui.oneInText(senaOne)}: exatamente a mesma de quaisquer $g jogos simples, que custam o mesmo (${Ui.moneyCents(cost)}). " +
            "O fechamento não aumenta a chance do prêmio principal por real gasto. Ele só garante um acerto menor quando a condição acontece.", "Sem ilusão"))

        col.addView(Ui.title(c, "Os jogos"))
        val shown = if (showAll) list else list.take(10)
        shown.forEachIndexed { i, nums ->
            val card = Ui.card(c, focusable = false)
            val info = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
            invisibleFocus(info)
            info.setPadding(Ui.dp(4), Ui.dp(2), Ui.dp(4), Ui.dp(2))
            info.addView(Ui.text(c, "Jogo ${i + 1} de $g", 18f, Ui.MUTED, true))
            info.addView(Ui.balls(c, nums, Ui.ballsSize()), Ui.lp(-1, -2, 2))
            info.contentDescription = "Jogo ${i + 1} de $g: ${Ui.spoken(nums)}."
            card.addView(info)
            col.addView(card)
        }
        if (!showAll && g > shown.size) col.addView(Ui.button(c, "Mostrar todos os $g jogos", false, 20f) { showAll = true; act.render("showall") }.apply { tag = "showall" }, Ui.lp(-1, -2, 10))

        val ex = Ui.card(c, true, "Em português claro. Se a condição acontecer, a garantia vale. Se não, nenhum jogo é garantido.")
        ex.addView(Ui.text(c, "Em português claro", 20f, Ui.FG, true))
        ex.addView(Ui.text(c, "Você escolheu $n números. A condição é: ${conditionText(lot, t, n)} números. " +
            "Quando isso acontece, algum destes jogos tem pelo menos $m acertos. Quando não acontece, não existe garantia. " +
            "O app não promete o menor número possível de jogos; promete que a garantia vale, e conferiu isso.", 18f, Ui.MUTED), Ui.lp(-1, -2, 4))
        col.addView(ex)
        return col
    }
}

// ───────────────────────────── Comparador (1.4) ─────────────────────────────

class ComparatorScreen(act: MainActivity) : Screen(act) {
    override val title = "Comparador"
    private val lot = Lotteries.current
    private var n = lot.minPick + 1
    override val initialFocusTag: String? get() = "plus:Números na aposta"

    private fun rowCard(r: Compare.Row, base: Compare.Row, highlight: Boolean = false): View {
        val c = act
        val jogos = if (r.simpleGames == 1L) "1 jogo simples" else "${Ui.int(r.simpleGames)} jogos simples"
        val spoken = StringBuilder("${r.label}. Custo ${Ui.moneyCents(r.costCents)}. ")
        r.tiers.forEach { spoken.append("${lot.tierLabel(it.hits)}: ${Ui.oneInText(it.oneIn)}, ${Compare.timesText(it.times)} um jogo simples, ${Ui.moneyCents(Math.round(it.costPerChanceCents))} por chance. ") }
        val card = Ui.card(c, true, spoken.toString())
        if (highlight) card.background = Ui.focusDrawable(Color.parseColor("#2A2200"), Ui.ACCENT, 14f, 3f)
        card.addView(Ui.text(c, r.label, 21f, Ui.FG, true))
        card.addView(Ui.text(c, Ui.moneyCents(r.costCents), 32f, Ui.ACCENT, true))
        if (r !== base) card.addView(Ui.text(c, if (r.label.startsWith("1 aposta")) "no lugar de $jogos" else if (r.label.startsWith("1 cota")) "sua parte da aposta" else "no mesmo preço da aposta", 16f, Ui.MUTED))
        r.tiers.forEach { tr ->
            val name = tierHeading(lot, tr.hits)
            card.addView(Ui.text(c, "$name: ${if (r.approx && tr.hits != lot.drawn) "cerca de " else ""}${Ui.oneInText(tr.oneIn)}", 19f, Ui.FG, true), Ui.lp(-1, -2, 8))
            card.addView(Ui.text(c, "${Compare.timesText(tr.times)} um jogo simples · ${Ui.moneyCents(Math.round(tr.costPerChanceCents))} por chance", 16f, Ui.MUTED))
        }
        return card
    }

    override fun build(): View {
        val c = act
        val col = column(act)
        col.addView(Ui.title(c, "${lot.name}: $title"))
        col.addView(note(act, "Comparação com as contas exatas da loteria e os preços do app. Na faixa principal, gastar o dobro dá exatamente o dobro da chance: o custo por chance nunca melhora.", "O que esta tela mostra"))
        val label = "Números na aposta"
        col.addView(Ui.stepper(c, label, n, lot.minPick + 1, lot.maxPick, "números") { n = it; act.render("plus:$label") })

        val single = Compare.single(lot)
        val bet = Compare.bet(lot, n)
        val sg = Compare.simpleGames(lot, lot.simpleBets(n), "${Ui.int(lot.simpleBets(n))} jogos simples")
        val cotas = Compare.cotasFor(lot, n)
        val cota = if (cotas >= 2) Compare.cota(lot, n, cotas) else null

        val cards = listOfNotNull(rowCard(single, single), rowCard(sg, single), rowCard(bet, single, true), cota?.let { rowCard(it, single) })
        if (Ui.screenWidthDp >= 800) {
            cards.chunked(2).forEach { pair ->
                val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
                pair.forEachIndexed { i, v ->
                    (v.layoutParams as LinearLayout.LayoutParams).topMargin = 0
                    row.addView(v, Ui.lp(0, -1, 0, 1f).apply { if (i == 0) rightMargin = Ui.dp(12) })
                }
                col.addView(row, Ui.lp(-1, -2, 10))
            }
        } else cards.forEach { col.addView(it) }

        col.addView(note(act, "Custo por chance: quanto você paga para cada “uma vez” a chance de um jogo simples. Na ${lot.tierLabel(lot.drawn)} é sempre ${Ui.moneyCents(lot.basePriceCents)}, em qualquer aposta. " +
            "Nas faixas menores a aposta com mais números parece pior por real porque, quando acerta, costuma levar vários prêmios de uma vez; somando todos os prêmios esperados, o valor por real é igual ao do jogo simples. " +
            "Os “jogos simples” aqui são jogos diferentes, e as faixas menores são aproximadas. A cota de bolão não inclui a tarifa da casa lotérica.", "Como ler"))

        col.addView(Ui.title(c, "Todas as apostas, de ${lot.minPick} a ${lot.maxPick} números"))
        for (k in lot.minPick..lot.maxPick) {
            val r = Compare.bet(lot, k)
            val top = r.tiers.first(); val low = r.tiers.last()
            val spoken = "$k números: ${Ui.moneyCents(r.costCents)}, ${Ui.int(r.simpleGames)} jogos simples. ${tierHeading(lot, top.hits)}: ${Ui.oneInText(top.oneIn)}, ${Compare.timesText(top.times)} um jogo simples. ${tierHeading(lot, low.hits)}: ${Ui.oneInText(low.oneIn)}, ${Compare.timesText(low.times)}."
            val row = Ui.card(c, true, spoken)
            if (k == n) row.background = Ui.focusDrawable(Color.parseColor("#2A2200"), Ui.ACCENT, 14f, 3f)
            row.addView(Ui.text(c, "$k números · ${Ui.moneyCents(r.costCents)}", 21f, Ui.FG, true))
            row.addView(Ui.text(c, "${tierHeading(lot, top.hits)}: ${Ui.oneInText(top.oneIn)} (${Compare.timesText(top.times)})\n${tierHeading(lot, low.hits)}: ${Ui.oneInText(low.oneIn)} (${Compare.timesText(low.times)})", 18f, Ui.MUTED))
            col.addView(row)
        }
        return col
    }
}
