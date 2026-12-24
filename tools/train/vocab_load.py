import json
en={l.split()[0]:float(l.split()[1]) for l in open('/home/claude/train/words_old.txt')}
U={};H={}
for l in open('/home/claude/train/uni_en.tsv'):
    w,*x=l.rstrip('\n').split('\t');U[w]=tuple(map(int,x))
for l in open('/home/claude/train/uni_hi.tsv'):
    w,*x=l.rstrip('\n').split('\t');H[w]=tuple(map(int,x))
hz=json.load(open('/home/claude/train/hz.json'))
