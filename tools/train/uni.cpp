// word -> counts: lower mid-sentence, Capitalised mid-sentence, ALLCAPS, sentence start
#include <cstdio>
#include <string>
#include <unordered_map>
#include <iostream>
using namespace std;struct C{unsigned l=0,c=0,a=0,s=0;};
int main(){ios::sync_with_stdio(0);unordered_map<string,C>m;m.reserve(4000000);string L;
while(getline(cin,L)){size_t i=0;bool st=true;int up=0,lo=0;for(char c:L){if(c>='A'&&c<='Z')up++;else if(c>='a'&&c<='z')lo++;}if(up>lo)continue;
 while(i<L.size()){unsigned char c=L[i];if(isalpha(c)){size_t j=i;while(j<L.size()&&(isalpha((unsigned char)L[j])||(L[j]=='\''&&j+1<L.size()&&isalpha((unsigned char)L[j+1]))||(unsigned char)L[j]>=0x80))j++;
  string w=L.substr(i,j-i);bool cap=isupper(w[0]);int u=0;bool ok=w.size()<=24;string z=w;for(char&x:z){if((unsigned char)x>=0x80)ok=false;if(isupper(x)){u++;x=tolower(x);}}
  if(ok){auto&q=m[z];if(st)q.s++;else if(u>1&&u==(int)w.size())q.a++;else if(cap)q.c++;else q.l++;}st=false;i=j;}
 else{if(c=='.'||c=='!'||c=='?'||c==':'||c=='"'||c=='-'||c==0xE2||c=='('||c=='['||c=='*'||c=='#')st=true;i++;}}}
for(auto&p:m){auto&q=p.second;if(q.l+q.c+q.a+q.s>=3)printf("%s\t%u\t%u\t%u\t%u\n",p.first.c_str(),q.l,q.c,q.a,q.s);}}
