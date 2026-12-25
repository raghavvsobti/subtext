# Writes assets/emoji_words.txt from emojibase-data and emojilib (npm, both MIT). Run it in a folder with node_modules.
import json,re,sys
A=sys.argv[1]
n=lambda e:e.replace('\ufe0f','').replace('\ufe0e','')
base={n(x['emoji']):x for x in json.load(open('node_modules/emojibase-data/en/data.json'))}
lib={n(k):v for k,v in json.load(open('node_modules/emojilib/dist/emoji-en-US.json')).items()}
STOP=set('with of the and in on a an for to or no: is'.split())
tok=lambda s:[w for w in re.split(r"[^a-z0-9]+",s.lower().replace("’","'").replace("'",'')) if w and w not in STOP]
out=[];miss=[]
for l in open(A+'/emoji.txt'):
    if '\t' not in l: continue
    for e in l.rstrip('\n').split('\t')[1].split(' '):
        if not e: continue
        b=base.get(n(e));k=lib.get(n(e),[])
        if not b and not k: miss.append(e);continue
        name=list(dict.fromkeys(tok(b['label'] if b else k[0])))
        tags=[w for w in dict.fromkeys(t for x in (b.get('tags',[]) if b else []) for t in tok(x)) if w not in name]
        more=[w for w in dict.fromkeys(t for x in k for t in tok(x)) if w not in name and w not in tags]
        out.append('\t'.join([e,' '.join(name),' '.join(tags),' '.join(more)]))
open(A+'/emoji_words.txt','w').write('\n'.join(out)+'\n');print(len(out),'missing',miss)
