package app.vaitentar

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import kotlin.math.max
import kotlin.math.min

// ───────────────────────────── Bolão ─────────────────────────────

class BolaoListScreen(act: MainActivity) : Screen(act) {
    override val title = "Bolão"
    override val initialFocusTag get() = "newBolao"

    override fun build(): View {
        val c = act
        val col = column(act)
        col.addView(Ui.title(c, "Calculadora de bolão"))
        col.addView(Ui.text(c, "Divida o custo das apostas entre as pessoas e veja quanto cada uma receberia de um prêmio. Os bolões ficam salvos aqui e entram no backup.", 19f, Ui.MUTED))
        col.addView(Ui.button(c, "＋ Novo bolão", true, 24f) { act.push(BolaoScreen(act, null)) }.apply { tag = "newBolao" }, Ui.lp(-1, -2, 14))
        val list = Boloes.all(c).sortedByDescending { it.id }
        if (list.isEmpty()) col.addView(note(act, "Você ainda não criou nenhum bolão. Toque em “Novo bolão” para começar.", "Nada por aqui ainda"))
        for (b in list) {
            val people = "${b.people.size} ${if (b.people.size == 1) "pessoa" else "pessoas"}, ${b.totalShares} cotas"
            val line = "${b.lottery.name} · ${b.games} ${if (b.games == 1) "jogo" else "jogos"} de ${b.picks} números"
            val total = "Custo total ${Ui.moneyCents(b.totalCostCents)}"
            val card = Ui.card(c, true, "Bolão ${b.name}. $line. $people. $total. Toque para abrir.")
            card.isClickable = true
            card.addView(Ui.text(c, b.name, 24f, Ui.FG, true))
            card.addView(Ui.text(c, line, 19f, Ui.MUTED))
            card.addView(Ui.text(c, "$people · $total", 19f, Ui.MUTED))
            card.setOnClickListener { act.push(BolaoScreen(act, b)) }
            col.addView(card)
        }
        return col
    }
}

class BolaoScreen(act: MainActivity, initial: Bolao?) : Screen(act) {
    override val title = "Bolão"
    private val isNew = initial == null
    private val id = initial?.id ?: System.currentTimeMillis()
    private var name = initial?.name ?: "Meu bolão"
    private var lot = initial?.lottery ?: Lotteries.current
    private var games = initial?.games ?: 1
    private var picks = initial?.picks ?: lot.minPick
    private var fee = initial?.feePct ?: 0
    private val people = ArrayList<Person>(initial?.people ?: listOf(Person("Pessoa 1", 1), Person("Pessoa 2", 1)))
    private var prize = initial?.prizeCents ?: 0L
    private var prizeNet = initial?.prizeIsNet ?: true
    private var perCota = initial?.taxPerCota ?: false
    private var prizeLabel = if (prize > 0) "Valor guardado no bolão" else ""

    private fun current() = Bolao(id, name, lot, games, picks, fee, people.toList(), prize, prizeNet, perCota)

    override fun build(): View {
        val c = act
        val col = column(act)
        col.addView(Ui.title(c, if (isNew) "Novo bolão" else "Bolão"))

        // name + lottery
        col.addView(Ui.button(c, "Nome: $name  ✎", false, 22f) {
            act.askText("Nome do bolão", name) { if (it.isNotEmpty()) { name = it; act.render("name") } }
        }.apply { tag = "name"; contentDescription = "Nome do bolão: $name. Toque para mudar." }, Ui.lp(-1, -2, 8))
        col.addView(Ui.button(c, "Loteria: ${lot.name}  ▸", false, 22f) {
            val i = (Lotteries.all.indexOf(lot) + 1) % Lotteries.all.size
            lot = Lotteries.all[i]; picks = lot.minPick; games = min(games, lot.maxGamesFor(picks)); prize = 0; prizeLabel = ""
            act.render("lottery")
        }.apply { tag = "lottery"; contentDescription = "Loteria: ${lot.name}. Toque para trocar." }, Ui.lp(-1, -2, 8))

        // bets
        col.addView(Ui.stepper(c, "Números em cada jogo", picks, lot.minPick, lot.maxPick, "números") {
            picks = it; games = min(games, lot.maxGamesFor(picks)); act.render("plus:Números em cada jogo")
        })
        col.addView(Ui.stepper(c, "Quantos jogos", games, 1, 10, "jogos") { games = it; act.render("plus:Quantos jogos") })
        col.addView(Ui.stepper(c, "Taxa de serviço da lotérica (% sobre a cota)", fee, 0, 35, "por cento") { fee = it; act.render("plus:Taxa de serviço da lotérica (% sobre a cota)") })
        col.addView(Ui.text(c, "A Caixa permite taxa de até 35% sobre o valor da cota. Deixe 0 se não houver.", 17f, Ui.MUTED).apply { setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(4), 0); isFocusable = true })

