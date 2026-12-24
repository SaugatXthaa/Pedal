package com.scriptura.metropulse.songs

/* Built-in songbook seed — the exact same 5 bhajans the web app ships in
 * songsSeed.js. They are always available offline; the full 1,987-song
 * book is fetched from the repo's public/songs JSON on demand. */

data class SeedSong(
    val id: String,
    val number: Int?,
    val title: String,
    val book: String,
    val mainChords: String,
    val beat: String,
    val nepaliLyrics: String?,
    val romanizedLyrics: String?,
)

val SEED_SONGS: List<SeedSong> = listOf(
    SeedSong(
        id = "s1",
        number = 3,
        title = "Ishwor Maharajalai",
        book = "bhajan",
        mainChords = "G",
        beat = "3/4",
        nepaliLyrics = """१: [G]ईश्वर [D]महाराजलाई [G]गर [Am][D7][G]प्रणाम,
अै मान उनकागुण, [G]सामर्थ र [A7][D]प्रेम,
जो [Em]हाम्रा छन्दाल र [C]रक्षक [G]सधैं, [D]
जो [C]बसछन् [D]प्रतापमा [C]पहिरनस्तुतकालाई। [D7][G]

२: [G]प्रताप [D]अनितेज [G]तगरप्रकाश, [Am][D7][G]
हो [D]बस्त्रउज्यालो, [G]डेरा [A7][D]आकाश,

कोरस :
ईश्वरको [C]प्रेम कति प्रशस्त, छ बहुमूल्य [F]अपार [G7][C]""".trimIndent(),
        romanizedLyrics = """1: [G]ishwor [D]maharaajalaai [G]gara pranaam, [Am][D7][G]
añ maan unkaagun, [G]saamartha ra [A7][D]prem,
jo [Em]haamraa chandhaal ra [C]rakchyek [G]sadhaiñ, [D]
jo [C]baschan [D]prataapmaa [C]pahiranastutakaalai. [D7][G]

2: [G]prataap [D]anitej [G]tagaraprakaash, [Am][D7][G]
ho [D]bastraujyaalo, [G]deraa [A7][D]aakaash,

chorus:
ishworko [C]prem kati prashasta, cha bahumulya [F]apaar [G7][C]""".trimIndent(),
    ),
    SeedSong(
        id = "s2",
        number = 15,
        title = "Ishworko Prem Cha",
        book = "bhajan",
        mainChords = "C",
        beat = "3/4",
        nepaliLyrics = """१: [C]ईश्वरको प्रेम छ कतिमहान्, [F]वर्णन [C]गरी नसकिने, [G7][C]
तारागणदेखि [F]अड्डाउघ्य्, [C]पातालसम्म फैलिएको, [G7][C]
विशामरहित [F]आत्माकोलागि, [C]ईश्वरले पुत्र दिए, [G7][C]
पापको [F]कालो दागलाई मेटाई, [C]हिउँ जस्तो सेतो पार। [G7][C]

२: अफ्सोसी दिन जब बिनेछन्, सांसारिक राज्य नाश हुनेछ,
प्रथेना नगर्ने, हरेक जन मृत्यु भनी बोलाउनेछ,
ईश्वरको प्रेम रहने अड्डैं, कति छ दुद्र र महान्,
अनुग्रह आदम वंशलाई, भनी गाउनेछन् दुतगण।

३: समुद्र मसीले भरेको, आकाश पन्भएको भए,
हर रुखको डाँठ कलम बनेको, र हरेक मानिस लेखक भए,
लेखन ईश्वरको महान् प्रेम, समुद्र सुकिजान्थ्यो,
न त अटाउँथ्यो आकाशमा, वर्णन त्यो दिव्य प्रेमको।

कोरस :
ईश्वरको [C]प्रेम कति प्रशस्त, छ बहुमूल्य [F]अपार [G7][C]""".trimIndent(),
        romanizedLyrics = """1: [C]ishworko prem cha kati mahaan, [F]barnan [C]gari nasakine, [G7][C]
taaraaganadekhi [F]addaaujhy, [C]paataalsamma failiyeko, [G7][C]
bishraam rahit [F]aatmaako laagi, [C]ishworle putra diye, [G7][C]
paapko [F]kaalo daaglaai metaai, [C]hiun jasto seto paar. [G7][C]

2: afsosi din jab binenechhan, saamsaarik raajya naash hunechha,
prathena nagarne, harek jan mrityu bhani bolaaunechha,
ishworko prem rahne addaain, kati chha dudra ra mahaan,
anugraha aadam banshlaai, bhani gaaunenechhan dutagan.

3: samudra masile bhareko, aakaash panbhareko bhaye,
har rukhko daanth kalam baneko, ra harek maanis lekhak bhaye,
lekhan ishworko mahaan prem, samudra sukijaanthyo,
na ta ataauthyo aakaashmaa, varnan tyo divya premko.

chorus:
ishworko [C]prem kati prashasta, cha bahumulya [F]apaar [G7][C]""".trimIndent(),
    ),
    SeedSong(
        id = "s3",
        number = 21,
        title = "Aaja Feri Bhettayo",
        book = "bhajan",
        mainChords = "C",
        beat = "4/4",
        nepaliLyrics = null,
        romanizedLyrics = """     [C] [Am]                      [F]
([C]Aaja  feri bheTTaayo )×2 tapaaiñ-ko
              [C]
anugraha-le
[C] [Am]             [F]                    [C]
([C]Ani  feri meTaayo )×2 mero adharma-laai
[C]     [Am]                                [F]
([C]GhamaNDa garne Thaauñ nai chaina )×2
                  [C]
tapaaiñ-ko krus aghi
[C]                                       [Am]
([C]Lathaa-lingagai hun-cha jivan tapaaiñ-ko
anugraha binaa,
[G]                    [Am]
Astitwa kahaañ rahan-cha tapaaiñ-le
         [F]
na-thaame-samma)×2

[C]   [Am]                   [F]   [C] [Am]
Mero baare sadhaiñ bhari  asal kuraa socnu
     [F]                    [C]
hune, mero aafno tapaaiñ
[C]    [Am]                   [F]             [F]
Harek pala merai laagi pitaa aghi ubhi-dine,
              [C]
tapaaiñ mero Yeshu
[C]   [Am]                  [F]      [C]  [Am]
TuT-cha jaba mero riday  tapaaiñ mero najik
      [F]
basi ma-sangai runu-huncha
[C]                             [Am]
([C]Yesai-le najik-maa aauñ-chu tapaaiñ-ko
parvati-lai cumpna)""".trimIndent(),
    ),
    SeedSong(
        id = "s4",
        number = 34,
        title = "Achammako Anugrahale",
        book = "bhajan",
        mainChords = "C",
        beat = "4/4",
        nepaliLyrics = """    [C]           [F]        [C]
१: अचम्मको अनुग्रहले
     [Am]   [D]            [G]
बाँच्यो तुच्छ प्राण मेरो
[C]                [F]               [C]
हराएको थिएँ अब पाएको छु
    [Am]   [G]     [C]
अन्धो देख्ने भएँ।

    [C]             [F]      [C]
२: अनुग्रहले ईश्वरको भय
   [Am]    [D]      [G]
अनुग्रहले शान्ति
[C]                [F]                  [C]
कस्तो अमूल्य स्वाद अनुग्रहको
   [Am]    [G]       [C]
जब विश्वास गरेँ।

    [C]                 [F]   [C]
३: अनेकौँ जोखिम परीक्षा
    [Am]   [D]     [G]
भएर आइपुगेँ,
[C]                      [F]                [C]
यहाँसम्म ल्याउने त्यो अनुग्रहले
    [Am]      [G]       [C]
पुग्नेछ स्वर्ग मै।

    [C]                [F]       [C]
४: प्रभुको वाचा भलाईको
    [Am]     [D]    [G]
यो मेरो भरोसा
[C]                 [F]            [C]
उहाँ नै मेरो सूर्य र ढाल""".trimIndent(),
        romanizedLyrics = """     [C]              [F]        [C]
1:  Acamma-ko anugraha-le
       [Am]     [D]                  [G]
Baañcyo tuc-cha praaN mero
[C]                      [F]                 [C]
Haraaye-ko thiyañ aba paaiye-ko chu
    [Am]        [G]           [C]
Andho dekhne bhayeñ.

     [C]              [F]         [C]
2:  Anugraha-le ishwor-ko bhaya
    [Am]         [D]       [G]
Anugraha-le shaanti
[C]                   [F]                   [C]
Kasto amulya swaada anugraha-ko
    [Am]      [G]           [C]
Jaba bishwaas gareñ.

     [C]                  [F]    [C]
3:  Anekauñ jokhim parikchyaa
     [Am]     [D]       [G]
Bhayera aaipugeñ,
[C]                        [F]                 [C]
Yahaañ-samma lyaaune tyo anugraha-le
     [Am]         [G]         [C]
Pugne-chu sworga mai.

     [C]               [F]         [C]
4:  Prabhu-ko baacaa bhalaai-ko
     [Am]       [D]     [G]
Yo mero bharosaa
[C]                  [F]             [C]
Uhaañ nai mero surya ra Dhaal""".trimIndent(),
    ),
    SeedSong(
        id = "s5",
        number = 47,
        title = "Aaja Feri Ma",
        book = "bhajan",
        mainChords = "F",
        beat = "4/4",
        nepaliLyrics = """  [F]          [A#]                [C]         [F]
( आज फेरी म, परमेश्वरलाई भेटुन आएको छु
[F]           [A#]                  [C]        [F]
आनन्दित छु म, परमेश्वरलाई जान्न पाएको छु ) २
      [Cm]                    [A#]
र उहाँले उहाँले पठाउनु भएको
[C]
ख्रीष्टलाई चिन्न पाएको छु
[F]         [A#]
आज फेरी म.......

          [F]                          [A#]
अनन्त जीवन भनेको के हो भन्नी सोध्नु भने कसैले
          [C]
येशूलाई चिन्नु ने, पितालाई चिन्नु ने
[A#]             [F]
अनन्त जीवन हो पापको धमा हुनछ (कसरी)२
       [A#]
भन्नी खोज्छुन भने कसैले
          [C]
येशूको रगत जो क्रुशमा बगेको
[A#]                 [F]                       [C]
पापलाई घुनलाई हो विश्वास गरी खुब येशु माथि
        [A#]         [C7]         [C]
पाउँ अनन्त जीवन पाप धमा र मुक्ति
[F]
आज फेरि......

( आज फेरी म, खुब येशूलाई भेटुन आएँको छु
आनन्दित छु म, खुब प्रभूलाई जान पाएँको छु )×२
र उहाँले उहाँले पठाउनु भएको""".trimIndent(),
        romanizedLyrics = null,
    ),
)
