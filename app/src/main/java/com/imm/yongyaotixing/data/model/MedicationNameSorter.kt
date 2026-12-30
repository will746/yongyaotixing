package com.imm.yongyaotixing.data.model

import android.os.Build
import java.nio.charset.Charset
import java.text.Collator
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * 药品名称拼音与首字母排序及搜索匹配器：
 * - 支持中英文混排按 A–Z（数字与特殊符号排在 A–Z 之后）；
 * - 优先识别常见药名多音字与生僻化学字根，Android API 29+ 借助系统 ICU Han-Latin 覆盖全字库，
 *   低版本与 JVM 单测自动平滑回退到内置药字表 + GB2312 一级字声母区间 + Locale.CHINA Collator；
 * - 搜索同时支持中文原名子串、全拼、拼音首字母缩写（兼容 lv/lu 等常见输入习惯）。
 */
internal object MedicationNameSorter {

    internal data class SortKey(
        val groupRank: Int,
        val fullPinyin: String,
        val lowercaseName: String,
        val id: String
    ) : Comparable<SortKey> {
        override fun compareTo(other: SortKey): Int {
            if (groupRank != other.groupRank) return groupRank.compareTo(other.groupRank)
            val pyCmp = fullPinyin.compareTo(other.fullPinyin)
            if (pyCmp != 0) return pyCmp
            val collatorCmp = chinaCollator.compare(lowercaseName, other.lowercaseName)
            if (collatorCmp != 0) return collatorCmp
            val rawCmp = lowercaseName.compareTo(other.lowercaseName)
            if (rawCmp != 0) return rawCmp
            return id.compareTo(other.id)
        }
    }

    private data class NameTokens(
        val groupRank: Int,
        val fullPinyin: String,
        val initials: String
    )

    private val chinaCollator: Collator by lazy {
        Collator.getInstance(Locale.CHINA).apply {
            strength = Collator.PRIMARY
        }
    }

    private val gb2312Charset: Charset? by lazy {
        runCatching { Charset.forName("GB2312") }
            .recoverCatching { Charset.forName("GBK") }
            .getOrNull()
    }

    private val icuTransliterator: Any? by lazy {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@lazy null
        runCatching {
            val clazz = Class.forName("android.icu.text.Transliterator")
            val getInstance = clazz.getMethod("getInstance", String::class.java)
            getInstance.invoke(null, "Han-Latin; NFD; [:Nonspacing Mark:] Remove; NFC")
        }.getOrNull()
    }

    private val icuTransliterateMethod by lazy {
        icuTransliterator?.let { inst ->
            runCatching { inst.javaClass.getMethod("transliterate", String::class.java) }.getOrNull()
        }
    }

    private val charSyllableCache = ConcurrentHashMap<Char, String>()

