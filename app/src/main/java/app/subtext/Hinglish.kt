package app.subtext

/** Hindi written in English letters. Common words plus verb forms built from stems. */
object Hinglish {
    private const val COMMON = """hai hain ho hu hoon hun tha thi hoga hogi honge nahi nahin nhi haan han ji kya kyu kyun kyon kaise kaisa kaisi kab kahan kaha kidhar kaun kon kitna kitni kitne
main mai mein mujhe mujhko mera meri mere hum humko hume humein hamara hamari hamare tum tumhe tumko tumhara tumhari tumhare tu tera teri tere tujhe aap aapka aapki aapke aapko
yeh ye yah woh wo vo voh iska iski iske uska uski uske inka inki inke unka unki unke isko usko inko unko isse usse inse unse yahan yaha wahan waha idhar udhar
maine tumne tune usne isne humne aapne unhone inhone kisne sabne kisi kisiko sabko
aur ya par lekin magar kyunki kyuki isliye toh bhi sirf bas bohot bahut bohat bht thoda thodi thode zyada jyada kam sab sabhi kuch kuchh koi kabhi hamesha abhi ab phir fir baad pehle pahle
aaj kal parso subah shaam raat din dopahar accha acha achha achi acchi acche ache bura buri bure theek thik sahi galat bilkul zaroor jarur shayad pakka sach jhooth jhoot matlab mtlb
yaar yar bhai bhaiya behen didi dost mummy papa maa beta beti bhabhi chacha chachi mama mami nana nani dada dadi ghar kaam paisa paise khana khaana pani paani chai roti sabzi daal chawal
gaya gayi gaye jaana jana jaunga jaungi jayenge jayega jayegi aaya aayi aaye aana aao aaja aunga aungi aayenge aayega aayegi kiya kiye kari karna karta karti karte krna kr kro kardo kardiya karliya
diya diye dena dunga dungi denge dedo dega degi liya liye lena lunga lungi lenge lelo lega legi bolo bola boli bolna batao bataya batana suno suna sunna dekho dekha dekhi dekhna
milo mila mili milna milte milenge milega chalo chala chali chalna chalte chalenge ruko rukna baitho utho socho socha sochna samajh samjho samjha samjhi samajhna pata maloom malum
laga lagi lagta lagti lagte raha rahi rahe rehna rehta rehti rehte chahiye chaiye chahta chahti chahte sakta sakti sakte paya payi wala wali wale mat na naa ko ka ki ke se pe tak saath sath bina
andar bahar upar neeche niche paas pas door dur saamne samne peeche piche agar warna varna jab tab jaise waise vaise aise aisa aisi itna itni itne utna utni
pyaar pyar mohabbat ishq dil jaan jaanu zindagi jindagi khushi khush dukh dukhi gussa naraz naraaz maaf maafi shukriya dhanyavaad namaste alvida swagat mubarak badhai shaadi shadi diwali holi eid
mast badhiya zabardast jabardast bekar bekaar bakwas bakwaas pagal paagal bewakoof bewkoof chup jaldi dheere dhire aaram aram araam mushkil aasan asaan zaroori jaruri arre arey oye abe haina hena
baat baatein sawal sawaal jawab jawaab naam umar saal mahina hafta ghanta kahani gaana gana khel kitab kitaab kamra gaadi gadi rasta raasta sheher shehar gaon desh duniya log aadmi admi aurat
ladka ladki ladke ladkiyan baccha bacha bacche bache bhagwan khuda allah kasam sachi sacchi mazaa maza maja masti mazak mazaak hasi hansi rona roya royi darr himmat bharosa vishwas yakeen yakin
umeed ummeed intezaar intezar yaad yaadein bhool bhul khoya mehenga mehnga sasta khali bhara naya nayi naye purana purani purane bada badi bade chota chhota choti chhoti chote lamba lambi mota patla
sundar khoobsurat khubsurat pyaara pyara pyaari pyari garam thanda thandi meetha mitha teekha tikha namkeen bhookh bhukh pyaas neend nind thaka thaki bimar beemar dawai dawa tabiyat sehat
kapde kapda joota joote rupaye rupay kharcha kamai naukri dhandha daftar chutti chhutti safar yatra ghumna ghoomna pahuncha pahunchi pohoch nikla nikli niklo nikalna wapas vapas wapis
turant filhaal filhal aajkal roz har ek teen char chaar paanch panch saat aath nau das bees sau hazaar hazar lakh crore pehla pehli doosra dusra doosri dusri teesra tisra aakhri akhri
shuru khatam khatm band kholo khula chalu chaalu hua hui hue hota hoti hote hona hogaya hogayi hojayega hojayegi hojao raho rehne chodo chhodo choddo pakdo maaro maara marna jeena jiyo
bachao bachana madad sahara zimmedari kismat naseeb takdeer mauka moka baar dobara firse phirse seedha sidha ulta zara jara kaafi kafi ekdum ekdam poora pura puri poori adha aadha
sara saara saari sari saare sare dono teeno akela akeli akele milke milkar alag tarah tarike tareeka tarika wajah vajah karan kaaran natija faisla irada iraada koshish mehnat kamyabi haar jeet
likho likha likhna padho padha padhna padhai seekho seekha sikha sikhao samay waqt wakt ghadi der deri chale chalein chalen karein karen dekhein bolein milein rahein jaayein jayein aayein
chahe balki yani yaani zahir beshak khair kher sahab sahib janab madam bhaisahab behenji aunty uncle dhyan dhyaan khayal khyal khyaal fikar fikr chinta parwah parvah izzat sharam
besharam badtameez tameez shararat shaitan masoom seedhi bholi bhola chalak chalaak hoshiyar samajhdar zimmedar imaandar sacha saccha jhootha kanjoos ameer gareeb garib
kaisi kaisa haalat halat haal mausam barish baarish garmi sardi thand dhoop hawa badal chand chaand suraj sooraj tara taare aasman zameen jameen paani nadi pahad samundar
khana khaya khayi khaye khaoge piya piyo piyoge soya soyi soye sona jaga jagi uthna baithna rukna hasna hasa hasi rote roti bolta bolti bolte sunta sunti sunte dekhta dekhti dekhte
kahin kahi kabhi kabhie tabhi jabhi abhi sabse kisse jisse jisko jiska jiski jiske jinka jinki jo jab jahan jaha jidhar jitna jitni waisa waisi vaisa jaisa jaisi
apna apni apne khud khudko aapas apnapan humsafar dostana dosti yaari rishta rishte pariwar parivar ghar wale gharwale sasural maayka mehman mehmaan padosi
bolunga bolungi batata batati batate bataunga bataungi batayenge sunao sunaya dikhao dikhaya sikhaya samjhao samjhaya manao manaya bulao bulaya bhejo bheja bhejna bhejdo bhejunga
pooch pucho poocho poocha pucha puchna poochna maango manga mangna rakho rakha rakhna rakhdo uthao uthaya giraya gira giri hatao hataya banao banaya banana banata lagao lagaya lagana
dhoondh dhundh dhoondho dhundho dhunda dhoonda kharido kharida kharidna becho becha bechna pakad pakda pakdi chhod chod choda chhoda maar daal dalo daala dala naach nacho nacha gao gaya
arey waah wah shabash shabaash kamaal kamal gazab gajab jhakaas ekdum sahi bindaas bindas jugaad jugad chalta timepass faltu faaltu bekaar nautanki dramebaaz
kyunke isiliye phirbhi firbhi halanki haalanki jabki taaki taki bajaye alava alawa siwa sivay shukar shukr mehrbani meharbani kripya kripaya zara
mujhse tumse humse aapse tujhse unse inse kisse bhot bahot bohat bht bhut badiya bdiya jldi pta bta chlo apko hmko tmko mko kese kesa kesi thik tk nai krke bss sb kch kuchh yrr scene bakchodi hn hmm"""

