import re,collections
from verbs import stems,forms,drop as dropa,norm
from variants import V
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
# ---- chat Hinglish: spellings people use, short forms, and every form of every verb ----
tot=lambda w:sum(H.get(w,(0,0,0,0)))
sk=lambda w:re.sub(r'(.)\1+',r'\1',re.sub(r'[aeiouhy]','',w.replace('w','v')))
spell={}
exec(open('chat_words.py').read())
for n,c in V.items():
    T=sum(c.values())
    if T<5: continue
    top=max(c,key=c.get)
    for r,k in c.items():
        if r==top or len(r)<2 or (top[:-1]==r and top[-1] in 'aeiou' and r not in CHAT) or not(k>=5 and k>=.01*T or k>=60) or sk(r)!=sk(top): continue
        if en.get(r,0)>=4.2 and r not in common: continue
        if any(r==top+x for x in 'bcdfghjklmnpqrstvwxyz') : continue       # "haih": a stray last letter
        if k>spell.get(r,(0,))[0]: spell[r]=(k,top)
nv=0
for r,(k,top) in spell.items():
    if r not in fh: nv+=1
    fh[r]=max(fh.get(r,0),min(4.6,3.0+math.log10(k)*.55))
CNT={w:tot(w) for w in H}
S=stems(CNT)
for x in 'cal dek cha kh bat bad has di man par'.split(): S.pop(x,None)
for x in STEMS: S.setdefault(x,60)
gen={}
def addv(s,z):
    for w in forms(s):
        if len(w)<3 or len(w)>14: continue
        gen[w]=max(gen.get(w,0),z)
short=collections.Counter()
for s,n in S.items():
    z=min(3.7,max(3.1,1.2+math.log10(n)*.55))
    addv(s,z)
    if s[-1] not in 'aeiouy' and len(s)>=3: addv(s+'wa',3.1)
    # short stems: "bta" for "bata", used only where people do write them
    for d in dropa(s):
        if len(d)<2: continue
        m=sum(CNT.get(f,0)+spell.get(f,(0,))[0] for f in forms(d) if f not in en or en[f]<3.3)
        if s.endswith('wa') or not(m>=20 or s in SHORT): continue
        short[d]=m
        for f in list(forms(s)): 
            for g in dropa(f):
                if g.startswith(d) and len(g)>=4 and re.search('[aeiou]',g) and (d in CURSHORT or CNT.get(g,0)>=2): gen.setdefault(g,3.1)
print('verbs',len(S),'forms',len(gen),'new spellings',nv,'short stems',short.most_common(60))
ng=[]
for w,z in gen.items():
    if w in fh or en.get(w,0)>=3.0 or w in one: continue
    fh[w]=z;ng.append(w)
import random;random.seed(5);print('added verb forms',len(ng),random.sample(ng,80))
nd=[]
for w in sorted(CNT,key=lambda w:-CNT[w])[:4000]:
    if CNT[w]<400 or en.get(w,0)>=3.5 or w in one: continue
    for d in dropa(w):
        if len(d)<3 or d in fh or en.get(d,0)>=3.0 or d in one: continue
        if CNT.get(d,0)>=4 or w in TOPSHORT: fh[d]=3.2;spell.setdefault(d,(3,w));nd.append(d+'='+w)
print('short words',len(nd),nd[:150])
lex=set()
for f in ('train','dev','test'):
    for l in open(f'raw/dk/dakshina_dataset_v1.0/hi/lexicons/hi.translit.sampled.{f}.tsv'): lex.add(l.split('\t')[1].lower())
for l in open('raw/hin_train.json'): lex.add(json.loads(l)['english word'].lower())
safe=set(common)|set(CHAT)|set(EXTRA)|set(CHAT.values())
capd=0
for w in list(fh):
    if w in safe or w in gen: continue
    lim=math.log10((tot(w)+2)/NH*1e9)+.6
    if fh[w]>lim: fh[w]=max(lim,2.6);capd+=1
