package com.kingzcheung.xime.rerank

/**
 * 拼音候选排序资格门控（纯函数，无 Android 依赖）。
 * 默认拒绝：宿主必须为普通编辑器，且非敏感、非隐私、非英文模式，方案须在内置白名单。
 */
object PinyinRankGate {
    private val BASE_SCHEMAS = listOf(
        "rime_ice",
        "double_pinyin",
        "double_pinyin_abc",
        "double_pinyin_flypy",
        "double_pinyin_jiajia",
        "double_pinyin_mspy",
        "double_pinyin_sogou",
        "double_pinyin_ziguang",
    )

    private val GRID_LAYOUTS = listOf("14", "17", "18")
    private val GRID_ORDERS = listOf("", "_abcde")

    private val ALLOWED_SCHEMAS: Set<String> = buildSet {
        add("t9_pinyin")
        for (base in BASE_SCHEMAS) {
            add(base)
            for (layout in GRID_LAYOUTS) {
                for (order in GRID_ORDERS) add("${base}_${layout}jian$order")
            }
        }
    }

    /**
     * @param schemaId 当前方案 id；仅内置拼音九键、8 个基础拼音方案及其 14/17/18 格键派生方案。
     * @param sensitive 密码/TYPE_NULL 等敏感编辑器，调用方已并入宿主禁止个性化学习。
     * @param privacy 应用内隐私输入开关。
     * @param host 宿主为普通编辑器时为 true；受限宿主传 false。
     * @param ascii 当前为英文直输模式。
     */
    @JvmStatic
    fun allows(
        schemaId: String,
        sensitive: Boolean,
        privacy: Boolean,
        host: Boolean,
        ascii: Boolean,
    ): Boolean {
        if (!host || sensitive || privacy || ascii) return false
        return schemaId in ALLOWED_SCHEMAS
    }
}
