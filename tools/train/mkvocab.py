import re,collections
exec(open('vocab_load.py').read());exec(open('build_proper.py').read().split("if __name__")[0]) 
from wordfreq import top_n_list,zipf_frequency
common=set(open('common_hi.txt').read().split())|{'si','sa','saa','hau'}-{'hau'}
NE=sum(sum(v) for v in U.values());NH=sum(sum(v) for v in H.values())
fh={}
drop=0
for w,v in hz.items():
    h=sum(H.get(w,(0,0,0,0)))
    if len(w)<3 and w not in common: continue
    if len(w)>16: continue
    if v<3.0 and w not in common: continue
    if h<20 and w not in common and v<4.3 and (typo_of(w,5.6) or w in U and low(w)>300): drop+=1;continue
    # English loan words in the Hindi text are English, unless Hindi uses them far more
    if en.get(w,0)>=3.3 and h/NH<3*sum(U.get(w,(0,0,0,0)))/NE and w not in common and v<5: continue
    fh[w]=v
for w in common: fh[w]=max(fh.get(w,0),4.3)
print('hindi',len(fh),'dropped as typo lookalikes',drop)
fe=dict(en)
for w in one:
    if not re.match(r"^[a-z']+$",w.lower()): continue
    fe.setdefault(w,min(3.4,max(2.6,math.log10((cap(w)+1)/NE*1e9))))
for p in phr:
    for x in p.split():
        if len(x)>2 and az.match(x): fe.setdefault(x,2.6)
for w in soft: 
    if w not in fh: fe.setdefault(w,2.6)
# spelling variants of one Hindi word share the statistics of the commonest spelling
rom=collections.defaultdict(collections.Counter)
dev=set(top_n_list('hi',60000))
for f in ('train','dev','test'):
    for l in open(f'raw/dk/dakshina_dataset_v1.0/hi/lexicons/hi.translit.sampled.{f}.tsv'):
        n,r,c=l.rstrip('\n').split('\t');rom[n][r.lower()]+=int(c)*2
for l in open('raw/hin_train.json'):
    d=json.loads(l);n=d['native word']
    if n in dev: rom[n][d['english word'].lower()]+=1
best={}
for n,c in rom.items():
    z=10**zipf_frequency(n,'hi')
    top=max(c,key=lambda r:sum(H.get(r,(0,0,0,0))))
    if sum(H.get(top,(0,0,0,0)))<20: continue
    for r,k in c.items():
        s=z*k/sum(c.values())
        if s>best.get(r,(0,))[0]: best[r]=(s,top)
manual=dict(x.split('=') for x in "nhi=nahi nai=nahi nhin=nahi nahin=nahi h=hai hn=haan hu=hoon hun=hoon kr=kar krna=karna krne=karne krta=karta krti=karti krte=karte kro=karo krke=karke kiya=kiya kyu=kyun kyuki=kyunki bht=bahut bhot=bahut bohot=bahut boht=bahut bahot=bahut bohat=bahut m=main mai=main mein=mein ko=ko mujhko=mujhe tk=tak pr=par sb=sab kch=kuch kuchh=kuch thk=theek thik=theek tik=theek acha=accha achha=accha yr=yaar yrr=yaar yar=yaar ye=yeh yah=yeh wo=woh vo=woh voh=woh vah=woh rha=raha rhi=rahi rhe=rahe gya=gaya gyi=gayi gye=gaye jaa=ja toh=toh phir=phir fir=phir firse=phirse abhi=abhi aa=aa aj=aaj aaj=aaj kb=kab kha=kaha kahan=kaha yahan=yaha wahan=waha hmm=hmm hme=humein hame=humein tmhe=tumhe tujhy=tujhe mjhe=mujhe mujhy=mujhe muje=mujhe zyda=zyada jyada=zyada jada=zyada krlo=karlo krdo=kardo bta=bata btao=batao btana=batana smjh=samajh smjha=samjha pta=pata lgta=lagta lg=lag chahie=chahiye chaiye=chahiye chahiye=chahiye".split())
alias={}
for w in fh:
    h=sum(H.get(w,(0,0,0,0)))
    t=manual.get(w) or (best[w][1] if w in best else None)
    if t and t!=w and t in fh and (w in manual or sum(H[t])>=10*max(h,1)) and w not in one and not(en.get(w,0)>=4.5 and w not in manual): alias[w]=t
print('aliases',len(alias),list(alias.items())[:30])
allw={}
for w in set(fe)|set(fh): allw[w]=(fe.get(w,0),fh.get(w,0))
# language model vocabulary
cnt={}
for w in allw:
    u=sum(U.get(w,(0,0,0,0)));h=sum(H.get(w,(0,0,0,0)))
    if w in one and u+h<4000 and (en.get(w,0)<4.6): continue   # rare names are one class
    if w in alias: continue
    if u>=100 or h>=5: cnt[w]=u+h*3
lm=sorted(cnt,key=lambda w:(-cnt[w],w))[:60000]
print('words',len(allw),'lm',len(lm),lm[-10:])
S=set(lm);rest=sorted((w for w in allw if w not in S),key=lambda w:(-max(allw[w]),w))
with open('vocab.txt','w') as f:
    for w in lm+rest:
        a,b=allw[w];cls=''
        if w not in S:
            cls='='+alias[w] if w in alias and alias[w] in S else ('*' if w in one else '')
        f.write(f"{w} {a:.1f} {b:.1f}{' '+cls if cls else ''}\n" if b else (f"{w} {a:.1f}{' 0 '+cls if cls else ''}\n"))
open('lmvocab.txt','w').write('\n'.join(lm)+'\n')
open('names.txt','w').write('\n'.join(w for w in one if w not in S)+'\n')
open('alias.txt','w').write(''.join(f"{a} {b}\n" for a,b in alias.items() if b in S))
