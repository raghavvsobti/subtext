import csv,json,re,collections,math
exec(open('vocab_load.py').read())
az=re.compile(r'^[a-z]+$')
LOWIN=('IN','PK','BD','NP','LK','AE','SA','EG','LB','JO','PH');W=collections.Counter();WS=collections.Counter()
for c in 'IN PK BD NP LK AE SA EG LB JO PH GB AU CA'.split():
    for r in list(csv.reader(open(f'raw/wd_{c}.csv')))[1:]:
        if not r: continue
        t=[x for x in re.split(r"[\s\-]+",r[0]) if re.match(r"^[A-Z][a-z]+$",x)]
        if len(t)<1: continue
        for x in set(t):
            W[x.lower()]+=1
            if c in LOWIN[:10]: WS[x.lower()]+=1
def low(w): return U.get(w,(0,0,0,0))[0]
def cap(w): return U.get(w,(0,0,0,0))[1]+U.get(w,(0,0,0,0))[2]
def hl(w): return H.get(w,(0,0,0,0))[0]+H.get(w,(0,0,0,0))[3]
AMB=set("""kar magar jahan wali jana sundar pooja haq umar kamal roshan raja jay chand aya jan shahi anu prem charan lal tara dev amal ameer khair bandar seth mandal bora maya jaya maha sardar mumtaz rabi akash prabhu kaushal hari saif mona chandan mitra jung siva bai sher anant dhar kalam azad kaur karam nand ranga misra nabi salem robin suman jain neelam sagar anand suraj asha kiran sapna khushi jyoti deepak karan bharat darshan vikas surya kalpana vasant shri seema prakash mubarak mala kala lata mani nikki dil jaan pyare kajal komal sona heera moti raat chandni shanti aman sahil saral saransh ankur anuj jeet vijay ajay kirti shakti bhakti mukti aarti arti puja poornima swapna sandhya usha aasha roshni noor nur hawa zara sana aks aastha astha madhu mohan raj rani raja maharaja maharaj bhagat bihari kalyan pushpa kusum lakshya manan mann man maan param pavan pawan pragati prerna sanskar sakshi samay sanjeevani shaan shan sharan shikhar soch tej tejas uday umang utsav varsha vidya vinay vishwas yash hasan sultan shaheen malik sarkar nath nanda gul sahar kant acharya pradhan adhikari bhai didi baba dada nana mama chacha amma abba beta babu guru pandit shah nawab mirza sheikh ustad allah
will mark rose may march april june august art bill bob don drew frank gene grace grant hope jack jade jay jean joy ken lance lee mary max melody miles nick norm olive pat penny pearl peg ray rich rick rob robin rock rod ruby rusty sandy skip sky star sue ted terry tom tony violet wade ward warren amber angel april ash autumn brandy brook brooke buck buddy candy carol chase chip chuck clay cliff cole colt crystal daisy dale dawn dean destiny dick dusty earl eve faith faye fern ginger glen hazel heather holly hunter iris ivy jasmine junior jewel lily major marina mason mercy pierce poppy porter princess queenie reed royal sage serenity sterling summer tiffany tucker trinity victor virginia wally woody worth young long short brown white black green gray grey king knight page parker potter price reader rice roman sharp singer small smith stone street swift taylor turner walker watts weaver webb west north south east wise wolf wood woods best bird bishop black bond bush butler carpenter carter case church cook cooper cross day field fish fisher foster fox gardener garner glass gold golden goodman hall hand harper hill hood house jordan justice keen lake lamb lane law lord love low marshall mercer mills moon moore moss nice noble outlaw park peacock pool pope post power pride quick reading reason rivers rose rush sales savage shepherd shine silver singh? snow speaker sparks spring storm strong sweet temple thorn town trice waters way wells winter wright
turkey china polish mobile bath split orange nice reading cork phoenix buffalo hamburg? frankfurter? bengal java bali man of same date batman most van bar ho hue ha ye mon mom dad mum mommy daddy sir madam mister doctor captain sergeant judge officer father mother sister brother uncle aunt auntie grandma grandpa grandfather grandmother lord lady king queen president professor general colonel lieutenant detective inspector agent god gods lordship mama papa nanny internet bible earth heaven congress senate parliament state navy army marine marines police court house union square avenue road street river bay hotel hospital school university college museum bank company club department ministry prince baron duke count sheriff chief boss coach madame miss mrs mr ms dr rev st mt lt sgt capt gen col prof honey darling dear baby
noon lulu salik careem? careful del la el al de di da le los las san santa saint van von der den bin ibn abu abd ul ur bint ram roma lima cam pan dan ali? mo ed al sal cal val hal ty cy vi mi jo bo lu li xi yu wu hu ma mu na an en on it us un nu om id ada ana ava ela eli eva ida ina ira isa ivo kai kim lea lia lin liu liz lou luz mae mia moe nan ned noe ola ora oto pia pio que rae ria ron rui sam? sol tai tam tao tim? tia tio tod uma una uri van vic wes xia yan yao yin yue zac zed zeb zoe?
""".replace('?','').split())
WHITE=set("ali sam tim ana ava eva mia kim zoe ed? singh jordan taylor smith jack bob bill? tom tony ken nick ted mary jean robin? parker carter harper cooper marina? virginia tiffany terry jasmine raj vijay ajay mohan uday vinay malik karan suraj deepak anuj shah pooja jaya usha".replace('?','').split())&set("ali sam tim ava eva mia kim zoe singh taylor smith tom tony ken nick ted mary jean virginia tiffany terry raj vijay ajay uday vinay malik karan deepak anuj pooja harper cooper carter jordan parker".split())
AMB-=WHITE
NEVER=set("i'm i'll i've i'd i ioved ii iii iv ok tv dvd okay hmm cos").union()

WHITE|=set("priya priyanka shah shukla riya rahmat salman suraj sunita karan ganesh anjali kavita vikram khan kapoor kohli gandhi modi singh sarah khalifa sachin sameer amit rohan neha akshay meera nisha abhishek ankit raghav".split());AMB-=WHITE
AMB|=set("sham kaal lo hath kale lag dost khair bagh bagha gaya sagai puri dal pal kali tel tal".split())

AMB|=set("lena maine karen mei hua teri roop jee bach lana varna mahal sahara josh anya hans baitha dara saman makki rog lok sena chia jane led pr hr excel zoom slack notion discord outlook puma gemini mars messenger intel chrome emi neet ist dha pan rss lic realme vivo ajio bodh khar gali sunny kochi? rajkot? hatta".replace("kochi? rajkot?","").split())

WHITE|=set("china mr mrs".split());AMB-=WHITE

WHITE|=set("aarav aditi aniket arnav bhavesh darshan harshit ishaan kritika nishant prateek ritika sarthak srishti ujjwal sobti juneja nair reddy mehta bali vikas jyoti sakshi".split());AMB-=WHITE
