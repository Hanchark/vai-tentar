# Vai Tentar

Probabilidades, estatísticas, conferência e gerador de jogos de loteria para celular e TV.

Baixe a versão mais recente em [Releases](https://github.com/Hanchark/vai-tentar/releases/latest).

Ideias: Hanchark · Desenvolvimento: Grok Bot

---

# Vai Tentar? — probabilidades, estatísticas e bolão: Mega-Sena, Lotofácil e Quina

App Android nativo (Kotlin, views feitas em código, sem Compose). Dependências: AndroidX core/activity e WorkManager (só para o aviso opcional de resultado).
Pacote `app.vaitentar` · versão 1.4 (versionCode 5) · minSdk 23 · targetSdk 36 · **um APK para celular e Android TV** (Leanback launcher, navegação por D-pad).
Sem anúncios, sem telemetria, sem nuvem. A internet é usada só para buscar resultados (API oficial da Caixa).

## Recursos (1.1) e mudanças da 1.2
0. **1.2:** os 4 tamanhos do botão **Aa** ficaram ~12% menores (0,78 na 1.3 / 1,10 / 1,35 / 1,65; o padrão é o 2º, 1,10); o botão **Ajustes** agora fica no cabeçalho, ao lado do **Aa**, no celular e na TV (focável pelo D-pad). Se não couber na largura, o cabeçalho quebra em duas linhas.
1. **Três loterias** — seletor na tela inicial. Mega-Sena (6 a 20 de 60, R$ 6,00), Lotofácil (15 a 20 de 25, R$ 3,50), Quina (5 a 15 de 80, R$ 3,00).
   Preços conferidos em 26/11/2026 em loterias.caixa.gov.br (`Lottery.kt`). Cada loteria tem probabilidades, estatísticas, Meus jogos e Gerador próprios.
2. **Probabilidades** — chance exata de cada faixa de prêmio (combinatória) e custo. Os testes comparam com as tabelas publicadas pela Caixa
   (Mega-Sena exatamente; Lotofácil e Quina com tolerância de 1,0 porque a Caixa arredonda de forma irregular).
3. **Estatísticas** — mais sorteados, mais atrasados, pares/ímpares e faixas de soma, com "esperado ao acaso"; períodos: todos, 500, 100.
4. **Meus jogos** — salvar apostas, conferir com qualquer concurso, acertos destacados, histórico do jogo.
5. **Gerador** — jogos aleatórios (SecureRandom) com filtros opcionais. Diversão, não estratégia.
6. **Bolão** — calculadora: jogos, números por jogo, taxa de serviço (0–35%), pessoas e cotas desiguais; quanto cada um paga e quanto receberia de um prêmio
   (estimativa do próximo sorteio, prêmio do último concurso ou valor digitado), com Imposto de Renda: 30% sobre o que passa de R$ 2.428,80
   (primeira faixa da tabela mensal do IRPF de 2026, Receita Federal, conferido em 26/11/2026). Bolões ficam salvos.
7. **Backup** — salva/restaura jogos, bolões e ajustes em um arquivo JSON, pelo seletor de arquivos do Android (SAF). Só armazenamento local.
8. **Aviso de resultado** (opcional, desligado por padrão) — WorkManager confere a API de hora em hora, mas só chama a Caixa depois do horário do sorteio
   (fuso de São Paulo), e avisa quais jogos salvos premiaram. Pede a permissão de notificação (Android 13+) só quando o usuário liga.

Acessibilidade: fundo preto, texto branco/amarelo (contraste alto), 4 tamanhos de texto (botão **Aa**), alvos de toque grandes, anel ciano
de foco para o D-pad, `contentDescription` em tudo (cartões lidos como uma frase), interruptores anunciados como "Switch", títulos marcados como cabeçalho.
Não há informação só por cor.

## Novidades da 1.4: Fechamentos e Comparador
- **Fechamentos** (`Covering.kt`, `Screens3.kt`): o usuário escolhe N números, o acerto que quer garantir e a condição ("se pelo menos T dos sorteados estiverem entre os meus N").
  O app monta jogos (cobertura gulosa determinística, com remoção de jogos redundantes), mostra quantidade, custo total (preço oficial de `Lottery.kt`) e salva todos em Meus jogos.
  A garantia é conferida exaustivamente no próprio app (todas as C(N,T) combinações) e nos testes (`CoveringTest`) para **toda** combinação oferecida (limite: 200 jogos).
  Oferecido: Mega-Sena (quadra com T=4/5/6, quina com T=5/6), Lotofácil (11 a 14 acertos com os 15 sorteados dentro dos N) e Quina (duque, terno e quadra).
  Não promete o menor número possível de jogos. Não aumenta a chance do prêmio principal por real gasto, e a tela diz isso, junto com a chance de a condição acontecer.
- **Comparador** (`Compare.kt`, `Screens3.kt`): 1 jogo simples x jogos simples pelo mesmo preço x aposta de N números x cota de bolão; custo, chance "1 em X" por faixa,
  quantas vezes melhor que 1 jogo simples e custo por chance. Contas exatas (`CompareTest`); nas faixas menores os "jogos simples" são aproximados e a tela avisa.
- Tela inicial: Gerador|Bolão e Fechamentos|Comparador lado a lado, para o menu caber sem rolagem no celular.

## Fonte dos dados
API oficial da Caixa: `https://servicebus2.caixa.gov.br/portaldeloterias/api/{megasena|lotofacil|quina}[/n]`.
Ela exige cabeçalhos de navegador (`User-Agent`, `Referer`/`Origin: https://loterias.caixa.gov.br`); sem eles o WAF devolve 403/500.
Os arquivos `app/src/main/assets/{megasena,lotofacil,quina}.csv` são um **retrato de todos os concursos** (+ `*-next.json` com o próximo sorteio);
o app usa o retrato e, ao tocar em **Atualizar**, baixa o que falta e guarda em `files/<loteria>-cache.csv`.

Atualizar os retratos para um novo release:
```
cd pasta-de-trabalho
python3 /caminho/tools/fetch_lot.py lotofacil 1 <ultimo> 6     # grava raw_lotofacil/<n>.json (idem quina; megasena via fetch_all.py)
curl -H 'User-Agent: Mozilla/5.0' -H 'Referer: https://loterias.caixa.gov.br/' -H 'Origin: https://loterias.caixa.gov.br' \
     https://servicebus2.caixa.gov.br/portaldeloterias/api/lotofacil > latest.json
python3 /caminho/tools/build_csv.py lotofacil raw_lotofacil latest.json DD/MM/AAAA
```

## Build
```
export JAVA_HOME=/home/box/jdk21 ANDROID_HOME=/home/box/android-sdk
./gradlew testReleaseUnitTest assembleRelease
cp app/build/outputs/apk/release/app-release.apk vaitentar.apk
```

## Chave de assinatura (GUARDE — necessária para toda atualização futura)
- Keystore: `keystore/vaitentar-release.jks` (RSA 4096, válido até 2054, alias `vaitentar`).
- **Senhas: somente em `keystore/keystore.properties`** (storePassword / keyPassword). Nunca estão no git (`keystore/` está no `.gitignore`) nem neste README.
- Cópia de segurança nesta caixa: `/home/box/keystore-backups/vaitentar/` (jks + properties). Guarde também uma cópia fora daqui (pasta do celular / cartão SD). Nada de nuvem.
- Se perder o arquivo, quem já instalou precisa desinstalar e reinstalar (a assinatura mudaria).
- Impressão digital SHA-256 do certificado: ver `keytool -list -v -keystore keystore/vaitentar-release.jks` (começa com `1B:B1:5E:A7`).

## Não publicado no Google Play
A publicação só acontece quando o Jairo pedir.