    /**
     * 药名高频多音字与 GB2312 二级生僻化学用字发音表（小写不带声调全拼）。
     * 命中该表可直接消除「阿(a/e)、长(chang/zhang)、重(zhong/chong)、降(jiang/xiang)」等读音歧义。
     */
    private val MED_CHAR_PINYIN: Map<Char, String> = mapOf(
        // 常见药名首字及多音字纠偏
        '阿' to "a", '艾' to "ai", '氨' to "an", '安' to "an", '奥' to "ao",
        '白' to "bai", '百' to "bai", '柏' to "bai", '拜' to "bai", '宝' to "bao",
        '保' to "bao", '贝' to "bei", '苯' to "ben", '比' to "bi", '吡' to "bi",
        '必' to "bi", '苄' to "bian", '冰' to "bing", '波' to "bo", '博' to "bo",
        '布' to "bu",
        '藏' to "zang", '草' to "cao", '茶' to "cha", '长' to "chang", '肠' to "chang",
        '常' to "chang", '陈' to "chen", '成' to "cheng", '重' to "zhong", '冲' to "chong",
        '川' to "chuan", '穿' to "chuan", '喘' to "chuan", '纯' to "chun", '刺' to "ci",
        '达' to "da", '大' to "da", '代' to "dai", '丹' to "dan", '胆' to "dan",
        '氮' to "dan", '当' to "dang", '德' to "de", '地' to "di", '碘' to "dian",
        '调' to "tiao", '丁' to "ding", '啶' to "ding", '东' to "dong", '毒' to "du",
        '度' to "du", '杜' to "du", '多' to "duo", '哚' to "duo",
        '厄' to "e", '儿' to "er", '尔' to "er", '二' to "er",
        '法' to "fa", '伐' to "fa", '非' to "fei", '菲' to "fei", '酚' to "fen",
        '吩' to "fen", '芬' to "fen", '风' to "feng", '伏' to "fu", '氟' to "fu",
        '呋' to "fu", '复' to "fu", '辅' to "fu", '富' to "fu", '钙' to "gai",
        '甘' to "gan", '感' to "gan", '肝' to "gan", '苷' to "gan", '高' to "gao",
        '格' to "ge", '葛' to "ge", '枸' to "gou", '骨' to "gu", '固' to "gu",
        '谷' to "gu", '胍' to "gua", '冠' to "guan", '广' to "guang", '归' to "gui",
        '硅' to "gui", '桂' to "gui", '国' to "guo", '果' to "guo",
        '海' to "hai", '寒' to "han", '汉' to "han", '好' to "hao", '合' to "he",
        '和' to "he", '黑' to "hei", '恒' to "heng", '红' to "hong", '喉' to "hou",
        '厚' to "hou", '琥' to "hu", '护' to "hu", '花' to "hua", '华' to "hua",
        '化' to "hua", '黄' to "huang", '磺' to "huang", '活' to "huo", '藿' to "huo",
        '基' to "ji", '肌' to "ji", '激' to "ji", '及' to "ji", '吉' to "ji",
        '急' to "ji", '加' to "jia", '佳' to "jia", '甲' to "jia", '钾' to "jia",
        '健' to "jian", '降' to "jiang", '胶' to "jiao", '角' to "jiao", '解' to "jie",
        '金' to "jin", '紧' to "jin", '精' to "jing", '静' to "jing", '九' to "jiu",
        '橘' to "ju", '聚' to "ju", '菌' to "jun",
        '卡' to "ka", '开' to "kai", '凯' to "kai", '康' to "kang", '抗' to "kang",
        '柯' to "ke", '科' to "ke", '可' to "ke", '克' to "ke", '咳' to "ke",
        '口' to "kou", '苦' to "ku", '快' to "kuai", '宽' to "kuan", '葵' to "kui",
        '拉' to "la", '来' to "lai", '兰' to "lan", '蓝' to "lan", '劳' to "lao",
        '乐' to "le", '雷' to "lei", '类' to "lei", '冷' to "leng", '利' to "li",
        '立' to "li", '粒' to "li", '连' to "lian", '莲' to "lian", '凉' to "liang",
        '亮' to "liang", '疗' to "liao", '列' to "lie", '林' to "lin", '灵' to "ling",
        '硫' to "liu", '六' to "liu", '龙' to "long", '芦' to "lu", '铝' to "lu",
        '氯' to "lu", '罗' to "luo", '络' to "luo", '洛' to "luo",
        '麻' to "ma", '麦' to "mai", '脉' to "mai", '慢' to "man", '冒' to "mao",
        '美' to "mei", '镁' to "mei", '门' to "men", '蒙' to "meng", '米' to "mi",
        '密' to "mi", '嘧' to "mi", '敏' to "min", '明' to "ming", '莫' to "mo",
        '母' to "mu", '木' to "mu", '目' to "mu",
        '那' to "na", '纳' to "na", '钠' to "na", '南' to "nan", '脑' to "nao",
        '内' to "nei", '能' to "neng", '尼' to "ni", '尿' to "niao", '脲' to "niao",
        '宁' to "ning", '牛' to "niu", '浓' to "nong", '诺' to "nuo",
        '欧' to "ou", '偶' to "ou",
        '帕' to "pa", '泮' to "pan", '泡' to "pao", '培' to "pei", '佩' to "pei",
        '匹' to "pi", '皮' to "pi", '片' to "pian", '平' to "ping", '珀' to "po",
        '普' to "pu", '葡' to "pu",
        '七' to "qi", '齐' to "qi", '奇' to "qi", '启' to "qi", '气' to "qi",
        '千' to "qian", '羟' to "qiang", '强' to "qiang", '嗪' to "qin", '青' to "qing",
        '清' to "qing", '氢' to "qing", '庆' to "qing", '巯' to "qiu", '曲' to "qu",
        '去' to "qu", '全' to "quan", '醛' to "quan",
        '热' to "re", '人' to "ren", '仁' to "ren", '日' to "ri", '溶' to "rong",
        '乳' to "ru", '瑞' to "rui", '润' to "run",
        '塞' to "sai", '噻' to "sai", '赛' to "sai", '三' to "san", '散' to "san", '桑' to "sang",
        '沙' to "sha", '山' to "shan", '善' to "shan", '伤' to "shang", '上' to "shang",
        '少' to "shao", '芍' to "shao", '参' to "shen", '肾' to "shen", '神' to "shen",
        '生' to "sheng", '升' to "sheng", '十' to "shi", '石' to "shi", '食' to "shi",
        '世' to "shi", '适' to "shi", '舒' to "shu", '双' to "shuang", '水' to "shui",
        '顺' to "shun", '思' to "si", '司' to "si", '四' to "si", '松' to "song",
        '速' to "su", '素' to "su", '酸' to "suan", '随' to "sui", '损' to "sun",
        '他' to "ta", '肽' to "tai", '泰' to "tai", '坦' to "tan", '碳' to "tan",
        '糖' to "tang", '特' to "te", '替' to "ti", '天' to "tian", '铁' to "tie",
        '汀' to "ting", '通' to "tong", '酮' to "tong", '痛' to "tong", '头' to "tou",
        '图' to "tu", '托' to "tuo", '脱' to "tuo",
        '外' to "wai", '万' to "wan", '王' to "wang", '微' to "wei", '维' to "wei",
        '胃' to "wei", '温' to "wen", '稳' to "wen", '乌' to "wu", '无' to "wu",
        '五' to "wu",
        '西' to "xi", '希' to "xi", '息' to "xi", '硒' to "xi", '喜' to "xi",
        '细' to "xi", '仙' to "xian", '先' to "xian", '酰' to "xian", '香' to "xiang",
        '消' to "xiao", '硝' to "xiao", '小' to "xiao", '哮' to "xiao", '缬' to "xie",
        '心' to "xin", '新' to "xin", '锌' to "xin", '辛' to "xin", '信' to "xin",
        '兴' to "xing", '杏' to "xing", '胸' to "xiong", '雄' to "xiong", '休' to "xiu",
        '徐' to "xu", '续' to "xu", '玄' to "xuan", '血' to "xue", '雪' to "xue",
        '熏' to "xun", '寻' to "xun",
        '压' to "ya", '亚' to "ya", '烟' to "yan", '炎' to "yan", '眼' to "yan",
        '盐' to "yan", '养' to "yang", '氧' to "yang", '药' to "yao", '耶' to "ye",
        '液' to "ye", '一' to "yi", '依' to "yi", '伊' to "yi", '胰' to "yi",
        '乙' to "yi", '抑' to "yi", '易' to "yi", '益' to "yi", '阴' to "yin",
        '银' to "yin", '引' to "yin", '英' to "ying", '优' to "you", '右' to "you",
        '鱼' to "yu", '玉' to "yu", '愈' to "yu", '元' to "yuan", '原' to "yuan",
        '橼' to "yuan", '远' to "yuan", '月' to "yue", '云' to "yun",
        '早' to "zao", '增' to "zeng", '扎' to "za", '止' to "zhi", '脂' to "zhi",
        '酯' to "zhi", '制' to "zhi", '治' to "zhi", '智' to "zhi", '中' to "zhong",
        '仲' to "zhong", '周' to "zhou", '珠' to "zhu", '注' to "zhu", '助' to "zhu",
        '壮' to "zhuang", '追' to "zhui", '紫' to "zi", '滋' to "zi", '自' to "zi",
        '左' to "zuo", '唑' to "zuo", '佐' to "zuo"
    )