        val b = current()
        val r = BolaoCalc.compute(b)

        // warnings
        val warns = ArrayList<String>()
        if (b.totalShares < 2) warns += "A Caixa exige pelo menos 2 cotas em um bolão."
        val maxC = lot.maxCotasFor(picks)
        if (maxC in 1 until b.totalShares) warns += "Para apostas de $picks números, a Caixa aceita no máximo $maxC cotas por bolão. Aqui há ${b.totalShares}."
        if (games > lot.maxGamesFor(picks)) warns += "Para apostas de $picks números, o máximo é ${lot.maxGamesFor(picks)} ${if (lot.maxGamesFor(picks) == 1) "jogo" else "jogos"} por bolão."
        if (warns.isNotEmpty()) {
            val card = Ui.card(c, true, "Atenção. " + warns.joinToString(" "))
            card.background = Ui.focusDrawable(Color.parseColor("#2A2200"), Ui.ACCENT, 14f, 2f)
            card.addView(Ui.text(c, "Atenção", 20f, Ui.ACCENT, true))
            warns.forEach { card.addView(Ui.text(c, it, 19f, Ui.FG), Ui.lp(-1, -2, 4)) }
            col.addView(card)
        }

        // people
        col.addView(Ui.title(c, "Pessoas e cotas"))
        col.addView(Ui.stepper(c, "Quantas pessoas", people.size, 1, 60, "pessoas") {
            while (people.size < it) people.add(Person("Pessoa ${people.size + 1}", 1))
            while (people.size > it) people.removeAt(people.size - 1)
            act.render("plus:Quantas pessoas")
        })
        people.forEachIndexed { i, p -> col.addView(personCard(i, p, r)) }
        col.addView(Ui.button(c, "Todos com partes iguais", false, 20f) {
            for (i in people.indices) people[i] = Person(people[i].name, 1); act.render("equal")
        }.apply { tag = "equal" }, Ui.lp(-1, -2, 10))

        // costs
        col.addView(Ui.title(c, "Quanto cada um paga"))
        val cost = Ui.card(c, true, "Custo dos jogos: ${Ui.moneyCents(r.totalCostCents)}. Taxas: ${Ui.moneyCents(r.totalFeeCents)}. Total a pagar: ${Ui.moneyCents(r.totalCostCents + r.totalFeeCents)}.")
        cost.addView(Ui.text(c, "$games ${if (games == 1) "jogo" else "jogos"} de $picks números × ${Ui.moneyCents(lot.costCents(picks))}", 19f, Ui.MUTED))
        cost.addView(Ui.text(c, Ui.moneyCents(r.totalCostCents), 36f, Ui.ACCENT, true))
        if (r.totalFeeCents > 0) cost.addView(Ui.text(c, "+ taxa de serviço ${Ui.moneyCents(r.totalFeeCents)} = ${Ui.moneyCents(r.totalCostCents + r.totalFeeCents)} no total", 19f, Ui.FG))
        cost.addView(Ui.text(c, "Preço da aposta simples (${lot.drawn} números): ${Ui.moneyCents(lot.basePriceCents)}, conferido em ${Lottery.PRICE_CHECKED_ON}.", 17f, Ui.MUTED), Ui.lp(-1, -2, 4))
        col.addView(cost)
        for (s in r.shares) {
            val extra = if (s.feeCents > 0) " mais taxa de ${Ui.moneyCents(s.feeCents)}, total ${Ui.moneyCents(s.payCents + s.feeCents)}" else ""
            val row = Ui.card(c, true, "${s.person.name}, ${s.person.shares} ${if (s.person.shares == 1) "cota" else "cotas"}: paga ${Ui.moneyCents(s.payCents)}$extra.")
            row.addView(Ui.text(c, "${s.person.name} · ${s.person.shares} ${if (s.person.shares == 1) "cota" else "cotas"}", 20f, Ui.FG, true))
            row.addView(Ui.text(c, "Paga ${Ui.moneyCents(s.payCents + s.feeCents)}" + if (s.feeCents > 0) " (${Ui.moneyCents(s.payCents)} + taxa ${Ui.moneyCents(s.feeCents)})" else "", 20f, Ui.ACCENT, true))
            col.addView(row)
        }

