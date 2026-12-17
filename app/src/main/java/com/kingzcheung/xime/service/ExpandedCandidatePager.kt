package com.kingzcheung.xime.service

import com.kingzcheung.xime.glide.GlideSyllableTrie
import com.kingzcheung.xime.rime.RimeCandidate
import java.util.Locale

/**
 * 展开候选数据过滤与展示分行（纯逻辑，可 JVM 单测）。
 * 展开页只渲染可见行，行分组按字符当量估算、仅作展示分组。
 */
object ExpandedCandidatePager {

    /** 条目固定开销：水平 padding(8dp) + 两侧间隙分摊(6dp)，以 18sp 字宽为 1 单位近似 */
    const val ITEM_FIXED_UNITS = 1.2f

    /** 注释字号(11sp)相对主字号(18sp)的宽度系数 */
    private const val COMMENT_WIDTH_FACTOR = 0.62f

    /** 拼音单字表（pinyin_simp）里有、通用音节表未收录的特殊读音。 */
    private val EXTRA_PINYIN_SYLLABLES = setOf("m", "n", "ng", "hm", "tei", "eng")

    private val VALID_PINYIN_SYLLABLES: Set<String> by lazy {
        GlideSyllableTrie.syllables().toSet() + EXTRA_PINYIN_SYLLABLES
    }

    /** 合并键展开页的音节筛选选项最少个数：只有一种读音时没有筛选意义。 */
    const val MIN_SYLLABLE_FILTER_OPTIONS = 2

    /**
     * 合并键候选的句首音节（来自拼音注释）；非汉字或注释不是合法拼音时返回 null。
     *
     * 全拼派生方案的注释是裸拼音；双拼派生方案经注释格式包裹在括号里，
     * 这里统一去除包裹字符后取首音节。
     */
    fun firstSyllable(candidate: RimeCandidate): String? {
        if (candidate.text.isEmpty()) return null
        if (!isHan(candidate.text.codePointAt(0))) return null
        val cleaned = candidate.comment.trim()
            .trim('［', '］', '[', ']', '（', '）', '(', ')')
            .replace("~", "")
            .trim()
        if (cleaned.isEmpty()) return null
        val first = cleaned.takeWhile { !it.isWhitespace() }.lowercase(Locale.ROOT)
        return first.takeIf { it in VALID_PINYIN_SYLLABLES }
    }

    private fun isHan(cp: Int): Boolean =
        Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN || cp == 0x3007

    /** 展开页左栏可筛选的句首音节，按候选顺序去重；不足两种时返回空表。 */
    fun syllableFilterOptions(all: List<RimeCandidate>): List<String> {
        val options = LinkedHashSet<String>()
        for (candidate in all) firstSyllable(candidate)?.let { options.add(it) }
        return if (options.size >= MIN_SYLLABLE_FILTER_OPTIONS) options.toList() else emptyList()
    }

    /** 单字符宽度（字符当量）：CJK 约 1 个字宽，其余（拉丁/数字/标点）约 0.55 */
    fun charUnits(c: Char): Float = if (c.code > 0x2E80) 1.0f else 0.55f

    /**
     * 条目估算宽度：候选词全字宽 + 注释按小字号折算 + 固定开销。
     *
     * [includeComment] 必须与实际是否渲染注释一致：注释被隐藏时仍按含注释估宽，
     * 会把每行压到 2~3 个（展开页最常见的错位来源）。
     */
    fun estimateItemUnits(candidate: RimeCandidate, includeComment: Boolean = true): Float {
        var units = ITEM_FIXED_UNITS
        candidate.text.forEach { units += charUnits(it) }
        if (includeComment) {
            candidate.comment.forEach { units += charUnits(it) * COMMENT_WIDTH_FACTOR }
        }
        return units
    }

    /**
     * 展开区行容量（字符当量）：可用宽度 ≈ 屏宽 - 左右栏/分隔/内边距合计约 140dp，
     * 以 18sp 主字号为 1 单位。
     */
    fun rowWidthUnits(screenWidthPx: Float, density: Float, scaledDensity: Float): Float =
        ((screenWidthPx - 140f * density) / (18f * scaledDensity)).coerceAtLeast(8f)

    /**
     * 按字符当量估算贪心分行。分行仅作展示分组：估算偏差只改变每行词数，
     * 行内条目宽度自适应拉伸，不会溢出。
     */
    fun flowRows(
        filtered: List<Int>,
        all: List<RimeCandidate>,
        rowWidthUnits: Float,
        includeComment: Boolean = true,
    ): List<List<Int>> {
        if (filtered.isEmpty()) return emptyList()
        val rows = mutableListOf<List<Int>>()
        var current = mutableListOf<Int>()
        var currentUnits = 0f
        for (index in filtered) {
            val itemUnits = estimateItemUnits(all[index], includeComment)
            val withItem = if (current.isEmpty()) itemUnits else currentUnits + itemUnits
            if (current.isNotEmpty() && withItem > rowWidthUnits) {
                rows.add(current)
                current = mutableListOf(index)
                currentUnits = itemUnits
            } else {
                current.add(index)
                currentUnits = withItem
            }
        }
        if (current.isNotEmpty()) rows.add(current)
        return rows
    }

    /**
     * 网格分行：固定列数，行尾不足一列由渲染层补空位（保证所有格宽一致）。
     */
    fun gridRows(filtered: List<Int>, columns: Int): List<List<Int>> {
        if (filtered.isEmpty()) return emptyList()
        return filtered.chunked(columns.coerceAtLeast(1))
    }

    /**
     * 网格列数：按展开页可用宽度与目标格宽估算，夹在 3~8 列。
     * 窄屏 4 列，宽容器（平板/横屏）6~8 列。
     */
    fun gridColumns(availableWidthDp: Float): Int =
        (availableWidthDp / 72f).toInt().coerceIn(3, 8)

    /**
     * 过滤后的全局索引列表。
     * @param singleCharOnly true 时只保留单字候选（筛选单字功能）
     * @param fromIndex 起始偏移：跳过候选栏已显示的前若干个候选，避免展开页重复
     * @param syllable 合并键句首音节筛选；null 表示全部，不筛选
     */
    fun filterIndices(
        all: List<RimeCandidate>,
        singleCharOnly: Boolean,
        fromIndex: Int = 0,
        syllable: String? = null,
    ): List<Int> {
        val filtered = all.indices.filter { index ->
            val candidate = all[index]
            (syllable == null || firstSyllable(candidate) == syllable) &&
                (!singleCharOnly || candidate.text.length == 1)
        }
        return filtered.drop(fromIndex.coerceIn(0, filtered.size))
    }
}
