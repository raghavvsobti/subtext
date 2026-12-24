# writes the four asset files
import json,shutil,re
A='/home/claude/subtext/app/src/main/assets/'
one,phr,soft,sur,sn=json.load(open('/home/claude/train/proper.json'));sur=set(sur);sn=set(sn)
with open(A+'names.txt','w') as f:
    for w in sorted(one):
        d=one[w]; f.write((w if d==w.capitalize() else d)+('^' if w in sur else '')+'\n') if w.isalpha() else f.write(d+'\n')
    for p in sorted(phr): f.write(phr[p]+'\n')
    for w in sorted(soft): f.write('~'+w+('^' if w in sn else '')+'\n')
shutil.copy('/home/claude/train/vocab.txt',A+'words.txt');shutil.copy('/home/claude/train/lm.bin',A+'lm.bin')
n=0
with open(A+'pairs.txt','w') as f:
    for l in open('/home/claude/train/next.tsv'):
        a,r=l.rstrip('\n').split('\t');p=[x.rsplit(':',1) for x in r.split(' ')[1:]]
        p=[w for w,c in p if int(c)>=40 and w not in('fuck','fucking','shit','bitch','ass','sex','cock','pussy','dick','whore','slut','nigger','nigga','cunt','asshole','chutiya','madarchod','bhenchod','behenchod','randi','gandu','chut','lund')][:6]
        if a!='<s>' and p: f.write(a+'\t'+' '.join(p)+'\n');n+=1
print(n)
