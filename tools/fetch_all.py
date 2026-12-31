import json,sys,time,os,urllib.request,concurrent.futures as cf
UA="Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/124 Safari/537.36"
os.makedirs('raw',exist_ok=True)
def get(n):
    p=f'raw/{n}.json'
    if os.path.exists(p) and os.path.getsize(p)>200: return n,True
    for a in range(8):
        try:
            r=urllib.request.Request(f'https://servicebus2.caixa.gov.br/portaldeloterias/api/megasena/{n}',headers={'User-Agent':UA,'Referer':'https://loterias.caixa.gov.br/','Origin':'https://loterias.caixa.gov.br','Accept':'application/json'})
            d=urllib.request.urlopen(r,timeout=30).read()
            j=json.loads(d)
            if j.get('numero')==n:
                open(p,'wb').write(d); return n,True
        except Exception as e:
            time.sleep(1+a*2)
    return n,False
first=int(sys.argv[2]) if len(sys.argv)>2 else 1
last=int(sys.argv[1])
with cf.ThreadPoolExecutor(4) as ex:
    bad=[n for n,ok in ex.map(get,range(first,last+1)) if not ok]
print('bad',bad)
