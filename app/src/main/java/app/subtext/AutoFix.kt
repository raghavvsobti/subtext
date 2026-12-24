package app.subtext

/** Small typo and contraction fixer. Applied when a word ends. */
object AutoFix {
    private val map: Map<String, String> = (
        "i=I iam=I_am im=I'm ive=I've dont=don't cant=can't wont=won't didnt=didn't doesnt=doesn't isnt=isn't wasnt=wasn't " +
        "arent=aren't werent=weren't couldnt=couldn't wouldnt=wouldn't shouldnt=shouldn't havent=haven't hasnt=hasn't " +
        "hadnt=hadn't thats=that's whats=what's shes=she's theyre=they're youre=you're weve=we've theyve=they've " +
        "youve=you've youll=you'll theyll=they'll itll=it'll theres=there's heres=here's wheres=where's " +
        "teh=the hte=the adn=and nad=and yuo=you waht=what jsut=just nto=not taht=that thier=their wich=which " +
        "recieve=receive definately=definitely tommorow=tomorrow tomorow=tomorrow becuase=because beacuse=because " +
        "untill=until seperate=separate occured=occurred wierd=weird freind=friend beleive=believe goverment=government " +
        "enviroment=environment neccessary=necessary accomodate=accommodate acheive=achieve adress=address " +
        "begining=beginning calender=calendar collegue=colleague comming=coming embarass=embarrass existance=existence " +
        "foward=forward happend=happened immediatly=immediately independant=independent knowlege=knowledge " +
        "occassion=occasion peice=piece publically=publicly realy=really refered=referred succesful=successful " +
        "suprise=surprise truely=truly writting=writing thnaks=thanks thansk=thanks thnks=thanks alot=a_lot " +
        "abotu=about aobut=about woudl=would coudl=could shoudl=should whcih=which wiht=with tihs=this thsi=this " +
        "liek=like konw=know knwo=know soem=some smoe=some tiem=time agian=again alright=alright probaly=probably " +
        "tonite=tonight tommorrow=tomorrow sorrry=sorry plese=please pleas=please thx=thanks pls=please plz=please ofc=of_course idk=I_don't_know " +
        "ofthe=of_the inthe=in_the tothe=to_the onthe=on_the andthe=and_the forthe=for_the atthe=at_the isthe=is_the " +
        "thankyou=thank_you eachother=each_other aswell=as_well ofcourse=of_course noone=no_one infact=in_fact inorder=in_order " +
        "atleast=at_least everytime=every_time eventhough=even_though incase=in_case ontop=on_top goodmorning=good_morning " +
        "frend=friend frnd=friend frends=friends frnds=friends sory=sorry helo=hello shoud=should frist=first thnk=think hapy=happy tody=today thikhai=thik_hai theekhai=theek_hai goodnight=good_night wanna=wanna gonna=gonna"
        ).split(" ").associate { val (a, b) = it.split("="); a to b.replace('_', ' ') }

    /** Words that take a capital: days, months, and a few names everyone types. */
    val proper: Map<String, String> = ("Monday Tuesday Wednesday Thursday Friday Saturday Sunday January February April June July " +
        "August September October November December English Hindi Arabic India Dubai UAE USA Google WhatsApp Instagram YouTube " +
        "iPhone Android Samsung Netflix Uber Christmas Diwali Eid Ramadan").split(" ").associateBy { it.lowercase() }

    /** Returns the corrected word, or null when the word is fine. */
    fun fix(word: String): String? {
        if (word.isEmpty()) return null
        val hit = map[word.lowercase()] ?: return null
        if (hit == word) return null
        val capped = word.length > 1 && word[0].isUpperCase() && hit[0].isLowerCase()
        return if (capped) hit.replaceFirstChar { it.uppercase() } else hit
    }
}