    // GB2312 一级汉字（3755字）23 个拼音首字母区位阈值
    private val GB2312_BOUNDARIES = intArrayOf(
        0xB0A1, 0xB0C5, 0xB2C1, 0xB4EE, 0xB6EA, 0xB7A2, 0xB8C1, 0xB9FE,
        0xBBF7, 0xBFA6, 0xC0AC, 0xC2E8, 0xC4C3, 0xC5B6, 0xC5BE, 0xC6DA,
        0xC8BB, 0xC8F6, 0xCBFA, 0xCDDA, 0xCEF4, 0xD1B9, 0xD4D1
    )
    private val GB2312_INITIALS = charArrayOf(
        'a', 'b', 'c', 'd', 'e', 'f', 'g', 'h',
        'j', 'k', 'l', 'm', 'n', 'o', 'p', 'q',
        'r', 's', 't', 'w', 'x', 'y', 'z'
    )

    internal val comparator: Comparator<Medication> = Comparator { a, b ->
        sortKey(a).compareTo(sortKey(b))
    }

    fun sortDefault(medications: List<Medication>): List<Medication> =
        medications.sortedWith(comparator)

    internal fun sortKey(medication: Medication): SortKey {
        val tokens = analyzeName(medication.name)
        return SortKey(
            groupRank = tokens.groupRank,
            fullPinyin = tokens.fullPinyin,
            lowercaseName = medication.name.trim().lowercase(Locale.ROOT),
            id = medication.id
        )
    }

