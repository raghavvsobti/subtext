exec(open('/home/claude/train/proper.py').read())
wordre=re.compile(r"^[A-Za-z']+$")
one={};phr={}      # lower -> display
strong=set();soft_c=set()
def addp(d,st=False):
    ks=d.split(' ')
    if not all(wordre.match(k) for k in ks): return
    if len(ks)==1:
        k=d.lower(); one[k]=d
        if st: strong.add(k)
    elif len(ks)<=5: phr[d.lower()]=d
for l in open('curated.txt'):
    if l[0]=='#': continue
    for d in l.strip().split(';'):
        if d.lower() in AMB: soft_c.add(d.lower())
        else: addp(d,True)
soft=set(soft_c)
def lookslikeocr(w): return 'i' in w and any(en.get(w[:i]+'l'+w[i+1:],0)>=4 for i,c in enumerate(w) if c=='i') and U.get(w,(0,0,0,0))[1]<4000 and en.get(w,0)<3.2
near=[set() for _ in range(26)]
rows=[("qwertyuiop",0),("asdfghjkl",.5),("zxcvbnm",1.5)];pos={c:(o+i,r) for r,(s,o) in enumerate(rows) for i,c in enumerate(s)}
adj={a:[b for b in pos if b!=a and abs(pos[a][1]-pos[b][1])<=1 and abs(pos[a][0]-pos[b][0])<=1.01] for a in pos}
def typo_of(w,mn):
    for i in range(len(w)):
        for c in adj[w[i]]:
            if en.get(w[:i]+c+w[i+1:],0)>=mn: return True
        if i+1<len(w) and w[i]!=w[i+1] and en.get(w[:i]+w[i+1]+w[i]+w[i+2:],0)>=mn: return True
        if en.get(w[:i]+w[i+1:],0)>=mn: return True
    for i in range(1,len(w)+1):
        for c in 'abcdefghijklmnopqrstuvwxyz':
            if en.get(w[:i]+c+w[i:],0)>=mn+.3: return True
    return False
n0=len(one)
# 1. words English text always capitalises
for w,(l,c,a,s) in U.items():
    if not az.match(w) or len(w)<3 or w in one: continue
    t=l+c+a
    if t<20 or (c+a)/t<.93 or c<a: continue
    if w in AMB and not((c+a)/t>=.97 and c>=300 and hl(w)<150): soft.add(w);continue
    if en.get(w,0)<2.7 and W[w]<6: continue
    if lookslikeocr(w): continue
    if hl(w)>=100 and w not in WHITE and c<300: soft.add(w);continue
    if c<150 and typo_of(w,5.6): soft.add(w);continue
    one[w]=w.capitalize()
n1=len(one)
# 2. people from India, Pakistan, the Gulf and the rest, by how many notable people carry the name
for w in W:
    if len(w)<3 or w in one or not az.match(w): continue
    a,b=WS[w],W[w]
    if not(a>=6 or b>=25): continue
    l,c=low(w),cap(w)
    amb=w in AMB or l>max(4,c*.12) or en.get(w,0)>=4.6 and c<50 or (hl(w)>=100 and w not in WHITE and c<100)
    if amb: soft.add(w);continue
    if a<60 and c<100 and typo_of(w,5.4 if len(w)<=4 else 5.0): 
        if a>=25: soft.add(w)
        continue
    one[w]=w.capitalize()
n2=len(one)
# 3. places
CC={'IN':40000,'AE':0,'PK':100000,'SA':100000,'QA':0,'OM':0,'KW':0,'BH':0,'US':90000,'GB':80000,'CA':100000,'AU':100000,'LK':50000,'NP':50000,'BD':200000}
pl={}
for l in open('raw/cities15000.txt'):
    f=l.split('\t');nm=f[2];cc=f[8];pop=int(f[14] or 0)
    if pop>=CC.get(cc,250000) or f[7]=='PPLC': pl[nm]=max(pl.get(nm,0),pop)
for l in open('raw/countryInfo.txt'):
    if l[0]!='#': f=l.split('\t');pl[f[4]]=10**8
for l in open('raw/admin1.txt'):
    f=l.split('\t')
    if f[0].split('.')[0] in('IN','US','AU','CA','PK','AE'): pl[re.sub(r'^(State|National Capital Territory) of ','',f[2])]=10**7
for nm,pop in pl.items():
    ks=nm.replace('-',' ').split(' ')
    if not all(re.match(r"^[A-Z][a-z]+$",k) for k in ks): continue
    k=nm.lower().replace('-',' ')
    if len(ks)>1:
        if len(ks)<=3 and min(map(len,ks))>=3 and (pop>=150000 or pop>0 and cc in('AE',)) and not all(en.get(x,0)>=4.3 and low(x)>cap(x) for x in ks): phr.setdefault(k,' '.join(ks))
        continue
    if k in one or len(k)<4: continue
    if k in AMB or low(k)>max(4,cap(k)*.12) or hl(k)>=60 and cap(k)<100 or en.get(k,0)>=4.6: soft.add(k);continue
    if pop<3000000 and cap(k)<100 and typo_of(k,5.2): continue
    one[k]=k.capitalize()
n3=len(one)
# 4. phrases English always capitalises, when a part is a known proper word and it is common
for l in open('phr.tsv'):
    k,c,o=l.rstrip('\n').split('\t');c=int(c);o=int(o);ks=k.split()
    if c<200 or o>c*.06 or k in phr: continue
    if ks[0] in('miss','lord','mr','mrs','dr','lady','sir','the','master','king','queen','father','brother','uncle','aunt','saint','captain','detective','agent','major','general','colonel','sister','president','professor','inspector','lieutenant','sergeant','herr','commander','count','prince','princess','doctor','officer','monsieur','madame','judge'): continue
    if not all(az.match(x) and len(x)>1 and x in en for x in ks) or ks[-1] in('and','of','the','is'): continue
    if all(x in one for x in ks): continue        # the single words already handle it
    if not any(x in one for x in ks): 
        if c<150 or o>c*.03: continue
    phr[k]=' '.join(one.get(x,x.capitalize()) for x in ks)
soft-=set(one)
last=collections.Counter();tot=collections.Counter()
for c in 'IN PK BD NP LK GB AU CA PH'.split():
    for r in list(csv.reader(open(f'raw/wd_{c}.csv')))[1:]:
        t=r[0].lower().split() if r else []
        if len(t)>1:
            last[t[-1]]+=1
            for x in t: tot[x]+=1
sur={w for w in one if last[w]>=15 and last[w]>=.75*tot[w]}
softname={w for w in soft if W[w]>=20 and w not in ('will','may','an','so','to','can','the','and','is','are','do','am')}
if __name__=='__main__':
    print('curated',n0,'english',n1-n0,'people',n2-n1,'places',n3-n2,'total',len(one),'phrases',len(phr),'soft',len(soft))
    import random;random.seed(4);L=list(one)
    print(random.sample(L[n1:n2],50));print(random.sample(L[n2:n3],40));print(random.sample(list(phr),60));print(random.sample(sorted(soft),70))
    print({w:one.get(w,'soft' if w in soft else None) for w in 'rahul priya mumbai karan deepak asha kiran will rose thier raghav sharjah kashmir uday khan ahmed sakshi pooja jumeirah nice march teh shivani tanvi muhammed zainab sneha tejas nidhi'.split()})
    print('surnames',len(sur),'soft names',len(softname));json.dump([one,phr,sorted(soft),sorted(sur),sorted(softname)],open('proper.json','w'))
