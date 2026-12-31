import json,sys,time,os,urllib.request,concurrent.futures as cf
UA="Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/124 Safari/537.36"
lot,first,last,thr=sys.argv[1],int(sys.argv[2]),int(sys.argv[3]),int(sys.argv[4])
d=f'raw_{lot}'; os.makedirs(d,exist_ok=True)
def get(n):
    p=f'{d}/{n}.json'
    if os.path.exists(p) and os.path.getsize(p)>200: return n,True
    for a in range(10):
        try:
            r=urllib.request.Request(f'https://servicebus2.caixa.gov.br/portaldeloterias/api/{lot}/{n}',headers={'User-Agent':UA,'Referer':'https://loterias.caixa.gov.br/','Origin':'https://loterias.caixa.gov.br','Accept':'application/json'})
            b=urllib.request.urlopen(r,timeout=30).read(); j=json.loads(b)
            if j.get('numero')==n: open(p,'wb').write(b); return n,True
        except Exception as e: time.sleep(1+a*2)
    return n,False
with cf.ThreadPoolExecutor(thr) as ex:
    bad=[n for n,ok in ex.map(get,range(first,last+1)) if not ok]
print(lot,first,last,'bad',bad)