    fun matchesQuery(name: String, query: String): Boolean {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return true
        if (name.contains(trimmed, ignoreCase = true)) return true

        val normalizedQuery = normalizeAsciiQuery(trimmed)
        if (normalizedQuery.isEmpty()) return false

        val tokens = analyzeName(name)
        val candidates = listOf(normalizedQuery, normalizedQuery.replace("lv", "lu").replace("nv", "nu"))
            .distinct()
        return candidates.any { q ->
            tokens.fullPinyin.contains(q) || tokens.initials.contains(q)
        }
    }

    private fun normalizeAsciiQuery(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            when {
                ch in 'A'..'Z' -> append((ch.code + 32).toChar())
                ch in 'a'..'z' || ch in '0'..'9' -> append(ch)
            }
        }
    }

    private fun analyzeName(rawName: String): NameTokens {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return NameTokens(groupRank = 2, fullPinyin = "", initials = "")

        val full = StringBuilder(trimmed.length * 3)
        val initials = StringBuilder(trimmed.length)
        var firstRank = 2
        var firstFound = false
        var prevWasBoundary = true

        for (ch in trimmed) {
            when {
                ch.isWhitespace() || ch in "-_—·()（）[]【】/、,，" -> {
                    prevWasBoundary = true
                }
                ch in 'A'..'Z' || ch in 'a'..'z' -> {
                    val lower = ch.lowercaseChar()
                    if (!firstFound) {
                        firstRank = 0
                        firstFound = true
                    }
                    full.append(lower)
                    if (prevWasBoundary) initials.append(lower)
                    prevWasBoundary = false
                }
                ch in '0'..'9' -> {
                    if (!firstFound) {
                        firstRank = 1
                        firstFound = true
                    }
                    full.append(ch)
                    if (prevWasBoundary) initials.append(ch)
                    prevWasBoundary = false
                }
                isCjkChar(ch) -> {
                    val syllable = resolveHanSyllable(ch)
                    if (syllable.isNotEmpty()) {
                        if (!firstFound) {
                            firstRank = if (syllable[0] in 'a'..'z') 0 else 2
                            firstFound = true
                        }
                        full.append(syllable)
                        initials.append(syllable[0])
                    } else if (!firstFound) {
                        firstRank = 2
                        firstFound = true
                    }
                    prevWasBoundary = true
                }
                else -> {
                    if (!firstFound) {
                        firstRank = 2
                        firstFound = true
                    }
                    full.append(ch.lowercaseChar())
                    prevWasBoundary = true
                }
            }
        }
        return NameTokens(
            groupRank = firstRank,
            fullPinyin = full.toString(),
            initials = initials.toString()
        )
    }

    private fun isCjkChar(ch: Char): Boolean {
        val code = ch.code
        return code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF || code in 0xF900..0xFAFF
    }

    private fun resolveHanSyllable(ch: Char): String {
        MED_CHAR_PINYIN[ch]?.let { return it }
        return charSyllableCache.getOrPut(ch) {
            transliterateHanChar(ch) ?: gb2312Initial(ch)?.toString() ?: ""
        }
    }

    private fun transliterateHanChar(ch: Char): String? {
        val instance = icuTransliterator ?: return null
        val method = icuTransliterateMethod ?: return null
        val raw = runCatching { method.invoke(instance, ch.toString()) as? String }.getOrNull() ?: return null
        val clean = buildString(raw.length) {
            for (c in raw.lowercase(Locale.ROOT)) {
                if (c in 'a'..'z') append(c)
            }
        }
        return clean.takeIf { it.isNotEmpty() }
    }

    private fun gb2312Initial(ch: Char): Char? {
        val charset = gb2312Charset ?: return null
        val bytes = ch.toString().toByteArray(charset)
        if (bytes.size != 2) return null
        val code = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
        if (code < 0xB0A1 || code > 0xD7F9) return null
        for (i in GB2312_BOUNDARIES.lastIndex downTo 0) {
            if (code >= GB2312_BOUNDARIES[i]) return GB2312_INITIALS[i]
        }
        return null
    }
}
