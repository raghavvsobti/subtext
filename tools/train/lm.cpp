#include <bits/stdc++.h>
using namespace std;typedef uint64_t u64;typedef uint16_t id;
// ids: 0 <s>, 1 <unk>, 2 <num>, 3 <name>, 4.. words
unordered_map<string,id> V;vector<id> T;vector<uint8_t> wt;
unsigned hsh(u64 k,int s){k*=0x9E3779B97F4A7C15ull;k^=k>>32;k*=0xD6E8FEB86659FD93ull;k^=k>>32;return (unsigned)k;}
void rd(const char*f,int hold,int hv,vector<id>&out){ifstream in(f);string L;long n=0;while(getline(in,L)){n++;if(n%hold==hv)continue;size_t i=0;out.push_back(0);
 while(i<L.size()){unsigned char c=L[i];if(isalpha(c)||c>=0x80&&(c&0xE0)==0xC0){size_t j=i;bool bad=false;while(j<L.size()){unsigned char d=L[j];if(isalpha(d)){j++;continue;}if(d=='\''&&j+1<L.size()&&isalpha((unsigned char)L[j+1])){j++;continue;}if((d&0xE0)==0xC0||(j>i&&(d&0xC0)==0x80&&bad)){bad=true;j++;continue;}break;}
   string w=L.substr(i,j-i);for(char&x:w)x=tolower(x);auto it=V.find(w);out.push_back(bad||it==V.end()?1:it->second);i=j;}
  else if(isdigit(c)){while(i<L.size()&&(isalnum((unsigned char)L[i])||L[i]==':'&&i+1<L.size()&&isdigit(L[i+1])||L[i]=='.'&&i+1<L.size()&&isdigit(L[i+1])))i++;out.push_back(2);}
  else{if((c=='.'||c=='!'||c=='?'||c==';'||c==':'||c=='"'||c=='(')&&out.back()!=0)out.push_back(0);i++;}}}
 out.push_back(0);}