KEY=[adj[c] if c in adj else [] for c in 'abcdefghijklmnopqrstuvwxyz']
def slip_of(w):
    # one slip from a word at least 25 times as common
    m=max(3,tot(w))*25
    c=[w[:i]+w[i+1:] for i in range(len(w))]+[w[:i]+w[i+1]+w[i]+w[i+2:] for i in range(len(w)-1)]
    c+=[w[:i]+x+w[i:] for i in range(len(w)+1) for x in 'abcdefghijklmnopqrstuvwxyz']+[w[:i]+x+w[i+1:] for i in range(len(w)) for x in KEY[ord(w[i])-97]]
    return next((x for x in c if x!=w and tot(x)>=m and x in fh),None)
gone=[]
for w in list(fh):
    if w in safe or w in gen or w in lex or w in spell or en.get(w,0)>=3 or not w.isalpha() or len(w)>12: continue
    t=slip_of(w)
    if t: gone.append(w+'<'+t);fh.pop(w)
print('capped',capd,'typos removed',len(gone),random.sample(gone,60))
for w,t in CHAT.items(): fh[w]=max(fh.get(w,0),4.2)
for w in EXTRA: fh[w]=max(fh.get(w,0),3.6)
for w in JUNK: fh.pop(w,None)
fe=dict(en)
for w in one:
    if not re.match(r"^[a-z']+$",w.lower()): continue
    fe.setdefault(w,min(3.4,max(2.6,math.log10((cap(w)+1)/NE*1e9))))
for p in phr:
    for x in p.split():
        if len(x)>2 and az.match(x): fe.setdefault(x,2.6)
for w in MODERN: fe[w]=max(fe.get(w,0),3.7)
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
manual=dict(CHAT);manual.update(x.split('=') for x in "nhi=nahi nai=nahi nhin=nahi nahin=nahi h=hai hn=haan hu=hoon hun=hoon kr=kar krna=karna krne=karne krta=karta krti=karti krte=karte kro=karo krke=karke kiya=kiya kyu=kyun kyuki=kyunki bht=bahut bhot=bahut bohot=bahut boht=bahut bahot=bahut bohat=bahut m=main mai=main mein=mein ko=ko mujhko=mujhe tk=tak pr=par sb=sab kch=kuch kuchh=kuch thk=theek thik=theek tik=theek acha=accha achha=accha yr=yaar yrr=yaar yar=yaar ye=yeh yah=yeh wo=woh vo=woh voh=woh vah=woh rha=raha rhi=rahi rhe=rahe gya=gaya gyi=gayi gye=gaye jaa=ja toh=toh phir=phir fir=phir firse=phirse abhi=abhi aa=aa aj=aaj aaj=aaj kb=kab kha=kaha kahan=kaha yahan=yaha wahan=waha hmm=hmm hme=humein hame=humein tmhe=tumhe tujhy=tujhe mjhe=mujhe mujhy=mujhe muje=mujhe zyda=zyada jyada=zyada jada=zyada krlo=karlo krdo=kardo bta=bata btao=batao btana=batana smjh=samajh smjha=samjha pta=pata lgta=lagta lg=lag chahie=chahiye chaiye=chahiye chahiye=chahiye".split())
byn={}
for w in sorted(H,key=lambda w:-tot(w)):
    if w in fh and tot(w)>=8: byn.setdefault(norm(w),w)
def near_form(w):
    # a spelling the text never had borrows from one that sounds the same
    if w in spell and spell[w][1] in fh: return spell[w][1]
    if w in GENBASE and GENBASE[w] in fh and tot(GENBASE[w])>=5: return GENBASE[w]
    t=byn.get(norm(w))
    return t if t!=w else None
GENBASE={}
for s0 in S:
    for f in forms(s0):
        for g in dropa(f): GENBASE.setdefault(g,f)
alias={}
for w in fh:
    h=sum(H.get(w,(0,0,0,0)))
    t=manual.get(w) or (best[w][1] if w in best else None)
    if not t or t==w or t not in fh: t=near_form(w) if h<200 else t
    if t and t!=w and t in fh and (w in manual or (w in gen or tot(t)>=10*max(h,1))) and w not in one and not(en.get(w,0)>=4.5 and w not in manual): alias[w]=t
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