        // prize
        col.addView(Ui.title(c, "Se o bolão ganhar"))
        col.addView(prizeSection(r))

        // actions
        col.addView(Ui.button(c, "Salvar bolão", true, 24f) {
            if (name.isBlank()) { act.toast("Dê um nome ao bolão"); return@button }
            Boloes.save(act, current()); act.toast("Bolão salvo"); act.pop()
        }.apply { tag = "saveBolao" }, Ui.lp(-1, -2, 16))
        if (!isNew) col.addView(Ui.button(c, "Excluir bolão", false, 20f) {
            act.confirm("Excluir o bolão “$name”?", "Excluir") { Boloes.remove(act, id); act.toast("Bolão excluído"); act.pop() }
        }, Ui.lp(-1, -2, 10))
        return col
    }

    private fun personCard(i: Int, p: Person, r: BolaoResult): View {
        val c = act
        val card = Ui.card(c, focusable = false)
        card.addView(Ui.button(c, "${p.name}  ✎", false, 20f) {
            act.askText("Nome da pessoa ${i + 1}", p.name) { if (it.isNotEmpty()) { people[i] = Person(it, people[i].shares); act.render("person$i") } }
        }.apply { tag = "person$i"; contentDescription = "Nome: ${p.name}. Toque para mudar."; gravity = Gravity.START or Gravity.CENTER_VERTICAL })
        val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(Ui.text(c, "Cotas:", 20f, Ui.MUTED), Ui.lp(-2, -2))
        row.addView(Ui.button(c, "−", false, 26f) { if (p.shares > 1) { people[i] = Person(p.name, p.shares - 1); act.render("sminus$i") } }
            .apply { tag = "sminus$i"; isEnabled = p.shares > 1; contentDescription = "Menos uma cota para ${p.name}" }, Ui.lp(-2, -2).apply { leftMargin = Ui.dp(12) })
        row.addView(Ui.text(c, p.shares.toString(), 30f, Ui.ACCENT, true).apply { gravity = Gravity.CENTER; minWidth = Ui.sdp(48f); contentDescription = "${p.shares} ${if (p.shares == 1) "cota" else "cotas"}" })
        row.addView(Ui.button(c, "+", false, 26f) { if (p.shares < 999) { people[i] = Person(p.name, p.shares + 1); act.render("splus$i") } }
            .apply { tag = "splus$i"; contentDescription = "Mais uma cota para ${p.name}" }, Ui.lp(-2, -2))
        card.addView(row, Ui.lp(-1, -2, 6))
        return card
    }

    private fun prizeSection(r: BolaoResult): View {
        val c = act
        val col = column(act)
        val data = DrawStore.of(lot)
        val intro = Ui.text(c, "Escolha de onde vem o valor do prêmio, ou digite o seu.", 19f, Ui.MUTED)
        col.addView(intro)
        fun src(label: String, cents: Long, net: Boolean, tag: String) {
            col.addView(Ui.button(c, label, false, 19f) { prize = cents; prizeNet = net; prizeLabel = label; act.render("prize") }.apply {
                this.tag = tag; gravity = Gravity.START or Gravity.CENTER_VERTICAL
            }, Ui.lp(-1, -2, 8))
        }
        val nx = data.next
        if (nx != null && nx.estimate > 0) src("Estimativa do próximo sorteio: ${Ui.money(nx.estimate)}", Math.round(nx.estimate * 100), true, "src:est")
        val d = data.latest
        if (d != null) lot.prizeHits.forEachIndexed { i, h ->
            val v = d.prizeOf(i)
            if (v > 0) src("Concurso ${d.number}, ${lot.tierLabel(h)}: ${Ui.money(v)} por aposta", Math.round(v * 100), true, "src:t$i")
        }
        col.addView(Ui.button(c, "Digitar outro valor", false, 19f) {
            act.askMoney("Valor do prêmio (R$)", prize) { prize = it; prizeNet = false; prizeLabel = "Valor digitado"; act.render("prize") }
        }.apply { tag = "src:typed" }, Ui.lp(-1, -2, 8))

        if (prize <= 0) {
            col.addView(note(act, "Nenhum valor escolhido ainda. Toque em uma das opções acima.", "Falta o prêmio"))
            return col
        }
        col.addView(Ui.toggle(c, "O valor já tem o IR descontado", if (prizeNet) "Sim: é o valor que a Caixa paga. Nada é descontado de novo." else "Não: o app desconta o imposto de renda abaixo.", prizeNet) { prizeNet = it; act.render("tg1") }.apply { tag = "tg1" })
        if (!prizeNet) col.addView(Ui.toggle(c, "Aplicar o IR em cada cota", if (perCota) "Cada pessoa tem a sua faixa de R$ ${money0(BolaoCalc.IR_THRESHOLD_CENTS)} sem imposto." else "O IR é calculado sobre o prêmio inteiro do bilhete (mais conservador).", perCota) { perCota = it; act.render("tg2") }.apply { tag = "tg2" })

        val head = Ui.card(c, true, "Prêmio usado: ${Ui.moneyCents(prize)}, ${if (prizeNet) "líquido" else "bruto"}. Imposto: ${Ui.moneyCents(r.totalTaxCents)}. Líquido total: ${Ui.moneyCents(r.prizeNetCents)}.")
        head.addView(Ui.text(c, prizeLabel.ifEmpty { "Prêmio" }, 18f, Ui.MUTED))
        head.addView(Ui.text(c, Ui.moneyCents(prize) + if (prizeNet) " (líquido)" else " (bruto)", 28f, Ui.ACCENT, true))
        if (!prizeNet) {
            head.addView(Ui.text(c, "IR: ${Ui.moneyCents(r.totalTaxCents)} · Líquido: ${Ui.moneyCents(r.prizeNetCents)}", 20f, Ui.FG, true))
        }
        col.addView(head)
        for (s in r.shares) {
            val spoken = "${s.person.name} receberia ${Ui.moneyCents(s.netCents)}" + if (!prizeNet) ", de ${Ui.moneyCents(s.grossCents)} brutos, com ${Ui.moneyCents(s.taxCents)} de imposto" else ""
            val row = Ui.card(c, true, "$spoken.")
            row.addView(Ui.text(c, s.person.name, 20f, Ui.FG, true))
            row.addView(Ui.text(c, "Recebe ${Ui.moneyCents(s.netCents)}", 26f, Ui.ACCENT, true))
            if (!prizeNet) row.addView(Ui.text(c, "Bruto ${Ui.moneyCents(s.grossCents)} − IR ${Ui.moneyCents(s.taxCents)}", 18f, Ui.MUTED))
            col.addView(row)
        }
        col.addView(note(act,
            "O IR de ${BolaoCalc.IR_RATE_PERCENT}% incide sobre o que passa de R$ ${money0(BolaoCalc.IR_THRESHOLD_CENTS)} (primeira faixa da tabela mensal do IRPF em 2026, Receita Federal, conferido em ${BolaoCalc.IR_CHECKED_ON}). " +
                "A Caixa retém o imposto no pagamento e costuma divulgar os prêmios já líquidos; em estimativas isso pode variar. " +
                "Se o prêmio é dividido em um bolão, confirme com a Caixa se o limite vale por bilhete ou por cota. Valores de referência, não promessa.", "Confira com a Caixa"))
        return col
    }

    private fun money0(cents: Long) = Ui.money(cents / 100.0).removePrefix("R$ ")
}