int main(int ac,char**av){double th=atof(av[1]),th2=atof(av[2]);string L;{ifstream f("lmvocab.txt");id k=4;while(getline(f,L))V[L]=k++;}int N=V.size()+4;
 {ifstream f("names.txt");while(getline(f,L))V[L]=3;}{ifstream f("alias.txt");string a,b;while(f>>a>>b)if(V.count(b)&&!V.count(a))V[a]=V[b];}
 vector<id> E,H;rd("en_text.txt",500,7,E);rd("hi_text.txt",300,7,H);fprintf(stderr,"tokens %zu %zu\n",E.size(),H.size());
 vector<double> u(N);double tot=0;for(auto x:E)if(x){u[x]++;tot++;}for(auto x:H)if(x){u[x]+=2;tot+=2;}u[0]=0;
 // sentence end shares id 0: predict <s> as end
 double ends=0;for(size_t i=1;i<E.size();i++)if(E[i]==0&&E[i-1]!=0)ends++;for(size_t i=1;i<H.size();i++)if(H[i]==0&&H[i-1]!=0)ends+=2;
 vector<double> pu(N);for(int i=0;i<N;i++)pu[i]=((i?u[i]:ends)+0.5)/(tot+ends+.5*N);
 // bigrams
 vector<u64> K;K.reserve((E.size()+H.size()*2)/2);
 struct B{uint32_t k;float c;float p;float bow;bool keep;};vector<B> b;
 {unordered_map<uint32_t,float> m;m.reserve(40000000);auto go=[&](vector<id>&t,float w){for(size_t i=1;i<t.size();i++)if(!(t[i]==0&&t[i-1]==0))m[(uint32_t)t[i-1]<<16|t[i]]+=w;};go(E,1);go(H,2);b.reserve(m.size());for(auto&x:m)b.push_back({x.first,x.second,0,1,false});}
 sort(b.begin(),b.end(),[](const B&x,const B&y){return x.k<y.k;});fprintf(stderr,"bigrams %zu\n",b.size());
 vector<double> cu(N),nu(N);for(auto&x:b){cu[x.k>>16]+=x.c;nu[x.k>>16]++;}const double D=.75;
 for(auto&x:b){int a=x.k>>16,w=x.k&65535;x.p=max(0.0,x.c-D)/cu[a]+D*nu[a]/cu[a]*pu[w];double full=x.p,bo=pu[w];x.keep=x.c>=3&&x.c*log(full/bo)>th2;}
 // trigrams, in 16 slices
 struct Tr{u64 k;float c,p;};vector<Tr> tr;auto fb=[&](uint32_t k)->B*{auto it=lower_bound(b.begin(),b.end(),k,[](const B&x,uint32_t y){return x.k<y;});return it!=b.end()&&it->k==k?&*it:nullptr;};
 vector<char> need(b.size());
 for(int s=0;s<16;s++){K.clear();auto go=[&](vector<id>&t,int w){for(size_t i=2;i<t.size();i++){if(t[i-1]==0)continue;if(t[i-2]%16!=s)continue;u64 k=(u64)t[i-2]<<32|(u64)t[i-1]<<16|t[i];for(int r=0;r<w;r++)K.push_back(k);}};go(E,1);go(H,2);sort(K.begin(),K.end());
  size_t i=0;while(i<K.size()){size_t j=i;u64 ctx=K[i]>>16;while(j<K.size()&&K[j]>>16==ctx)j++;double c=j-i;if(c>=6){double n=0;for(size_t a=i;a<j;){size_t e=a;while(e<j&&K[e]==K[a])e++;n++;a=e;}
    for(size_t a=i;a<j;){size_t e=a;while(e<j&&K[e]==K[a])e++;double k=e-a;if(k>=4){B*q=fb((uint32_t)(K[a]&0xFFFFFFFF));double pb=q->p;double p=(k-D)/c+D*n/c*pb;double bo=pb;if(k*fabs(log(p/bo))>th&&p>bo){tr.push_back({K[a],(float)k,(float)p});}}a=e;}}i=j;}fprintf(stderr,"%d ",s);}
 fprintf(stderr,"tri kept %zu\n",tr.size());
 // a kept trigram needs its context bigram; mark. (its shorter form is found by backoff either way)
 for(auto&t:tr){B*q=fb(t.k>>16);if(q)q->keep=true;}
 // backoff weights over kept entries
 vector<double> bw(N,1);{vector<double> sp(N),sb(N);for(auto&x:b)if(x.keep){sp[x.k>>16]+=x.p;sb[x.k>>16]+=pu[x.k&65535];}for(int i=0;i<N;i++)bw[i]=max(1e-4,(1-sp[i]))/max(1e-4,(1-sb[i]));}
 auto pbi=[&](uint32_t k){B*q=fb(k);if(q&&q->keep)return (double)q->p;return bw[k>>16]*pu[k&65535];};
 sort(tr.begin(),tr.end(),[](const Tr&a,const Tr&b){return a.k<b.k;});
 for(size_t i=0;i<tr.size();){size_t j=i;double sp=0,sb=0;while(j<tr.size()&&tr[j].k>>16==tr[i].k>>16){sp+=tr[j].p;sb+=pbi((uint32_t)tr[j].k);j++;}fb(tr[i].k>>16)->bow=max(1e-4,1-sp)/max(1e-4,1-sb);i=j;}
 size_t nb=0;for(auto&x:b)nb+=x.keep;fprintf(stderr,"bi kept %zu\n",nb);
 auto qp=[](double p){return (uint8_t)min(255.0,max(0.0,round(-log10(p)*30)));};auto qb=[](double p){return (uint8_t)min(255.0,max(0.0,round(-log10(p)*60)+60));};
 FILE*o=fopen("lm.bin","wb");auto w4=[&](uint32_t x){fputc(x>>24,o);fputc(x>>16&255,o);fputc(x>>8&255,o);fputc(x&255,o);};
 uint32_t cb=nb/.82+7,ct=tr.size()/.82+7;w4(0x53544C31);w4(N);w4(cb);w4(ct);for(int i=0;i<N;i++){fputc(qp(pu[i]),o);}for(int i=0;i<N;i++)fputc(qb(bw[i]),o);
 vector<uint16_t> f(cb);vector<uint8_t> p(cb),g(cb);for(auto&x:b)if(x.keep){unsigned h=hsh(x.k,0);uint16_t t=(h>>16)|1;u64 i=(u64)(h&0xFFFFFFFFu)*cb>>32;
   // slot from a second mix so it is independent of the fingerprint
   unsigned h2=hsh(x.k^0x5bd1e995ull,1);i=(u64)h2*cb>>32;while(f[i])i=(i+1)%cb;f[i]=t;p[i]=qp(x.p);g[i]=qb(x.bow);}
 for(auto x:f){fputc(x>>8,o);fputc(x&255,o);}fwrite(p.data(),1,cb,o);fwrite(g.data(),1,cb,o);
 vector<uint16_t> f3(ct);vector<uint8_t> p3(ct);for(auto&x:tr){unsigned h=hsh(x.k,0);uint16_t t=(h>>16)|1;unsigned h2=hsh(x.k^0x5bd1e995ull,1);u64 i=(u64)h2*ct>>32;while(f3[i])i=(i+1)%ct;f3[i]=t;p3[i]=qp(x.p);}
 for(auto x:f3){fputc(x>>8,o);fputc(x&255,o);}fwrite(p3.data(),1,ct,o);fclose(o);
 // next-word lists for the strip
 {vector<string> name(N);for(auto&x:V)if(x.second>3&&(name[x.second].empty()))name[x.second]="";ifstream f("lmvocab.txt");id k=4;while(getline(f,L))name[k++]=L;FILE*q=fopen("next.tsv","w");for(size_t i=0;i<b.size();){size_t j=i;while(j<b.size()&&b[j].k>>16==b[i].k>>16)j++;int a=b[i].k>>16;vector<pair<float,int>> v;for(size_t z=i;z<j;z++){int w=b[z].k&65535;if(w>3&&b[z].c>=8)v.push_back({b[z].c,w});}partial_sort(v.begin(),v.begin()+min<size_t>(v.size(),60),v.end(),greater<>());if(v.size()>60)v.resize(60);if(a!=1&&a!=2&&a!=3&&v.size()){fprintf(q,"%s\t%.0f",a?name[a].c_str():"<s>",cu[a]);for(auto&x:v)fprintf(q," %s:%.0f",name[x.second].c_str(),x.first);fprintf(q,"\n");}i=j;}}
}
