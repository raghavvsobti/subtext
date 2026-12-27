# every form of every Hindi verb, in the spellings people use
import collections,re
STRICT='ta ti te na ne ni kar ke unga ungi oge ogi enge ega egi o iye u'.split()
FUT={'unga','ungi','oge','ogi','enge','ega','egi'}
CONS=STRICT+'a i e ein un oon oonga oongi engi iyega wa wana wane wani wata wati wate wao wake waya wayi waye waunga wayenge wayega wado wadi waiye'.split()
VOW='ta ti te na ne ni kar ke unga ungi oge ogi enge engi ega egi yenge yega yegi o ya yi ye iye iyega yiye u oon un'.split()
def stems(H):
    c=collections.defaultdict(dict)
    for w,n in H.items():
        for e in STRICT:
            if w.endswith(e) and len(w)-len(e)>=2: c[w[:-len(e)]][e]=n
    out={}
    for s,d in c.items():
        core=[e for e in ('ta','ti','te','na','ne','kar') if e in d]
        if len(d)>=7 and len(core)>=4 and len(FUT&set(d))>=2 and sum(d.values())>=60: out[s]=sum(d.values())
    return out
def drop(w):
    # btana for batana, smjh for samajh: a short "a" left out
    out=set()
    idx=[i for i in range(1,len(w)-1) if w[i]=='a' and w[i-1] not in 'aeiou' and w[i+1] not in 'aeiou']
    for i in idx: out.add(w[:i]+w[i+1:])
    if len(idx)>1: out.add(''.join(c for i,c in enumerate(w) if i not in idx))
    return out
def norm(w):
    # spellings that sound the same share this form
    w=w.replace('chh','ch').replace('ph','f').replace('w','v').replace('z','j').replace('aa','a').replace('ee','i').replace('oo','u').replace('ou','o')
    w=re.sub(r'(.)\1+',r'\1',w)
    return re.sub(r'n(?=[bcdgjkpt])','',w)
def forms(s):
    return {s+e for e in (VOW if s[-1] in 'aeiou' else CONS)}
if __name__=='__main__':
    H={l.split('\t')[0]:sum(map(int,l.rstrip().split('\t')[1:])) for l in open('uni_hi.tsv')}
    S=stems(H);print(len(S),sorted(S,key=lambda x:-S[x])[:400])
