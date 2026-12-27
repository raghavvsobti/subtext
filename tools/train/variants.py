# how people spell each Hindi word: word-aligned pairs from the chat-style set
import pandas as pd,re,collections,unicodedata,json,sys
d=pd.concat([pd.read_parquet('raw2/ib.parquet'),pd.read_parquet('raw2/ibv.parquet')])
az=re.compile(r"^[a-z]+$");dv=re.compile(r'^[\u0900-\u097F]+$')
def nk(s): return ''.join(c for c in unicodedata.normalize('NFD',s) if c!='\u093c').replace('ँ','ं')
V=collections.defaultdict(collections.Counter);al=0
for r,n,c,m in zip(d.roman,d.devanagari,d['count'],d['mode']):
    a=re.sub(r"[^a-z' ]"," ",r.lower()).split();b=re.sub(r"[,।?!.]"," ",nk(n)).split()
    if len(a)!=len(b): continue
    al+=1
    for x,y in zip(a,b):
        if az.match(x) and dv.match(y): V[y][x]+=min(3,c)
if __name__=='__main__':
    print('aligned',al,'of',len(d),'dev words',len(V))
    T=collections.Counter({k:sum(v.values()) for k,v in V.items()})
    for k,_ in T.most_common(60): print(k,T[k],V[k].most_common(14))
    for k in ['करता','पहुंचता','बताना','डलवाना','बतानी','पहनोगी','घर','चाहिए','क्यों','समझ','लगता','तुम्हारा','ज्यादा','अच्छा']: print(k,T[k],V[k].most_common(18))
