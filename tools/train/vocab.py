import json,re,csv,zipfile,collections,math,os
R='raw/';az=re.compile(r"^[a-z]+(?:'[a-z]+)*$")
en={l.split()[0]:float(l.split()[1]) for l in open('/home/claude/subtext/app/src/main/assets/words.txt')}
U={};NE=0
for l in open('uni_en.tsv'):
    w,a,b,c,d=l.rstrip('\n').split('\t');U[w]=tuple(map(int,(a,b,c,d)));NE+=sum(U[w])
H={};NH=0
for l in open('uni_hi.tsv'):
    w,a,b,c,d=l.rstrip('\n').split('\t');H[w]=tuple(map(int,(a,b,c,d)));NH+=sum(H[w])
print(len(en),len(U),len(H),NE,NH)
from wordfreq import top_n_list,zipf_frequency
dev=[w for w in top_n_list('hi',60000) if re.match(r'^[\u0900-\u097F]+$',w)]
zf={w:zipf_frequency(w,'hi') for w in dev};print('devanagari',len(dev),zf[dev[-1]])
rom=collections.defaultdict(lambda:collections.Counter())
for f in ('train','dev','test'):
    for l in open(R+f'dk/dakshina_dataset_v1.0/hi/lexicons/hi.translit.sampled.{f}.tsv'):
        n,r,c=l.rstrip('\n').split('\t');rom[n][r.lower()]+=int(c)*2
src=collections.Counter()
for f in ('hin_train.json','hin_valid.json','hin_test.json'):
    for l in open(R+f):
        d=json.loads(l);src[d['source']]+=1;n=d['native word']
        if n in zf: rom[n][d['english word'].lower()]+=1
print(src.most_common(12))
hi=collections.defaultdict(float)
for n,c in rom.items():
    if n not in zf: continue
    t=sum(c.values())
    for r,k in c.items():
        if az.match(r) and 2<=len(r)<=18: hi[r]+=10**zf[n]*k/t
import math
hz={w:math.log10(v)-.3 for w,v in hi.items() if v>0}
for w,(a,b,c,d) in H.items():
    n=a+b+d
    if n>=4 and az.match(w): hz[w]=max(hz.get(w,0),math.log10(n/NH*1e9)-.1)
json.dump(hz,open('hz.json','w'));print('romanized forms',len(hz),sum(v>=2.6 for v in hz.values()),sum(v>=3 for v in hz.values()))
import random
c=[w for w,v in hz.items() if 2.6<=v<3.0 and w not in en];random.seed(1);print(random.sample(c,50));c=[w for w,v in hz.items() if v>=4 and w not in en];print(len(c),random.sample(c,60))
for w in 'nhi nahii bohat bohut kyuki kiyu mujhey krna krne karna thik theek acha achha accha hainn sakoon sukoon bhabhi jhooth khichdi'.split(): print(w,round(hz.get(w,0),1),end=' ')
