# adds the chat-style lines to the Hinglish training text
import pandas as pd,re
d=pd.read_parquet('raw2/ib.parquet')
bad={'fast_thumbs_heavy','autocorrect_victim','no_spacer'}
g=d[(d['mode']!='surgical')&(~d.persona.isin(bad))]
t=open('bak/hi_text.txt').read()
ls=[re.sub(r'\s+',' ',x).strip() for x in g.roman]
chat=[x for x,m in zip(ls,g['mode']) if m!='sentence'];news=[x for x,m in zip(ls,g['mode']) if m=='sentence']
with open('hi_text.txt','w') as f:
    f.write(t.rstrip('\n')+'\n')
    for r in range(3): f.write('\n'.join(chat)+'\n')
    f.write('\n'.join(news)+'\n')
print(len(chat),len(news))
