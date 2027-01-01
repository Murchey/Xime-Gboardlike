package com.kingzcheung.xime.ui.settings

import android.content.Context
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.BuiltinPackages
import com.kingzcheung.xime.settings.BottomBarAction
import com.kingzcheung.xime.settings.DoublePinyinFinals
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.WubiSchemas
import com.kingzcheung.xime.settings.declarative.ChoiceOption
import com.kingzcheung.xime.settings.declarative.SettingSpec
import com.kingzcheung.xime.settings.declarative.SettingVisibility

/**
 * 「键盘偏好」页的声明式设置项分组。
 *
 * 页面只负责展示固定控件（字号滑杆、候选注释预览等）和副作用；
 * 普通开关/选项按语义归入 [keyboardAppearance]、[keyHints]、[layoutAndDevice]、
 * [bottomBar]、[inputBehavior]、[englishInput]、[schemeSpecific] 与候选词相关分组。
 */
object LayoutDisplaySettingsSpecs {

    /** 键盘外观：键面文字、字母大小写。 */
    val keyboardAppearance: List<SettingSpec> = listOf(
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_HIDE_KEY_LABELS,
            titleRes = R.string.s_yincanganjianzifu,
            descriptionRes = R.string.s_yincanganjianzifu_fu,
            default = false,
        ),
        // 字母大小写用字符串枚举存值（upper/lower），开关只是它的视图
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_LETTER_DISPLAY_CASE,
            titleRes = R.string.s_zimudaxiaoxie,
            descriptionRes = R.string.s_zimudaxiaoxie_fu,
            default = false,
            onText = SettingsPreferences.LETTER_CASE_UPPER,
            offText = SettingsPreferences.LETTER_CASE_LOWER,
        ),
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_LETTER_CASE_FOLLOW_SHIFT,
            titleRes = R.string.s_gensuishiftjianqiehuan,
            descriptionRes = R.string.s_gensuishiftjianqiehuan_fu,
            default = true,
            // 大写模式下不生效：可见但禁用，并显示为关
            enabledWhen = SettingVisibility.whenText(
                SettingsPreferences.KEY_LETTER_DISPLAY_CASE,
                SettingsPreferences.LETTER_CASE_LOWER,
            ),
            offWhenDisabled = true,
        ),
    )

    /** 按键提示与符号手势。 */
    val keyHints: List<SettingSpec> = listOf(
        SettingSpec.Choice(
            key = SettingsPreferences.KEY_SYMBOL_HINT_MODE,
            titleRes = R.string.s_anjianfuhaotishi,
            descriptionRes = R.string.s_anjianfuhaotishi_fu,
            default = SettingsPreferences.SYMBOL_HINT_MODE_ALL,
            options = listOf(
                ChoiceOption(SettingsPreferences.SYMBOL_HINT_MODE_ALL, R.string.s_anjianfuhaotishi_quanbu),
                ChoiceOption(SettingsPreferences.SYMBOL_HINT_MODE_NUMBERS, R.string.s_anjianfuhaotishi_jinshuzi),
                ChoiceOption(SettingsPreferences.SYMBOL_HINT_MODE_NONE, R.string.s_anjianfuhaotishi_buxianshi),
            ),
        ),
        // 字母键右上角符号提示的排布：fcitx5（现状）或 Gboard 的键面符号
        SettingSpec.Choice(
            key = SettingsPreferences.KEY_SYMBOL_HINT_STYLE,
            titleRes = R.string.s_fuhaotishibuju,
            default = SettingsPreferences.SYMBOL_HINT_FCITX5,
            options = listOf(
                ChoiceOption(SettingsPreferences.SYMBOL_HINT_FCITX5, R.string.s_fuhaotishi_fcitx5),
                ChoiceOption(SettingsPreferences.SYMBOL_HINT_GBOARD, R.string.s_fuhaotishi_gboard),
            ),
        ),
        SettingSpec.Choice(
            key = SettingsPreferences.KEY_SYMBOL_SWIPE_DIRECTION,
            titleRes = R.string.s_symbol_swipe_direction,
            descriptionRes = R.string.s_symbol_swipe_direction_summary,
            default = "layout",
            options = listOf(
                ChoiceOption("layout", R.string.s_symbol_swipe_layout),
                ChoiceOption("up", R.string.s_symbol_swipe_up),
                ChoiceOption("down", R.string.s_symbol_swipe_down),
                ChoiceOption("disabled", R.string.s_symbol_swipe_disabled),
            ),
        ),
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_SYMBOL_CANCEL_SECOND_BACK,
            titleRes = R.string.s_fuhaojianpan_quxiao_erci_fanhui,
            descriptionRes = R.string.s_fuhaojianpan_quxiao_erci_fanhui_fu,
            default = true,
        ),
    )

    /** 键盘布局与设备适配。 */
    val layoutAndDevice: List<SettingSpec> = listOf(
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_LANDSCAPE_SPLIT_KEYBOARD_ENABLED,
            titleRes = R.string.s_hengpingshiyongfentijianpan,
            descriptionRes = R.string.s_guanbihou_hengpingjiangxianshi_e98c9,
            default = false,
        ),
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_LANDSCAPE_AUTO_FLOAT_ENABLED,
            titleRes = R.string.s_landscape_auto_floating_keyboard,
            descriptionRes = R.string.s_landscape_auto_floating_keyboard_fu,
            default = true,
        ),
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_KEYBOARD_FLUSH_BOTTOM,
            titleRes = R.string.s_jianpantiedixianshi,
            descriptionRes = R.string.s_yincangdibudaohanglanhuoshoush_daf00,
            default = false,
        ),
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_HARDWARE_KEYBOARD_DETECTION_ENABLED,
            titleRes = R.string.s_shitijianpanjiance,
            descriptionRes = R.string.s_guanbihoubujianceshitijianpan_6aaf1,
            default = true,
        ),
    )

    /** 底部工具条可绑定的动作（与 BottomBarAction 一一对应）。 */
    private fun bottomBarOptions(): List<ChoiceOption> = listOf(
        ChoiceOption(BottomBarAction.SWITCH_IME.name, R.string.s_bb_switch_ime),
        ChoiceOption(BottomBarAction.SWITCH_LANGUAGE.name, R.string.s_bb_switch_language),
        ChoiceOption(BottomBarAction.SWITCH_SCHEMA.name, R.string.s_bb_switch_schema),
        ChoiceOption(BottomBarAction.CLIPBOARD.name, R.string.s_bb_clipboard),
        ChoiceOption(BottomBarAction.QUICK_PHRASE.name, R.string.s_bb_quick_phrase),
        ChoiceOption(BottomBarAction.EMOJI.name, R.string.s_bb_emoji),
        ChoiceOption(BottomBarAction.HIDE_KEYBOARD.name, R.string.s_bb_hide_keyboard),
        ChoiceOption(BottomBarAction.SETTINGS.name, R.string.s_bb_settings),
        ChoiceOption(BottomBarAction.NONE.name, R.string.s_bb_none),
    )

    /** 底部工具条。 */
    val bottomBar: List<SettingSpec> = listOf(
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_BOTTOM_BAR_ENABLED,
            titleRes = R.string.s_dibugongjulan,
            descriptionRes = R.string.s_dibugongjulan_fu,
            default = false,
        ),
        SettingSpec.Menu(
            key = SettingsPreferences.KEY_BOTTOM_BAR_LEFT,
            titleRes = R.string.s_dibugongjulan_zuo,
            default = BottomBarAction.SWITCH_IME.name,
            options = bottomBarOptions(),
            visibility = SettingVisibility.Flag(SettingsPreferences.KEY_BOTTOM_BAR_ENABLED, true),
        ),
        SettingSpec.Menu(
            key = SettingsPreferences.KEY_BOTTOM_BAR_RIGHT,
            titleRes = R.string.s_dibugongjulan_you,
            default = BottomBarAction.CLIPBOARD.name,
            options = bottomBarOptions(),
            visibility = SettingVisibility.Flag(SettingsPreferences.KEY_BOTTOM_BAR_ENABLED, true),
        ),
    )

    /** 输入行为与输入框适配。 */
    val inputBehavior: List<SettingSpec> = listOf(
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_STT_AUTO_PUNCTUATION,
            titleRes = R.string.s_stt_auto_punctuation,
            descriptionRes = R.string.s_stt_auto_punctuation_summary,
            default = true,
        ),
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_AUTO_NUMBER_KEYBOARD,
            titleRes = R.string.s_shuzikuangzidongshuzijianpan,
            descriptionRes = R.string.s_jinruhaoma_yanzhengmadengshuzi_1aed9,
            default = true,
        ),
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_USER_DICT_MULTI_BOOK,
            titleRes = R.string.s_jiluweiduobenciku,
            descriptionRes = R.string.s_jiluweiduobenciku_fu,
            default = false,
        ),
    )

    /** 英文输入相关设置。 */
    val englishInput: List<SettingSpec> = listOf(
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_ENGLISH_DIRECT_PRIMARY,
            titleRes = R.string.s_english_direct_primary,
            descriptionRes = R.string.s_english_direct_primary_fu,
            default = true,
        ),
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_ENGLISH_SUGGESTIONS_ENABLED,
            titleRes = R.string.s_english_suggestions,
            descriptionRes = R.string.s_english_suggestions_fu,
            default = true,
        ),
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_ENGLISH_SPACE_AFTER_SELECTION,
            titleRes = R.string.s_english_space_after_selection,
            descriptionRes = R.string.s_english_space_after_selection_fu,
            default = false,
        ),
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_ENGLISH_SPACE_AFTER_PUNCTUATION,
            titleRes = R.string.s_english_space_after_punctuation,
            descriptionRes = R.string.s_english_space_after_punctuation_fu,
            default = false,
        ),
    )

    /** 中文方案专属：繁体字形以及五笔/双拼增强项，按当前方案自动显隐。 */
    fun traditionalChinese(context: Context): List<SettingSpec> = listOf(
        SettingSpec.Choice(
            key = SettingsPreferences.KEY_TRADITIONAL_VARIANT,
            titleRes = R.string.s_traditional_variant,
            descriptionRes = R.string.s_traditional_variant_fu,
            default = SettingsPreferences.TRADITIONAL_VARIANT_HK,
            options = listOf(
                ChoiceOption(SettingsPreferences.TRADITIONAL_VARIANT_HK, R.string.s_traditional_variant_hk),
                ChoiceOption(SettingsPreferences.TRADITIONAL_VARIANT_TW, R.string.s_traditional_variant_tw),
                ChoiceOption(SettingsPreferences.TRADITIONAL_VARIANT_MO, R.string.s_traditional_variant_mo),
            ),
        ),
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_TRADITIONAL_FORCE_REPLACE,
            titleRes = R.string.s_traditional_force_replace,
            descriptionRes = R.string.s_traditional_force_replace_fu,
            default = false,
            visibility = SettingVisibility.whenTrue {
                !BuiltinPackages.isBuiltinSchema(SettingsPreferences.getCurrentSchema(context))
            },
        ),
    )

    fun schemeSpecific(currentSchema: String): List<SettingSpec> = listOf(
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_WUBI_CHAINED_INPUT,
            titleRes = R.string.s_wubi_lianda,
            descriptionRes = R.string.s_wubi_lianda_fu,
            default = false,
            visibility = SettingVisibility.whenTrue { WubiSchemas.isWubi(currentSchema) },
        ),
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_WUBI_RADICAL_HINTS,
            titleRes = R.string.s_wubi_zigen_tishi,
            descriptionRes = R.string.s_wubi_zigen_tishi_fu,
            default = true,
            visibility = SettingVisibility.whenTrue { WubiSchemas.isWubi(currentSchema) },
        ),
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_WUBI_Z_REVERSE_LOOKUP,
            titleRes = R.string.s_wubi_z_fancha,
            descriptionRes = R.string.s_wubi_z_fancha_fu,
            default = false,
            visibility = SettingVisibility.whenTrue { WubiSchemas.isWubi(currentSchema) },
        ),
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_WUBI_REVERSE_LOOKUP_SHOW_CODE,
            titleRes = R.string.s_wubi_fancha_xianshi_bianma,
            descriptionRes = R.string.s_wubi_fancha_xianshi_bianma_fu,
            default = true,
            visibility = SettingVisibility.all(
                SettingVisibility.Flag(SettingsPreferences.KEY_WUBI_Z_REVERSE_LOOKUP, true),
                SettingVisibility.whenTrue { WubiSchemas.isWubi(currentSchema) },
            ),
        ),
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_SHOW_DOUBLE_PINYIN_FINALS,
            titleRes = R.string.s_shuangpin_yunmu_tihuan_fuhao,
            descriptionRes = R.string.s_shuangpin_yunmu_tihuan_fuhao_fu,
            default = false,
            visibility = SettingVisibility.whenTrue { DoublePinyinFinals.isDoublePinyin(currentSchema) },
        ),
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_DOUBLE_PINYIN_RAW_OUTPUT,
            titleRes = R.string.s_shuangpin_xianshi_yuanshishuchu,
            descriptionRes = R.string.s_shuangpin_xianshi_yuanshishuchu_fu,
            default = false,
            visibility = SettingVisibility.whenTrue { DoublePinyinFinals.isDoublePinyin(currentSchema) },
        ),
    )

    /** 滑动输入相关的开关（收纳在设置页的滑动输入抽屉里）。 */
    fun glide(): List<SettingSpec> = listOf(
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_GLIDE_TYPING,
            titleRes = R.string.s_huadongshuru,
            descriptionRes = R.string.s_huadongshuru_fu,
            default = true,
        ),
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_GLIDE_NEURAL,
            titleRes = R.string.s_shenjinghuadong,
            descriptionRes = R.string.s_shenjinghuadong_fu,
            default = true,
        ),
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_GLIDE_LOADING_BAR,
            titleRes = R.string.s_huadongjindutiao,
            descriptionRes = R.string.s_huadongjindutiao_fu,
            default = true,
        ),
    )

    /** 展开页布局：网格 / 流式（枚举存值）。 */
    val expandedLayout: List<SettingSpec> = listOf(
        SettingSpec.Choice(
            key = SettingsPreferences.KEY_EXPANDED_CANDIDATE_STYLE,
            titleRes = R.string.s_paibufangshi,
            descriptionRes = R.string.s_zhanakaiye_buju_fu,
            default = SettingsPreferences.EXPANDED_STYLE_FLOW,
            options = listOf(
                ChoiceOption(SettingsPreferences.EXPANDED_STYLE_GRID, R.string.s_wangge),
                ChoiceOption(SettingsPreferences.EXPANDED_STYLE_FLOW, R.string.s_liushi),
            ),
        ),
    )

    /** 候选栏显示项。 */
    val candidateDisplay: List<SettingSpec> = listOf(
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_CANDIDATE_DIVIDER,
            titleRes = R.string.s_houxuanfengexian,
            descriptionRes = R.string.s_houxuanfengexian_fu,
            default = true,
        ),
    )

    /** 每页候选词数（松手后由页面调用引擎立即生效）。 */
    val pageSize: List<SettingSpec> = listOf(
        SettingSpec.Slider(
            key = SettingsPreferences.KEY_PAGE_SIZE,
            titleRes = R.string.s_meiyehouxuancishu,
            default = SettingsPreferences.DEFAULT_PAGE_SIZE,
            min = 5,
            max = SettingsPreferences.MAX_PAGE_SIZE,
            step = 1,
            suffix = " 个",
        ),
    )

    /** 候选词段：展开页逐条注释开关（与候选栏注音各自独立）。 */
    val candidateComments: List<SettingSpec> = listOf(
        SettingSpec.Switch(
            key = SettingsPreferences.KEY_SHOW_EXPANDED_CANDIDATE_COMMENTS,
            titleRes = R.string.s_zhanakaiye_xianshibianma,
            descriptionRes = R.string.s_zhanakaiye_xianshibianma_fu,
            default = false,
        ),
    )
}