// ───────────────────────────── Ajustes ─────────────────────────────

class SettingsScreen(act: MainActivity) : Screen(act) {
    override val title = "Ajustes"
    override val initialFocusTag get() = "notifyToggle"

    override fun build(): View {
        val c = act
        val col = column(act)
        col.addView(Ui.title(c, "Ajustes"))

        // text size
        col.addView(Ui.text(c, "Tamanho do texto", 22f, Ui.FG, true).apply { setPadding(0, Ui.dp(6), 0, 0); Ui.accessibilityHeading(this) })
        col.addView(Ui.button(c, "Aa  ${Ui.scaleNames[Ui.level]}  ▸", false, 22f) {
            Ui.cycleLevel(act); act.toast("Tamanho do texto: ${Ui.scaleNames[Ui.level]}"); act.render("size2")
        }.apply { tag = "size2"; contentDescription = "Tamanho do texto: ${Ui.scaleNames[Ui.level]}. Toque para mudar." }, Ui.lp(-1, -2, 6))

        // notifications
        col.addView(Ui.text(c, "Aviso de resultado", 22f, Ui.FG, true).apply { setPadding(0, Ui.dp(18), 0, 0); Ui.accessibilityHeading(this) })
        val on = Settings.notifyOn(c) && Notify.canPost(c)
        col.addView(Ui.toggle(c, "Avisar quando sair o resultado", "Uma notificação depois de cada sorteio, dizendo se algum jogo seu premiou.", on) { act.setNotify(it) }.apply { tag = "notifyToggle" })
        if (Settings.notifyOn(c) && !Notify.canPost(c)) {
            col.addView(note(act, "Os avisos estão ligados, mas o Android está bloqueando as notificações deste app.", "Bloqueado"))
        }
        if (on) {
            val ids = Settings.notifyLotteries(c)
            for (l in Lotteries.all) {
                val sel = l.id in ids
                col.addView(Ui.toggle(c, l.name, "Avisar os resultados da ${l.name}.", sel) { v -> Settings.setNotifyLottery(act, l.id, v); act.render("nl:${l.id}") }.apply { tag = "nl:${l.id}" })
            }
            col.addView(Ui.button(c, "Enviar aviso de teste (${Lotteries.current.name})", false, 19f) { act.sendTestNotification() }.apply { tag = "test" }, Ui.lp(-1, -2, 10))
            val last = Settings.lastCheckMs(c)
            col.addView(Ui.text(c, "O app confere os resultados depois do horário dos sorteios, no horário de Brasília (Mega-Sena e Lotofácil: depois das 20h30; " +
                "Quina: de segunda a sexta depois das 21h10, domingo depois das 11h30). O Android decide a hora exata para economizar bateria, então o aviso pode atrasar." +
                if (last > 0) " Última conferência: " + java.text.SimpleDateFormat("dd/MM 'às' HH:mm", Ui.ptBR).format(java.util.Date(last)) + "." else "", 17f, Ui.MUTED).apply { setPadding(Ui.dp(4), Ui.dp(8), Ui.dp(4), 0); isFocusable = true })
        }
        if (act.notifyMessage.isNotEmpty()) col.addView(Ui.text(c, act.notifyMessage, 19f, Ui.ACCENT, true).apply {
            setPadding(Ui.dp(4), Ui.dp(10), Ui.dp(4), 0); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE; isFocusable = true
        })
        col.addView(Ui.button(c, "Abrir configurações de notificação", false, 19f) { act.openNotificationSettings() }.apply { tag = "notifySettings" }, Ui.lp(-1, -2, 10))

        // backup
        col.addView(Ui.text(c, "Backup dos jogos", 22f, Ui.FG, true).apply { setPadding(0, Ui.dp(18), 0, 0); Ui.accessibilityHeading(this) })
        val g = Games.all(c).size; val b = Boloes.all(c).size
        col.addView(Ui.text(c, "Salva seus $g ${if (g == 1) "jogo" else "jogos"}, $b ${if (b == 1) "bolão" else "bolões"} e o tamanho do texto em um arquivo, na pasta que você escolher. " +
            "O arquivo fica só no seu aparelho: nada vai para a internet.", 19f, Ui.MUTED).apply { isFocusable = true })
        col.addView(Ui.button(c, "Salvar backup em arquivo", true, 22f) { act.exportBackup() }.apply { tag = "backup" }, Ui.lp(-1, -2, 10))
        col.addView(Ui.button(c, "Restaurar backup de um arquivo", false, 22f) { act.importBackup() }.apply { tag = "restore" }, Ui.lp(-1, -2, 10))
        if (act.backupMessage.isNotEmpty()) col.addView(Ui.text(c, act.backupMessage, 19f, Ui.ACCENT, true).apply {
            setPadding(Ui.dp(4), Ui.dp(10), Ui.dp(4), 0); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE; isFocusable = true
        })

        // about
        val aboutInfo = "Vai Tentar? ${BuildConfig.VERSION_NAME}. Resultados oficiais da Caixa. Preços das apostas simples conferidos em ${Lottery.PRICE_CHECKED_ON}: " +
            Lotteries.all.joinToString(", ") { "${it.name} ${Ui.moneyCents(it.basePriceCents)}" } + ". O app não vende apostas nem promete prêmio."
        col.addView(Ui.text(c, "Sobre", 22f, Ui.FG, true).apply { setPadding(0, Ui.dp(18), 0, 0); Ui.accessibilityHeading(this) })
        col.addView(Ui.button(c, "Sobre o Vai Tentar?  ›", false, 22f) { act.showAbout(aboutInfo) }.apply {
            tag = "about"; contentDescription = "Sobre o Vai Tentar?: versão, descrição e créditos"
        }, Ui.lp(-1, -2, 8))
        col.addView(Ui.text(c, aboutInfo, 18f, Ui.MUTED).apply { isFocusable = true })
        return col
    }
}
