#!/usr/bin/env python3
"""Builds app/src/main/assets/<lottery>.csv and <lottery>-next.json from raw JSON answers of the official Caixa API.
usage: build_csv.py megasena|lotofacil|quina RAW_DIR LATEST_JSON SNAPSHOT_DATE
Fetch raw answers with tools/fetch_all.py (one JSON file per concurso: <n>.json), using the
Referer/Origin headers of loterias.caixa.gov.br."""
import json, os, sys
lot, raw, latest, snap = sys.argv[1:5]
CFG = {  # drawn, pool, tiers (names as published by Caixa, best first)
    'megasena': (6, 60, ['Sena', 'Quina', 'Quadra']),
    'lotofacil': (15, 25, ['15 acertos', '14 acertos', '13 acertos', '12 acertos', '11 acertos']),
    'quina': (5, 80, ['Quina', 'Quadra', 'Terno', 'Duque']),
}
drawn, pool, tiers = CFG[lot]
out = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'app', 'src', 'main', 'assets')
rows = []
for f in sorted(os.listdir(raw), key=lambda s: int(s.split('.')[0])):
    j = json.load(open(os.path.join(raw, f), encoding='utf-8'))
    nums = sorted(int(x) for x in j['listaDezenas'])
    assert len(nums) == drawn and len(set(nums)) == drawn and all(1 <= x <= pool for x in nums), f
    assert j['numero'] == int(f.split('.')[0]), f
    w = {}
    for r in j.get('listaRateioPremio') or []:
        if 1 <= r['faixa'] <= len(tiers):
            d = r['descricaoFaixa'].strip().lower()
            hits = drawn - r['faixa'] + 1
            assert d.startswith(str(hits)) or tiers[r['faixa'] - 1].lower() in d, (f, r['descricaoFaixa'])
            w[r['faixa']] = (r['numeroDeGanhadores'], r['valorPremio'])
    # old draws may lack the lowest tiers: write only the tiers we have, in order, without gaps
    cols = []
    for t in range(1, len(tiers) + 1):
        if t not in w: break
        cols += [str(w[t][0]), str(w[t][1])]
    rows.append(f"{j['numero']};{j['dataApuracao']};{','.join(map(str, nums))};" + ';'.join(cols))
nums = [int(r.split(';')[0]) for r in rows]
assert nums == list(range(1, len(nums) + 1)), 'gaps in draw numbers'
open(os.path.join(out, lot + '.csv'), 'w').write('\n'.join(r.rstrip(';') for r in rows) + '\n')
L = json.load(open(latest, encoding='utf-8'))
assert L['numero'] == nums[-1], (L['numero'], nums[-1])
json.dump({'date': L['dataProximoConcurso'], 'estimate': L['valorEstimadoProximoConcurso'], 'accumulated': L['acumulado'],
           'number': L['numeroConcursoProximo'], 'place': (L.get('localSorteio', '') + ' em ' + L.get('nomeMunicipioUFSorteio', '')).strip(),
           'snapshot': snap}, open(os.path.join(out, lot + '-next.json'), 'w'), ensure_ascii=False)
print(lot, len(rows), 'draws', rows[0][:40], '...', rows[-1][:40])
