package com.kingzcheung.xime.settings

/**
 * 把旧的连写全拼编码切成 Rime 需要空格分音节的形式，例如
 * `beijingdaxue` → `bei jing da xue`。用于迁移旧版导入词库和兼容文本码表。
 */
internal object PinyinCodeSplitter {

    private val SYLLABLES: Set<String> = (
        "a ai an ang ao ba bai ban bang bao bei ben beng bi bian biao bie bin bing bo bu ca cai can " +
        "cang cao ce cen ceng cha chai chan chang chao che chen cheng chi chong chou chu chua chuai " +
        "chuan chuang chui chun chuo ci cong cou cu cuan cui cun cuo da dai dan dang dao de dei den " +
        "deng di dia dian diao die ding diu dong dou du duan dui dun duo e ei en eng er fa fan fang " +
        "fei fen feng fiao fo fou fu ga gai gan gang gao ge gei gen geng gong gou gu gua guai guan " +
        "guang gui gun guo ha hai han hang hao he hei hen heng hong hou hu hua huai huan huang hui " +
        "hun huo ji jia jian jiang jiao jie jin jing jiong jiu ju juan jue jun ka kai kan kang kao " +
        "ke kei ken keng kong kou ku kua kuai kuan kuang kui kun kuo la lai lan lang lao le lei " +
        "leng li lia lian liang liao lie lin ling liu lo long lou lu luan lve lun luo lv ma mai man " +
        "mang mao me mei men meng mi mian miao mie min ming miu mo mou mu na nai nan nang nao ne " +
        "nei nen neng ni nian niang niao nie nin ning niu nong nou nu nuan nve nun nuo nv o ou pa " +
        "pai pan pang pao pei pen peng pi pian piao pie pin ping po pou pu qi qia qian qiang qiao " +
        "qie qin qing qiong qiu qu quan que qun ran rang rao re ren reng ri rong rou ru rua ruan " +
        "rui run ruo sa sai san sang sao se sen seng sha shai shan shang shao she shei shen sheng " +
        "shi shou shu shua shuai shuan shuang shui shun shuo si song sou su suan sui sun suo ta tai " +
        "tan tang tao te tei teng ti tian tiao tie ting tong tou tu tuan tui tun tuo wa wai wan " +
        "wang wei wen weng wo wu xi xia xian xiang xiao xie xin xing xiong xiu xu xuan xue xun ya " +
        "yan yang yao ye yi yin ying yo yong you yu yuan yue yun za zai zan zang zao ze zei zen " +
        "zeng zha zhai zhan zhang zhao zhe zhei zhen zheng zhi zhong zhou zhu zhua zhuai zhuan " +
        "zhuang zhui zhun zhuo zi zong zou zu zuan zui zun zuo"
    ).split(' ').toSet()

    private val MAX_LEN = SYLLABLES.maxOf { it.length }

    /** 已是空格分隔时只做空白归一；无法完整切分时原样返回。 */
    fun split(code: String): String {
        val trimmed = code.trim()
        if (trimmed.isEmpty() || trimmed.contains(' ')) {
            return trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        }
        val lower = trimmed.lowercase()
        val n = lower.length
        // 最少音节数的切分（动态规划），保证拆出来的每一段都是合法拼音。
        val best = IntArray(n + 1) { Int.MAX_VALUE / 2 }
        val prev = IntArray(n + 1) { -1 }
        best[0] = 0
        for (i in 1..n) {
            val minStart = maxOf(0, i - MAX_LEN)
            for (j in i - 1 downTo minStart) {
                if (lower.substring(j, i) in SYLLABLES && best[j] + 1 < best[i]) {
                    best[i] = best[j] + 1
                    prev[i] = j
                }
            }
        }
        if (prev[n] < 0) return trimmed
        val parts = ArrayList<String>()
        var end = n
        while (end > 0) {
            val start = prev[end]
            parts += lower.substring(start, end)
            end = start
        }
        parts.reverse()
        return parts.joinToString(" ")
    }
}