    private const val STEMS = "kr kar bol dekh sun chal mil likh padh khel soch samjh bata kha pi ja aa le de rakh baith uth nikal pahunch bhej maang pooch puch bula ruk has ro so ghoom ghum khol dhoondh bana laga dikha sikha suna bacha chala hata utha gira jeet haar bech kharid pakad chhod chod maar daal nach gaa bhool bhul reh ho sak chah lag maan jaan pehchan badal baj bhaag daud kood tod jod kaat dho pehen utaar sambhal sudhar bigad"
    private const val ENDS = "na ne ta ti te o a i e unga ungi enge ega egi oge ogi ke kar ya yi ye un en ein engi kar raha rahi rahe"

    /** Common first names, so they are never "corrected" into other words. */
    private const val NAMES = "aarav aditya ajay akash akshay aman amit amol anil anand ankit ankita anjali anita anu anuj anurag aparna arjun arun aryan asha ashish ashok ayush bharat bhavna chirag deepak deepika dev divya gaurav gauri geeta gopal harish harsh hema isha ishaan jatin jaya jyoti kabir kajal karan kartik kavita kiran komal krishna kunal lakshmi lalit madhu mahesh manish manoj meena meera mohit mukesh naveen neha nidhi nikhil nisha nitin pankaj pooja prakash pranav prashant preeti priya priyanka rachna raghav rahul raj rajat rajesh rakesh ram ramesh rashmi ravi rekha riya rohan rohit ritu sachin sagar sahil sakshi sameer sandeep sangeeta sanjay sapna sarika saurabh seema shalini shashank shikha shilpa shivani shreya shruti shubham shweta siddharth simran sneha sonal sonia suman sumit sunil sunita suresh swati tanvi tarun tushar uday varun vijay vikas vikram vinay vineet vishal vivek yash yogesh " +
        "abdullah ahmed ahmad aisha ali amal amira anas ayesha bilal fahad faisal farah fatima hadi hamza hassan hussain ibrahim imran javed kareem khalid layla maryam mohammed muhammad mustafa nadia noor omar rashid reem saeed salim salma sami sara tariq yasmin yousef yusuf zain zainab zara"

    /** Lines of "word frequency" in the format the word list loader reads. */
    fun lines(): Sequence<String> = sequence {
        for (w in COMMON.split(Regex("\\s+"))) if (w.isNotEmpty()) yield("$w 4.90")
        val ends = ENDS.split(' ')
        for (s in STEMS.split(' ')) {
            yield("$s 4.00")
            for (e in ends) yield("$s$e 3.30")
        }
        for (n in NAMES.split(' ')) if (n.isNotEmpty()) yield("$n 3.20")
    }
}
