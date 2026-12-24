// two- and three-word runs of Capitalised words mid-sentence, against how often the same words appear uncapitalised
#include <cstdio>
#include <string>
#include <vector>
#include <unordered_map>
#include <iostream>
using namespace std;struct C{unsigned c=0,o=0;};
int main(){ios::sync_with_stdio(0);unordered_map<string,C>m;m.reserve(20000000);string L;vector<pair<string,int>>t;
for(int pass=0;pass<2;pass++){cin.clear();cin.seekg(0);while(getline(cin,L)){t.clear();size_t i=0;bool st=true;int up=0,lo=0;for(char c:L){if(c>='A'&&c<='Z')up++;else if(c>='a'&&c<='z')lo++;}if(up>lo)continue;
 auto fl=[&](){for(int n=2;n<=3;n++)for(size_t a=0;a+n<=t.size();a++){bool cap=true,start=false;for(int k=0;k<n;k++){if(t[a+k].second==0)cap=false;if(t[a+k].second==2)start=true;}if(start||(pass==0&&!cap))continue;string z=t[a].first;for(int k=1;k<n;k++)z+=" "+t[a+k].first;if(pass==0)m[z].c++;else{auto it=m.find(z);if(it!=m.end()&&!cap)it->second.o++;}}t.clear();};
 while(i<L.size()){unsigned char c=L[i];if(isalpha(c)){size_t j=i;while(j<L.size()&&(isalpha((unsigned char)L[j])||(L[j]=='\''&&j+1<L.size()&&isalpha((unsigned char)L[j+1]))))j++;string w=L.substr(i,j-i);bool cap=isupper(w[0]);for(char&x:w)x=tolower(x);t.push_back({w,st?2:cap});st=false;i=j;}
 else{if(c!=' '){fl();if(c!=','&&c!=';')st=true;}i++;}}fl();}
 if(pass==0)for(auto it=m.begin();it!=m.end();){if(it->second.c<25)it=m.erase(it);else++it;}}
for(auto&p:m)printf("%s\t%u\t%u\n",p.first.c_str(),p.second.c,p.second.o);}
