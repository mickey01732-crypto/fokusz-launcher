package hu.miki.fokusz

import java.util.Calendar

data class Sekki(val month: Int, val day: Int, val jp: String, val reading: String, val hu: String)

/** A japán naptár 24 évszaka (sekki), hozzávetőleges kezdőnapokkal. */
object Season {
    private val ALL = listOf(
        Sekki(1, 6, "小寒", "shōkan", "Kis hideg"),
        Sekki(1, 20, "大寒", "daikan", "Nagy hideg"),
        Sekki(2, 4, "立春", "risshun", "Tavasz kezdete"),
        Sekki(2, 19, "雨水", "usui", "Esővíz"),
        Sekki(3, 6, "啓蟄", "keichitsu", "Ébredő rovarok"),
        Sekki(3, 21, "春分", "shunbun", "Tavaszi napéjegyenlőség"),
        Sekki(4, 5, "清明", "seimei", "Tiszta fény"),
        Sekki(4, 20, "穀雨", "kokuu", "Gabonaeső"),
        Sekki(5, 6, "立夏", "rikka", "Nyár kezdete"),
        Sekki(5, 21, "小満", "shōman", "Kis bőség"),
        Sekki(6, 6, "芒種", "bōshu", "Kalászos vetés"),
        Sekki(6, 21, "夏至", "geshi", "Nyári napforduló"),
        Sekki(7, 7, "小暑", "shōsho", "Kis hőség"),
        Sekki(7, 23, "大暑", "taisho", "Nagy hőség"),
        Sekki(8, 8, "立秋", "risshū", "Ősz kezdete"),
        Sekki(8, 23, "処暑", "shosho", "A hőség vége"),
        Sekki(9, 8, "白露", "hakuro", "Fehér harmat"),
        Sekki(9, 23, "秋分", "shūbun", "Őszi napéjegyenlőség"),
        Sekki(10, 8, "寒露", "kanro", "Hideg harmat"),
        Sekki(10, 23, "霜降", "sōkō", "Dér hullik"),
        Sekki(11, 7, "立冬", "rittō", "Tél kezdete"),
        Sekki(11, 22, "小雪", "shōsetsu", "Kis hó"),
        Sekki(12, 7, "大雪", "taisetsu", "Nagy hó"),
        Sekki(12, 22, "冬至", "tōji", "Téli napforduló"),
    )

    /** Saját, háromsoros versek az évszakokhoz (5–7–5 szótag körül). */
    val HAIKU = mapOf(
        "小寒" to "Dér a kilincsen —\nreggeli kávé gőze\nlassan száll, megáll.",
        "大寒" to "Fagyott a folyó.\nAlatta mégis halad\na csendes víz is.",
        "立春" to "Még hó a mezőn,\nde a fény már hosszabb lett\negy lélegzetnyit.",
        "雨水" to "Hó helyett eső.\nA föld csendben inni kezd,\nmint aki várt rá.",
        "啓蟄" to "Mozdul a talaj —\napró élet keresi\na meleg utat.",
        "春分" to "Egyforma a nap\nés az éjszaka hossza —\nmérleg nyugalma.",
        "清明" to "Tiszta reggeli\nfényben minden él éles —\na cél is látszik.",
        "穀雨" to "Langyos eső hull,\na mag nem siet, mégis\nkinő a fénybe.",
        "立夏" to "Hosszú délután.\nA bicikli árnyéka\nelőttem halad.",
        "小満" to "Telik a kalász,\nde még nem érett — várni\nis munka része.",
        "芒種" to "Vetni most kell, ma —\naz aratás messze van,\nde innen indul.",
        "夏至" to "Leghosszabb a nap.\nHolnaptól rövidül már,\nélj hát a mában.",
        "小暑" to "Forró az aszfalt,\na tücsök hangja sűrű\naz esti kertben.",
        "大暑" to "Izzó délután.\nÁrnyékban ülni most nem\nlustaság — csak ész.",
        "立秋" to "Még nyár van, de már\nmásként esik az este\na tó tükrére.",
        "処暑" to "Enged a hőség.\nA szél hűvösebb kezét\nvállamon érzem.",
        "白露" to "Fehér harmat ül\na fűszálakon reggel —\negy napig tart csak.",
        "秋分" to "Újra egyforma\na fény és a sötétség.\nMerre billensz most?",
        "寒露" to "Hideg harmatcsepp\na szélvédőn reggelre —\nindulás előtt.",
        "霜降" to "Első dér a fűn.\nA kert elengedi, mit\nnyáron megtartott.",
        "立冬" to "Korán sötétül.\nA lámpa fénye alatt\nlassan lapozok.",
        "小雪" to "Egy-két hópehely\nelolvad a kabáton —\na tél csak köszön.",
        "大雪" to "Mély hó, tiszta csend.\nMinden lépés nyoma ott\nmarad mögötted.",
        "冬至" to "Leghosszabb éjjel.\nInnentől minden reggel\nkorábban dereng.",
    )

    /** A mostani évszak és a következő kezdete. */
    fun now(): Pair<Sekki, Sekki> {
        val c = Calendar.getInstance()
        val key = (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH)
        var idx = ALL.indexOfLast { it.month * 100 + it.day <= key }
        if (idx < 0) idx = ALL.size - 1 // január 6. előtt: még Téli napforduló
        return ALL[idx] to ALL[(idx + 1) % ALL.size]
    }
}
