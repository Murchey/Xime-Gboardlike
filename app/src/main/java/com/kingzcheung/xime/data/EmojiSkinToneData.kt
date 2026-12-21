package com.kingzcheung.xime.data

/**
 * 多肤色 Emoji 的肤色版本表：base（无肤色）→ 5 个或 25 个肤色版本。
 *
 * 由 Unicode emoji-test.txt（Version 18.0，2026-04-30）与内置 EmojiData 对照生成；
 * 多人物 ZWJ 表情保留完整组合，旧式单人写法与同肤色组合去重。
 * 生成后不要手改；EmojiData 增删多肤色表情时重新生成。
 */
object EmojiSkinToneData {
    private val variants: Map<String, List<String>> = mapOf(
        "👋" to listOf(
            "👋🏻", "👋🏼", "👋🏽", "👋🏾",
            "👋🏿"
        ),
        "🤚" to listOf(
            "🤚🏻", "🤚🏼", "🤚🏽", "🤚🏾",
            "🤚🏿"
        ),
        "🖐" to listOf(
            "🖐🏻", "🖐🏼", "🖐🏽", "🖐🏾",
            "🖐🏿"
        ),
        "✋\ufe0f" to listOf(
            "✋🏻", "✋🏼", "✋🏽", "✋🏾",
            "✋🏿"
        ),
        "🖖" to listOf(
            "🖖🏻", "🖖🏼", "🖖🏽", "🖖🏾",
            "🖖🏿"
        ),
        "🫱" to listOf(
            "🫱🏻", "🫱🏼", "🫱🏽", "🫱🏾",
            "🫱🏿"
        ),
        "🫲" to listOf(
            "🫲🏻", "🫲🏼", "🫲🏽", "🫲🏾",
            "🫲🏿"
        ),
        "🫳" to listOf(
            "🫳🏻", "🫳🏼", "🫳🏽", "🫳🏾",
            "🫳🏿"
        ),
        "🫴" to listOf(
            "🫴🏻", "🫴🏼", "🫴🏽", "🫴🏾",
            "🫴🏿"
        ),
        "🫷" to listOf(
            "🫷🏻", "🫷🏼", "🫷🏽", "🫷🏾",
            "🫷🏿"
        ),
        "🫸" to listOf(
            "🫸🏻", "🫸🏼", "🫸🏽", "🫸🏾",
            "🫸🏿"
        ),
        "👌" to listOf(
            "👌🏻", "👌🏼", "👌🏽", "👌🏾",
            "👌🏿"
        ),
        "🤌" to listOf(
            "🤌🏻", "🤌🏼", "🤌🏽", "🤌🏾",
            "🤌🏿"
        ),
        "🤏" to listOf(
            "🤏🏻", "🤏🏼", "🤏🏽", "🤏🏾",
            "🤏🏿"
        ),
        "✌\ufe0f" to listOf(
            "✌🏻", "✌🏼", "✌🏽", "✌🏾",
            "✌🏿"
        ),
        "🤞" to listOf(
            "🤞🏻", "🤞🏼", "🤞🏽", "🤞🏾",
            "🤞🏿"
        ),
        "🫰" to listOf(
            "🫰🏻", "🫰🏼", "🫰🏽", "🫰🏾",
            "🫰🏿"
        ),
        "🤟" to listOf(
            "🤟🏻", "🤟🏼", "🤟🏽", "🤟🏾",
            "🤟🏿"
        ),
        "🤘" to listOf(
            "🤘🏻", "🤘🏼", "🤘🏽", "🤘🏾",
            "🤘🏿"
        ),
        "🤙" to listOf(
            "🤙🏻", "🤙🏼", "🤙🏽", "🤙🏾",
            "🤙🏿"
        ),
        "👈" to listOf(
            "👈🏻", "👈🏼", "👈🏽", "👈🏾",
            "👈🏿"
        ),
        "👉" to listOf(
            "👉🏻", "👉🏼", "👉🏽", "👉🏾",
            "👉🏿"
        ),
        "👆" to listOf(
            "👆🏻", "👆🏼", "👆🏽", "👆🏾",
            "👆🏿"
        ),
        "🖕" to listOf(
            "🖕🏻", "🖕🏼", "🖕🏽", "🖕🏾",
            "🖕🏿"
        ),
        "👇" to listOf(
            "👇🏻", "👇🏼", "👇🏽", "👇🏾",
            "👇🏿"
        ),
        "☝\ufe0f" to listOf(
            "☝🏻", "☝🏼", "☝🏽", "☝🏾",
            "☝🏿"
        ),
        "🫵" to listOf(
            "🫵🏻", "🫵🏼", "🫵🏽", "🫵🏾",
            "🫵🏿"
        ),
        "👍" to listOf(
            "👍🏻", "👍🏼", "👍🏽", "👍🏾",
            "👍🏿"
        ),
        "👎" to listOf(
            "👎🏻", "👎🏼", "👎🏽", "👎🏾",
            "👎🏿"
        ),
        "✊\ufe0f" to listOf(
            "✊🏻", "✊🏼", "✊🏽", "✊🏾",
            "✊🏿"
        ),
        "👊" to listOf(
            "👊🏻", "👊🏼", "👊🏽", "👊🏾",
            "👊🏿"
        ),
        "🤛" to listOf(
            "🤛🏻", "🤛🏼", "🤛🏽", "🤛🏾",
            "🤛🏿"
        ),
        "🤜" to listOf(
            "🤜🏻", "🤜🏼", "🤜🏽", "🤜🏾",
            "🤜🏿"
        ),
        "👏" to listOf(
            "👏🏻", "👏🏼", "👏🏽", "👏🏾",
            "👏🏿"
        ),
        "🙌" to listOf(
            "🙌🏻", "🙌🏼", "🙌🏽", "🙌🏾",
            "🙌🏿"
        ),
        "🫶" to listOf(
            "🫶🏻", "🫶🏼", "🫶🏽", "🫶🏾",
            "🫶🏿"
        ),
        "👐" to listOf(
            "👐🏻", "👐🏼", "👐🏽", "👐🏾",
            "👐🏿"
        ),
        "🤲" to listOf(
            "🤲🏻", "🤲🏼", "🤲🏽", "🤲🏾",
            "🤲🏿"
        ),
        "🤝" to listOf(
            "🤝🏻", "🫱🏻\u200d🫲🏼", "🫱🏻\u200d🫲🏽", "🫱🏻\u200d🫲🏾",
            "🫱🏻\u200d🫲🏿", "🫱🏼\u200d🫲🏻", "🤝🏼", "🫱🏼\u200d🫲🏽",
            "🫱🏼\u200d🫲🏾", "🫱🏼\u200d🫲🏿", "🫱🏽\u200d🫲🏻", "🫱🏽\u200d🫲🏼",
            "🤝🏽", "🫱🏽\u200d🫲🏾", "🫱🏽\u200d🫲🏿", "🫱🏾\u200d🫲🏻",
            "🫱🏾\u200d🫲🏼", "🫱🏾\u200d🫲🏽", "🤝🏾", "🫱🏾\u200d🫲🏿",
            "🫱🏿\u200d🫲🏻", "🫱🏿\u200d🫲🏼", "🫱🏿\u200d🫲🏽", "🫱🏿\u200d🫲🏾",
            "🤝🏿"
        ),
        "🙏" to listOf(
            "🙏🏻", "🙏🏼", "🙏🏽", "🙏🏾",
            "🙏🏿"
        ),
        "✍\ufe0f" to listOf(
            "✍🏻", "✍🏼", "✍🏽", "✍🏾",
            "✍🏿"
        ),
        "💅" to listOf(
            "💅🏻", "💅🏼", "💅🏽", "💅🏾",
            "💅🏿"
        ),
        "🤳" to listOf(
            "🤳🏻", "🤳🏼", "🤳🏽", "🤳🏾",
            "🤳🏿"
        ),
        "💪" to listOf(
            "💪🏻", "💪🏼", "💪🏽", "💪🏾",
            "💪🏿"
        ),
        "🦵" to listOf(
            "🦵🏻", "🦵🏼", "🦵🏽", "🦵🏾",
            "🦵🏿"
        ),
        "🦶" to listOf(
            "🦶🏻", "🦶🏼", "🦶🏽", "🦶🏾",
            "🦶🏿"
        ),
        "👂" to listOf(
            "👂🏻", "👂🏼", "👂🏽", "👂🏾",
            "👂🏿"
        ),
        "🦻" to listOf(
            "🦻🏻", "🦻🏼", "🦻🏽", "🦻🏾",
            "🦻🏿"
        ),
        "👃" to listOf(
            "👃🏻", "👃🏼", "👃🏽", "👃🏾",
            "👃🏿"
        ),
        "👶" to listOf(
            "👶🏻", "👶🏼", "👶🏽", "👶🏾",
            "👶🏿"
        ),
        "🧒" to listOf(
            "🧒🏻", "🧒🏼", "🧒🏽", "🧒🏾",
            "🧒🏿"
        ),
        "👦" to listOf(
            "👦🏻", "👦🏼", "👦🏽", "👦🏾",
            "👦🏿"
        ),
        "👧" to listOf(
            "👧🏻", "👧🏼", "👧🏽", "👧🏾",
            "👧🏿"
        ),
        "🧑" to listOf(
            "🧑🏻", "🧑🏼", "🧑🏽", "🧑🏾",
            "🧑🏿"
        ),
        "👱" to listOf(
            "👱🏻", "👱🏼", "👱🏽", "👱🏾",
            "👱🏿"
        ),
        "👨" to listOf(
            "👨🏻", "👨🏼", "👨🏽", "👨🏾",
            "👨🏿"
        ),
        "🧔" to listOf(
            "🧔🏻", "🧔🏼", "🧔🏽", "🧔🏾",
            "🧔🏿"
        ),
        "🧔\u200d♂\ufe0f" to listOf(
            "🧔🏻\u200d♂\ufe0f", "🧔🏼\u200d♂\ufe0f", "🧔🏽\u200d♂\ufe0f", "🧔🏾\u200d♂\ufe0f",
            "🧔🏿\u200d♂\ufe0f"
        ),
        "🧔\u200d♀\ufe0f" to listOf(
            "🧔🏻\u200d♀\ufe0f", "🧔🏼\u200d♀\ufe0f", "🧔🏽\u200d♀\ufe0f", "🧔🏾\u200d♀\ufe0f",
            "🧔🏿\u200d♀\ufe0f"
        ),
        "👨\u200d🦰" to listOf(
            "👨🏻\u200d🦰", "👨🏼\u200d🦰", "👨🏽\u200d🦰", "👨🏾\u200d🦰",
            "👨🏿\u200d🦰"
        ),
        "👨\u200d🦱" to listOf(
            "👨🏻\u200d🦱", "👨🏼\u200d🦱", "👨🏽\u200d🦱", "👨🏾\u200d🦱",
            "👨🏿\u200d🦱"
        ),
        "👨\u200d🦳" to listOf(
            "👨🏻\u200d🦳", "👨🏼\u200d🦳", "👨🏽\u200d🦳", "👨🏾\u200d🦳",
            "👨🏿\u200d🦳"
        ),
        "👨\u200d🦲" to listOf(
            "👨🏻\u200d🦲", "👨🏼\u200d🦲", "👨🏽\u200d🦲", "👨🏾\u200d🦲",
            "👨🏿\u200d🦲"
        ),
        "👩" to listOf(
            "👩🏻", "👩🏼", "👩🏽", "👩🏾",
            "👩🏿"
        ),
        "👩\u200d🦰" to listOf(
            "👩🏻\u200d🦰", "👩🏼\u200d🦰", "👩🏽\u200d🦰", "👩🏾\u200d🦰",
            "👩🏿\u200d🦰"
        ),
        "🧑\u200d🦰" to listOf(
            "🧑🏻\u200d🦰", "🧑🏼\u200d🦰", "🧑🏽\u200d🦰", "🧑🏾\u200d🦰",
            "🧑🏿\u200d🦰"
        ),
        "👩\u200d🦱" to listOf(
            "👩🏻\u200d🦱", "👩🏼\u200d🦱", "👩🏽\u200d🦱", "👩🏾\u200d🦱",
            "👩🏿\u200d🦱"
        ),
        "🧑\u200d🦱" to listOf(
            "🧑🏻\u200d🦱", "🧑🏼\u200d🦱", "🧑🏽\u200d🦱", "🧑🏾\u200d🦱",
            "🧑🏿\u200d🦱"
        ),
        "👩\u200d🦳" to listOf(
            "👩🏻\u200d🦳", "👩🏼\u200d🦳", "👩🏽\u200d🦳", "👩🏾\u200d🦳",
            "👩🏿\u200d🦳"
        ),
        "🧑\u200d🦳" to listOf(
            "🧑🏻\u200d🦳", "🧑🏼\u200d🦳", "🧑🏽\u200d🦳", "🧑🏾\u200d🦳",
            "🧑🏿\u200d🦳"
        ),
        "👩\u200d🦲" to listOf(
            "👩🏻\u200d🦲", "👩🏼\u200d🦲", "👩🏽\u200d🦲", "👩🏾\u200d🦲",
            "👩🏿\u200d🦲"
        ),
        "🧑\u200d🦲" to listOf(
            "🧑🏻\u200d🦲", "🧑🏼\u200d🦲", "🧑🏽\u200d🦲", "🧑🏾\u200d🦲",
            "🧑🏿\u200d🦲"
        ),
        "👱\u200d♀\ufe0f" to listOf(
            "👱🏻\u200d♀\ufe0f", "👱🏼\u200d♀\ufe0f", "👱🏽\u200d♀\ufe0f", "👱🏾\u200d♀\ufe0f",
            "👱🏿\u200d♀\ufe0f"
        ),
        "👱\u200d♂\ufe0f" to listOf(
            "👱🏻\u200d♂\ufe0f", "👱🏼\u200d♂\ufe0f", "👱🏽\u200d♂\ufe0f", "👱🏾\u200d♂\ufe0f",
            "👱🏿\u200d♂\ufe0f"
        ),
        "🧓" to listOf(
            "🧓🏻", "🧓🏼", "🧓🏽", "🧓🏾",
            "🧓🏿"
        ),
        "👴" to listOf(
            "👴🏻", "👴🏼", "👴🏽", "👴🏾",
            "👴🏿"
        ),
        "👵" to listOf(
            "👵🏻", "👵🏼", "👵🏽", "👵🏾",
            "👵🏿"
        ),
        "🙍" to listOf(
            "🙍🏻", "🙍🏼", "🙍🏽", "🙍🏾",
            "🙍🏿"
        ),
        "🙍\u200d♂\ufe0f" to listOf(
            "🙍🏻\u200d♂\ufe0f", "🙍🏼\u200d♂\ufe0f", "🙍🏽\u200d♂\ufe0f", "🙍🏾\u200d♂\ufe0f",
            "🙍🏿\u200d♂\ufe0f"
        ),
        "🙍\u200d♀\ufe0f" to listOf(
            "🙍🏻\u200d♀\ufe0f", "🙍🏼\u200d♀\ufe0f", "🙍🏽\u200d♀\ufe0f", "🙍🏾\u200d♀\ufe0f",
            "🙍🏿\u200d♀\ufe0f"
        ),
        "🙎" to listOf(
            "🙎🏻", "🙎🏼", "🙎🏽", "🙎🏾",
            "🙎🏿"
        ),
        "🙎\u200d♂\ufe0f" to listOf(
            "🙎🏻\u200d♂\ufe0f", "🙎🏼\u200d♂\ufe0f", "🙎🏽\u200d♂\ufe0f", "🙎🏾\u200d♂\ufe0f",
            "🙎🏿\u200d♂\ufe0f"
        ),
        "🙎\u200d♀\ufe0f" to listOf(
            "🙎🏻\u200d♀\ufe0f", "🙎🏼\u200d♀\ufe0f", "🙎🏽\u200d♀\ufe0f", "🙎🏾\u200d♀\ufe0f",
            "🙎🏿\u200d♀\ufe0f"
        ),
        "🙅" to listOf(
            "🙅🏻", "🙅🏼", "🙅🏽", "🙅🏾",
            "🙅🏿"
        ),
        "🙅\u200d♂\ufe0f" to listOf(
            "🙅🏻\u200d♂\ufe0f", "🙅🏼\u200d♂\ufe0f", "🙅🏽\u200d♂\ufe0f", "🙅🏾\u200d♂\ufe0f",
            "🙅🏿\u200d♂\ufe0f"
        ),
        "🙅\u200d♀\ufe0f" to listOf(
            "🙅🏻\u200d♀\ufe0f", "🙅🏼\u200d♀\ufe0f", "🙅🏽\u200d♀\ufe0f", "🙅🏾\u200d♀\ufe0f",
            "🙅🏿\u200d♀\ufe0f"
        ),
        "🙆" to listOf(
            "🙆🏻", "🙆🏼", "🙆🏽", "🙆🏾",
            "🙆🏿"
        ),
        "🙆\u200d♂\ufe0f" to listOf(
            "🙆🏻\u200d♂\ufe0f", "🙆🏼\u200d♂\ufe0f", "🙆🏽\u200d♂\ufe0f", "🙆🏾\u200d♂\ufe0f",
            "🙆🏿\u200d♂\ufe0f"
        ),
        "🙆\u200d♀\ufe0f" to listOf(
            "🙆🏻\u200d♀\ufe0f", "🙆🏼\u200d♀\ufe0f", "🙆🏽\u200d♀\ufe0f", "🙆🏾\u200d♀\ufe0f",
            "🙆🏿\u200d♀\ufe0f"
        ),
        "💁" to listOf(
            "💁🏻", "💁🏼", "💁🏽", "💁🏾",
            "💁🏿"
        ),
        "💁\u200d♂\ufe0f" to listOf(
            "💁🏻\u200d♂\ufe0f", "💁🏼\u200d♂\ufe0f", "💁🏽\u200d♂\ufe0f", "💁🏾\u200d♂\ufe0f",
            "💁🏿\u200d♂\ufe0f"
        ),
        "💁\u200d♀\ufe0f" to listOf(
            "💁🏻\u200d♀\ufe0f", "💁🏼\u200d♀\ufe0f", "💁🏽\u200d♀\ufe0f", "💁🏾\u200d♀\ufe0f",
            "💁🏿\u200d♀\ufe0f"
        ),
        "🙋" to listOf(
            "🙋🏻", "🙋🏼", "🙋🏽", "🙋🏾",
            "🙋🏿"
        ),
        "🙋\u200d♂\ufe0f" to listOf(
            "🙋🏻\u200d♂\ufe0f", "🙋🏼\u200d♂\ufe0f", "🙋🏽\u200d♂\ufe0f", "🙋🏾\u200d♂\ufe0f",
            "🙋🏿\u200d♂\ufe0f"
        ),
        "🙋\u200d♀\ufe0f" to listOf(
            "🙋🏻\u200d♀\ufe0f", "🙋🏼\u200d♀\ufe0f", "🙋🏽\u200d♀\ufe0f", "🙋🏾\u200d♀\ufe0f",
            "🙋🏿\u200d♀\ufe0f"
        ),
        "🧏" to listOf(
            "🧏🏻", "🧏🏼", "🧏🏽", "🧏🏾",
            "🧏🏿"
        ),
        "🧏\u200d♂\ufe0f" to listOf(
            "🧏🏻\u200d♂\ufe0f", "🧏🏼\u200d♂\ufe0f", "🧏🏽\u200d♂\ufe0f", "🧏🏾\u200d♂\ufe0f",
            "🧏🏿\u200d♂\ufe0f"
        ),
        "🧏\u200d♀\ufe0f" to listOf(
            "🧏🏻\u200d♀\ufe0f", "🧏🏼\u200d♀\ufe0f", "🧏🏽\u200d♀\ufe0f", "🧏🏾\u200d♀\ufe0f",
            "🧏🏿\u200d♀\ufe0f"
        ),
        "🙇" to listOf(
            "🙇🏻", "🙇🏼", "🙇🏽", "🙇🏾",
            "🙇🏿"
        ),
        "🙇\u200d♂\ufe0f" to listOf(
            "🙇🏻\u200d♂\ufe0f", "🙇🏼\u200d♂\ufe0f", "🙇🏽\u200d♂\ufe0f", "🙇🏾\u200d♂\ufe0f",
            "🙇🏿\u200d♂\ufe0f"
        ),
        "🙇\u200d♀\ufe0f" to listOf(
            "🙇🏻\u200d♀\ufe0f", "🙇🏼\u200d♀\ufe0f", "🙇🏽\u200d♀\ufe0f", "🙇🏾\u200d♀\ufe0f",
            "🙇🏿\u200d♀\ufe0f"
        ),
        "🤦" to listOf(
            "🤦🏻", "🤦🏼", "🤦🏽", "🤦🏾",
            "🤦🏿"
        ),
        "🤦\u200d♂\ufe0f" to listOf(
            "🤦🏻\u200d♂\ufe0f", "🤦🏼\u200d♂\ufe0f", "🤦🏽\u200d♂\ufe0f", "🤦🏾\u200d♂\ufe0f",
            "🤦🏿\u200d♂\ufe0f"
        ),
        "🤦\u200d♀\ufe0f" to listOf(
            "🤦🏻\u200d♀\ufe0f", "🤦🏼\u200d♀\ufe0f", "🤦🏽\u200d♀\ufe0f", "🤦🏾\u200d♀\ufe0f",
            "🤦🏿\u200d♀\ufe0f"
        ),
        "🤷" to listOf(
            "🤷🏻", "🤷🏼", "🤷🏽", "🤷🏾",
            "🤷🏿"
        ),
        "🤷\u200d♂\ufe0f" to listOf(
            "🤷🏻\u200d♂\ufe0f", "🤷🏼\u200d♂\ufe0f", "🤷🏽\u200d♂\ufe0f", "🤷🏾\u200d♂\ufe0f",
            "🤷🏿\u200d♂\ufe0f"
        ),
        "🤷\u200d♀\ufe0f" to listOf(
            "🤷🏻\u200d♀\ufe0f", "🤷🏼\u200d♀\ufe0f", "🤷🏽\u200d♀\ufe0f", "🤷🏾\u200d♀\ufe0f",
            "🤷🏿\u200d♀\ufe0f"
        ),
        "🧑\u200d⚕\ufe0f" to listOf(
            "🧑🏻\u200d⚕\ufe0f", "🧑🏼\u200d⚕\ufe0f", "🧑🏽\u200d⚕\ufe0f", "🧑🏾\u200d⚕\ufe0f",
            "🧑🏿\u200d⚕\ufe0f"
        ),
        "👨\u200d⚕\ufe0f" to listOf(
            "👨🏻\u200d⚕\ufe0f", "👨🏼\u200d⚕\ufe0f", "👨🏽\u200d⚕\ufe0f", "👨🏾\u200d⚕\ufe0f",
            "👨🏿\u200d⚕\ufe0f"
        ),
        "👩\u200d⚕\ufe0f" to listOf(
            "👩🏻\u200d⚕\ufe0f", "👩🏼\u200d⚕\ufe0f", "👩🏽\u200d⚕\ufe0f", "👩🏾\u200d⚕\ufe0f",
            "👩🏿\u200d⚕\ufe0f"
        ),
        "🧑\u200d🎓" to listOf(
            "🧑🏻\u200d🎓", "🧑🏼\u200d🎓", "🧑🏽\u200d🎓", "🧑🏾\u200d🎓",
            "🧑🏿\u200d🎓"
        ),
        "👨\u200d🎓" to listOf(
            "👨🏻\u200d🎓", "👨🏼\u200d🎓", "👨🏽\u200d🎓", "👨🏾\u200d🎓",
            "👨🏿\u200d🎓"
        ),
        "👩\u200d🎓" to listOf(
            "👩🏻\u200d🎓", "👩🏼\u200d🎓", "👩🏽\u200d🎓", "👩🏾\u200d🎓",
            "👩🏿\u200d🎓"
        ),
        "🧑\u200d🏫" to listOf(
            "🧑🏻\u200d🏫", "🧑🏼\u200d🏫", "🧑🏽\u200d🏫", "🧑🏾\u200d🏫",
            "🧑🏿\u200d🏫"
        ),
        "👨\u200d🏫" to listOf(
            "👨🏻\u200d🏫", "👨🏼\u200d🏫", "👨🏽\u200d🏫", "👨🏾\u200d🏫",
            "👨🏿\u200d🏫"
        ),
        "👩\u200d🏫" to listOf(
            "👩🏻\u200d🏫", "👩🏼\u200d🏫", "👩🏽\u200d🏫", "👩🏾\u200d🏫",
            "👩🏿\u200d🏫"
        ),
        "🧑\u200d⚖\ufe0f" to listOf(
            "🧑🏻\u200d⚖\ufe0f", "🧑🏼\u200d⚖\ufe0f", "🧑🏽\u200d⚖\ufe0f", "🧑🏾\u200d⚖\ufe0f",
            "🧑🏿\u200d⚖\ufe0f"
        ),
        "👨\u200d⚖\ufe0f" to listOf(
            "👨🏻\u200d⚖\ufe0f", "👨🏼\u200d⚖\ufe0f", "👨🏽\u200d⚖\ufe0f", "👨🏾\u200d⚖\ufe0f",
            "👨🏿\u200d⚖\ufe0f"
        ),
        "👩\u200d⚖\ufe0f" to listOf(
            "👩🏻\u200d⚖\ufe0f", "👩🏼\u200d⚖\ufe0f", "👩🏽\u200d⚖\ufe0f", "👩🏾\u200d⚖\ufe0f",
            "👩🏿\u200d⚖\ufe0f"
        ),
        "🧑\u200d🌾" to listOf(
            "🧑🏻\u200d🌾", "🧑🏼\u200d🌾", "🧑🏽\u200d🌾", "🧑🏾\u200d🌾",
            "🧑🏿\u200d🌾"
        ),
        "👨\u200d🌾" to listOf(
            "👨🏻\u200d🌾", "👨🏼\u200d🌾", "👨🏽\u200d🌾", "👨🏾\u200d🌾",
            "👨🏿\u200d🌾"
        ),
        "👩\u200d🌾" to listOf(
            "👩🏻\u200d🌾", "👩🏼\u200d🌾", "👩🏽\u200d🌾", "👩🏾\u200d🌾",
            "👩🏿\u200d🌾"
        ),
        "🧑\u200d🍳" to listOf(
            "🧑🏻\u200d🍳", "🧑🏼\u200d🍳", "🧑🏽\u200d🍳", "🧑🏾\u200d🍳",
            "🧑🏿\u200d🍳"
        ),
        "👨\u200d🍳" to listOf(
            "👨🏻\u200d🍳", "👨🏼\u200d🍳", "👨🏽\u200d🍳", "👨🏾\u200d🍳",
            "👨🏿\u200d🍳"
        ),
        "👩\u200d🍳" to listOf(
            "👩🏻\u200d🍳", "👩🏼\u200d🍳", "👩🏽\u200d🍳", "👩🏾\u200d🍳",
            "👩🏿\u200d🍳"
        ),
        "🧑\u200d🔧" to listOf(
            "🧑🏻\u200d🔧", "🧑🏼\u200d🔧", "🧑🏽\u200d🔧", "🧑🏾\u200d🔧",
            "🧑🏿\u200d🔧"
        ),
        "👨\u200d🔧" to listOf(
            "👨🏻\u200d🔧", "👨🏼\u200d🔧", "👨🏽\u200d🔧", "👨🏾\u200d🔧",
            "👨🏿\u200d🔧"
        ),
        "👩\u200d🔧" to listOf(
            "👩🏻\u200d🔧", "👩🏼\u200d🔧", "👩🏽\u200d🔧", "👩🏾\u200d🔧",
            "👩🏿\u200d🔧"
        ),
        "🧑\u200d🏭" to listOf(
            "🧑🏻\u200d🏭", "🧑🏼\u200d🏭", "🧑🏽\u200d🏭", "🧑🏾\u200d🏭",
            "🧑🏿\u200d🏭"
        ),
        "👨\u200d🏭" to listOf(
            "👨🏻\u200d🏭", "👨🏼\u200d🏭", "👨🏽\u200d🏭", "👨🏾\u200d🏭",
            "👨🏿\u200d🏭"
        ),
        "👩\u200d🏭" to listOf(
            "👩🏻\u200d🏭", "👩🏼\u200d🏭", "👩🏽\u200d🏭", "👩🏾\u200d🏭",
            "👩🏿\u200d🏭"
        ),
        "🧑\u200d💼" to listOf(
            "🧑🏻\u200d💼", "🧑🏼\u200d💼", "🧑🏽\u200d💼", "🧑🏾\u200d💼",
            "🧑🏿\u200d💼"
        ),
        "👨\u200d💼" to listOf(
            "👨🏻\u200d💼", "👨🏼\u200d💼", "👨🏽\u200d💼", "👨🏾\u200d💼",
            "👨🏿\u200d💼"
        ),
        "👩\u200d💼" to listOf(
            "👩🏻\u200d💼", "👩🏼\u200d💼", "👩🏽\u200d💼", "👩🏾\u200d💼",
            "👩🏿\u200d💼"
        ),
        "🧑\u200d🔬" to listOf(
            "🧑🏻\u200d🔬", "🧑🏼\u200d🔬", "🧑🏽\u200d🔬", "🧑🏾\u200d🔬",
            "🧑🏿\u200d🔬"
        ),
        "👨\u200d🔬" to listOf(
            "👨🏻\u200d🔬", "👨🏼\u200d🔬", "👨🏽\u200d🔬", "👨🏾\u200d🔬",
            "👨🏿\u200d🔬"
        ),
        "👩\u200d🔬" to listOf(
            "👩🏻\u200d🔬", "👩🏼\u200d🔬", "👩🏽\u200d🔬", "👩🏾\u200d🔬",
            "👩🏿\u200d🔬"
        ),
        "🧑\u200d💻" to listOf(
            "🧑🏻\u200d💻", "🧑🏼\u200d💻", "🧑🏽\u200d💻", "🧑🏾\u200d💻",
            "🧑🏿\u200d💻"
        ),
        "👨\u200d💻" to listOf(
            "👨🏻\u200d💻", "👨🏼\u200d💻", "👨🏽\u200d💻", "👨🏾\u200d💻",
            "👨🏿\u200d💻"
        ),
        "👩\u200d💻" to listOf(
            "👩🏻\u200d💻", "👩🏼\u200d💻", "👩🏽\u200d💻", "👩🏾\u200d💻",
            "👩🏿\u200d💻"
        ),
        "🧑\u200d🎤" to listOf(
            "🧑🏻\u200d🎤", "🧑🏼\u200d🎤", "🧑🏽\u200d🎤", "🧑🏾\u200d🎤",
            "🧑🏿\u200d🎤"
        ),
        "👨\u200d🎤" to listOf(
            "👨🏻\u200d🎤", "👨🏼\u200d🎤", "👨🏽\u200d🎤", "👨🏾\u200d🎤",
            "👨🏿\u200d🎤"
        ),
        "👩\u200d🎤" to listOf(
            "👩🏻\u200d🎤", "👩🏼\u200d🎤", "👩🏽\u200d🎤", "👩🏾\u200d🎤",
            "👩🏿\u200d🎤"
        ),
        "🧑\u200d🎨" to listOf(
            "🧑🏻\u200d🎨", "🧑🏼\u200d🎨", "🧑🏽\u200d🎨", "🧑🏾\u200d🎨",
            "🧑🏿\u200d🎨"
        ),
        "👨\u200d🎨" to listOf(
            "👨🏻\u200d🎨", "👨🏼\u200d🎨", "👨🏽\u200d🎨", "👨🏾\u200d🎨",
            "👨🏿\u200d🎨"
        ),
        "👩\u200d🎨" to listOf(
            "👩🏻\u200d🎨", "👩🏼\u200d🎨", "👩🏽\u200d🎨", "👩🏾\u200d🎨",
            "👩🏿\u200d🎨"
        ),
        "🧑\u200d✈\ufe0f" to listOf(
            "🧑🏻\u200d✈\ufe0f", "🧑🏼\u200d✈\ufe0f", "🧑🏽\u200d✈\ufe0f", "🧑🏾\u200d✈\ufe0f",
            "🧑🏿\u200d✈\ufe0f"
        ),
        "👨\u200d✈\ufe0f" to listOf(
            "👨🏻\u200d✈\ufe0f", "👨🏼\u200d✈\ufe0f", "👨🏽\u200d✈\ufe0f", "👨🏾\u200d✈\ufe0f",
            "👨🏿\u200d✈\ufe0f"
        ),
        "👩\u200d✈\ufe0f" to listOf(
            "👩🏻\u200d✈\ufe0f", "👩🏼\u200d✈\ufe0f", "👩🏽\u200d✈\ufe0f", "👩🏾\u200d✈\ufe0f",
            "👩🏿\u200d✈\ufe0f"
        ),
        "🧑\u200d🚀" to listOf(
            "🧑🏻\u200d🚀", "🧑🏼\u200d🚀", "🧑🏽\u200d🚀", "🧑🏾\u200d🚀",
            "🧑🏿\u200d🚀"
        ),
        "👨\u200d🚀" to listOf(
            "👨🏻\u200d🚀", "👨🏼\u200d🚀", "👨🏽\u200d🚀", "👨🏾\u200d🚀",
            "👨🏿\u200d🚀"
        ),
        "👩\u200d🚀" to listOf(
            "👩🏻\u200d🚀", "👩🏼\u200d🚀", "👩🏽\u200d🚀", "👩🏾\u200d🚀",
            "👩🏿\u200d🚀"
        ),
        "🧑\u200d🚒" to listOf(
            "🧑🏻\u200d🚒", "🧑🏼\u200d🚒", "🧑🏽\u200d🚒", "🧑🏾\u200d🚒",
            "🧑🏿\u200d🚒"
        ),
        "👨\u200d🚒" to listOf(
            "👨🏻\u200d🚒", "👨🏼\u200d🚒", "👨🏽\u200d🚒", "👨🏾\u200d🚒",
            "👨🏿\u200d🚒"
        ),
        "👩\u200d🚒" to listOf(
            "👩🏻\u200d🚒", "👩🏼\u200d🚒", "👩🏽\u200d🚒", "👩🏾\u200d🚒",
            "👩🏿\u200d🚒"
        ),
        "👮" to listOf(
            "👮🏻", "👮🏼", "👮🏽", "👮🏾",
            "👮🏿"
        ),
        "👮\u200d♂\ufe0f" to listOf(
            "👮🏻\u200d♂\ufe0f", "👮🏼\u200d♂\ufe0f", "👮🏽\u200d♂\ufe0f", "👮🏾\u200d♂\ufe0f",
            "👮🏿\u200d♂\ufe0f"
        ),
        "👮\u200d♀\ufe0f" to listOf(
            "👮🏻\u200d♀\ufe0f", "👮🏼\u200d♀\ufe0f", "👮🏽\u200d♀\ufe0f", "👮🏾\u200d♀\ufe0f",
            "👮🏿\u200d♀\ufe0f"
        ),
        "🕵" to listOf(
            "🕵🏻", "🕵🏼", "🕵🏽", "🕵🏾",
            "🕵🏿"
        ),
        "🕵\ufe0f\u200d♂\ufe0f" to listOf(
            "🕵🏻\u200d♂\ufe0f", "🕵🏼\u200d♂\ufe0f", "🕵🏽\u200d♂\ufe0f", "🕵🏾\u200d♂\ufe0f",
            "🕵🏿\u200d♂\ufe0f"
        ),
        "🕵\ufe0f\u200d♀\ufe0f" to listOf(
            "🕵🏻\u200d♀\ufe0f", "🕵🏼\u200d♀\ufe0f", "🕵🏽\u200d♀\ufe0f", "🕵🏾\u200d♀\ufe0f",
            "🕵🏿\u200d♀\ufe0f"
        ),
        "💂" to listOf(
            "💂🏻", "💂🏼", "💂🏽", "💂🏾",
            "💂🏿"
        ),
        "💂\u200d♂\ufe0f" to listOf(
            "💂🏻\u200d♂\ufe0f", "💂🏼\u200d♂\ufe0f", "💂🏽\u200d♂\ufe0f", "💂🏾\u200d♂\ufe0f",
            "💂🏿\u200d♂\ufe0f"
        ),
        "💂\u200d♀\ufe0f" to listOf(
            "💂🏻\u200d♀\ufe0f", "💂🏼\u200d♀\ufe0f", "💂🏽\u200d♀\ufe0f", "💂🏾\u200d♀\ufe0f",
            "💂🏿\u200d♀\ufe0f"
        ),
        "🥷" to listOf(
            "🥷🏻", "🥷🏼", "🥷🏽", "🥷🏾",
            "🥷🏿"
        ),
        "👷" to listOf(
            "👷🏻", "👷🏼", "👷🏽", "👷🏾",
            "👷🏿"
        ),
        "👷\u200d♂\ufe0f" to listOf(
            "👷🏻\u200d♂\ufe0f", "👷🏼\u200d♂\ufe0f", "👷🏽\u200d♂\ufe0f", "👷🏾\u200d♂\ufe0f",
            "👷🏿\u200d♂\ufe0f"
        ),
        "👷\u200d♀\ufe0f" to listOf(
            "👷🏻\u200d♀\ufe0f", "👷🏼\u200d♀\ufe0f", "👷🏽\u200d♀\ufe0f", "👷🏾\u200d♀\ufe0f",
            "👷🏿\u200d♀\ufe0f"
        ),
        "🫅" to listOf(
            "🫅🏻", "🫅🏼", "🫅🏽", "🫅🏾",
            "🫅🏿"
        ),
        "🤴" to listOf(
            "🤴🏻", "🤴🏼", "🤴🏽", "🤴🏾",
            "🤴🏿"
        ),
        "👸" to listOf(
            "👸🏻", "👸🏼", "👸🏽", "👸🏾",
            "👸🏿"
        ),
        "👳" to listOf(
            "👳🏻", "👳🏼", "👳🏽", "👳🏾",
            "👳🏿"
        ),
        "👳\u200d♂\ufe0f" to listOf(
            "👳🏻\u200d♂\ufe0f", "👳🏼\u200d♂\ufe0f", "👳🏽\u200d♂\ufe0f", "👳🏾\u200d♂\ufe0f",
            "👳🏿\u200d♂\ufe0f"
        ),
        "👳\u200d♀\ufe0f" to listOf(
            "👳🏻\u200d♀\ufe0f", "👳🏼\u200d♀\ufe0f", "👳🏽\u200d♀\ufe0f", "👳🏾\u200d♀\ufe0f",
            "👳🏿\u200d♀\ufe0f"
        ),
        "👲" to listOf(
            "👲🏻", "👲🏼", "👲🏽", "👲🏾",
            "👲🏿"
        ),
        "🧕" to listOf(
            "🧕🏻", "🧕🏼", "🧕🏽", "🧕🏾",
            "🧕🏿"
        ),
        "🤵" to listOf(
            "🤵🏻", "🤵🏼", "🤵🏽", "🤵🏾",
            "🤵🏿"
        ),
        "🤵\u200d♂\ufe0f" to listOf(
            "🤵🏻\u200d♂\ufe0f", "🤵🏼\u200d♂\ufe0f", "🤵🏽\u200d♂\ufe0f", "🤵🏾\u200d♂\ufe0f",
            "🤵🏿\u200d♂\ufe0f"
        ),
        "🤵\u200d♀\ufe0f" to listOf(
            "🤵🏻\u200d♀\ufe0f", "🤵🏼\u200d♀\ufe0f", "🤵🏽\u200d♀\ufe0f", "🤵🏾\u200d♀\ufe0f",
            "🤵🏿\u200d♀\ufe0f"
        ),
        "👰" to listOf(
            "👰🏻", "👰🏼", "👰🏽", "👰🏾",
            "👰🏿"
        ),
        "👰\u200d♂\ufe0f" to listOf(
            "👰🏻\u200d♂\ufe0f", "👰🏼\u200d♂\ufe0f", "👰🏽\u200d♂\ufe0f", "👰🏾\u200d♂\ufe0f",
            "👰🏿\u200d♂\ufe0f"
        ),
        "👰\u200d♀\ufe0f" to listOf(
            "👰🏻\u200d♀\ufe0f", "👰🏼\u200d♀\ufe0f", "👰🏽\u200d♀\ufe0f", "👰🏾\u200d♀\ufe0f",
            "👰🏿\u200d♀\ufe0f"
        ),
        "🤰" to listOf(
            "🤰🏻", "🤰🏼", "🤰🏽", "🤰🏾",
            "🤰🏿"
        ),
        "🫃" to listOf(
            "🫃🏻", "🫃🏼", "🫃🏽", "🫃🏾",
            "🫃🏿"
        ),
        "🫄" to listOf(
            "🫄🏻", "🫄🏼", "🫄🏽", "🫄🏾",
            "🫄🏿"
        ),
        "🤱" to listOf(
            "🤱🏻", "🤱🏼", "🤱🏽", "🤱🏾",
            "🤱🏿"
        ),
        "👩\u200d🍼" to listOf(
            "👩🏻\u200d🍼", "👩🏼\u200d🍼", "👩🏽\u200d🍼", "👩🏾\u200d🍼",
            "👩🏿\u200d🍼"
        ),
        "👨\u200d🍼" to listOf(
            "👨🏻\u200d🍼", "👨🏼\u200d🍼", "👨🏽\u200d🍼", "👨🏾\u200d🍼",
            "👨🏿\u200d🍼"
        ),
        "🧑\u200d🍼" to listOf(
            "🧑🏻\u200d🍼", "🧑🏼\u200d🍼", "🧑🏽\u200d🍼", "🧑🏾\u200d🍼",
            "🧑🏿\u200d🍼"
        ),
        "👼" to listOf(
            "👼🏻", "👼🏼", "👼🏽", "👼🏾",
            "👼🏿"
        ),
        "🎅" to listOf(
            "🎅🏻", "🎅🏼", "🎅🏽", "🎅🏾",
            "🎅🏿"
        ),
        "🤶" to listOf(
            "🤶🏻", "🤶🏼", "🤶🏽", "🤶🏾",
            "🤶🏿"
        ),
        "🧑\u200d🎄" to listOf(
            "🧑🏻\u200d🎄", "🧑🏼\u200d🎄", "🧑🏽\u200d🎄", "🧑🏾\u200d🎄",
            "🧑🏿\u200d🎄"
        ),
        "🦸" to listOf(
            "🦸🏻", "🦸🏼", "🦸🏽", "🦸🏾",
            "🦸🏿"
        ),
        "🦸\u200d♂\ufe0f" to listOf(
            "🦸🏻\u200d♂\ufe0f", "🦸🏼\u200d♂\ufe0f", "🦸🏽\u200d♂\ufe0f", "🦸🏾\u200d♂\ufe0f",
            "🦸🏿\u200d♂\ufe0f"
        ),
        "🦸\u200d♀\ufe0f" to listOf(
            "🦸🏻\u200d♀\ufe0f", "🦸🏼\u200d♀\ufe0f", "🦸🏽\u200d♀\ufe0f", "🦸🏾\u200d♀\ufe0f",
            "🦸🏿\u200d♀\ufe0f"
        ),
        "🦹" to listOf(
            "🦹🏻", "🦹🏼", "🦹🏽", "🦹🏾",
            "🦹🏿"
        ),
        "🦹\u200d♂\ufe0f" to listOf(
            "🦹🏻\u200d♂\ufe0f", "🦹🏼\u200d♂\ufe0f", "🦹🏽\u200d♂\ufe0f", "🦹🏾\u200d♂\ufe0f",
            "🦹🏿\u200d♂\ufe0f"
        ),
        "🦹\u200d♀\ufe0f" to listOf(
            "🦹🏻\u200d♀\ufe0f", "🦹🏼\u200d♀\ufe0f", "🦹🏽\u200d♀\ufe0f", "🦹🏾\u200d♀\ufe0f",
            "🦹🏿\u200d♀\ufe0f"
        ),
        "🧙" to listOf(
            "🧙🏻", "🧙🏼", "🧙🏽", "🧙🏾",
            "🧙🏿"
        ),
        "🧙\u200d♂\ufe0f" to listOf(
            "🧙🏻\u200d♂\ufe0f", "🧙🏼\u200d♂\ufe0f", "🧙🏽\u200d♂\ufe0f", "🧙🏾\u200d♂\ufe0f",
            "🧙🏿\u200d♂\ufe0f"
        ),
        "🧙\u200d♀\ufe0f" to listOf(
            "🧙🏻\u200d♀\ufe0f", "🧙🏼\u200d♀\ufe0f", "🧙🏽\u200d♀\ufe0f", "🧙🏾\u200d♀\ufe0f",
            "🧙🏿\u200d♀\ufe0f"
        ),
        "🧚" to listOf(
            "🧚🏻", "🧚🏼", "🧚🏽", "🧚🏾",
            "🧚🏿"
        ),
        "🧚\u200d♂\ufe0f" to listOf(
            "🧚🏻\u200d♂\ufe0f", "🧚🏼\u200d♂\ufe0f", "🧚🏽\u200d♂\ufe0f", "🧚🏾\u200d♂\ufe0f",
            "🧚🏿\u200d♂\ufe0f"
        ),
        "🧚\u200d♀\ufe0f" to listOf(
            "🧚🏻\u200d♀\ufe0f", "🧚🏼\u200d♀\ufe0f", "🧚🏽\u200d♀\ufe0f", "🧚🏾\u200d♀\ufe0f",
            "🧚🏿\u200d♀\ufe0f"
        ),
        "🧛" to listOf(
            "🧛🏻", "🧛🏼", "🧛🏽", "🧛🏾",
            "🧛🏿"
        ),
        "🧛\u200d♂\ufe0f" to listOf(
            "🧛🏻\u200d♂\ufe0f", "🧛🏼\u200d♂\ufe0f", "🧛🏽\u200d♂\ufe0f", "🧛🏾\u200d♂\ufe0f",
            "🧛🏿\u200d♂\ufe0f"
        ),
        "🧛\u200d♀\ufe0f" to listOf(
            "🧛🏻\u200d♀\ufe0f", "🧛🏼\u200d♀\ufe0f", "🧛🏽\u200d♀\ufe0f", "🧛🏾\u200d♀\ufe0f",
            "🧛🏿\u200d♀\ufe0f"
        ),
        "🧜" to listOf(
            "🧜🏻", "🧜🏼", "🧜🏽", "🧜🏾",
            "🧜🏿"
        ),
        "🧜\u200d♂\ufe0f" to listOf(
            "🧜🏻\u200d♂\ufe0f", "🧜🏼\u200d♂\ufe0f", "🧜🏽\u200d♂\ufe0f", "🧜🏾\u200d♂\ufe0f",
            "🧜🏿\u200d♂\ufe0f"
        ),
        "🧜\u200d♀\ufe0f" to listOf(
            "🧜🏻\u200d♀\ufe0f", "🧜🏼\u200d♀\ufe0f", "🧜🏽\u200d♀\ufe0f", "🧜🏾\u200d♀\ufe0f",
            "🧜🏿\u200d♀\ufe0f"
        ),
        "🧝" to listOf(
            "🧝🏻", "🧝🏼", "🧝🏽", "🧝🏾",
            "🧝🏿"
        ),
        "🧝\u200d♂\ufe0f" to listOf(
            "🧝🏻\u200d♂\ufe0f", "🧝🏼\u200d♂\ufe0f", "🧝🏽\u200d♂\ufe0f", "🧝🏾\u200d♂\ufe0f",
            "🧝🏿\u200d♂\ufe0f"
        ),
        "🧝\u200d♀\ufe0f" to listOf(
            "🧝🏻\u200d♀\ufe0f", "🧝🏼\u200d♀\ufe0f", "🧝🏽\u200d♀\ufe0f", "🧝🏾\u200d♀\ufe0f",
            "🧝🏿\u200d♀\ufe0f"
        ),
        "💆" to listOf(
            "💆🏻", "💆🏼", "💆🏽", "💆🏾",
            "💆🏿"
        ),
        "💆\u200d♂\ufe0f" to listOf(
            "💆🏻\u200d♂\ufe0f", "💆🏼\u200d♂\ufe0f", "💆🏽\u200d♂\ufe0f", "💆🏾\u200d♂\ufe0f",
            "💆🏿\u200d♂\ufe0f"
        ),
        "💆\u200d♀\ufe0f" to listOf(
            "💆🏻\u200d♀\ufe0f", "💆🏼\u200d♀\ufe0f", "💆🏽\u200d♀\ufe0f", "💆🏾\u200d♀\ufe0f",
            "💆🏿\u200d♀\ufe0f"
        ),
        "💇" to listOf(
            "💇🏻", "💇🏼", "💇🏽", "💇🏾",
            "💇🏿"
        ),
        "💇\u200d♂\ufe0f" to listOf(
            "💇🏻\u200d♂\ufe0f", "💇🏼\u200d♂\ufe0f", "💇🏽\u200d♂\ufe0f", "💇🏾\u200d♂\ufe0f",
            "💇🏿\u200d♂\ufe0f"
        ),
        "💇\u200d♀\ufe0f" to listOf(
            "💇🏻\u200d♀\ufe0f", "💇🏼\u200d♀\ufe0f", "💇🏽\u200d♀\ufe0f", "💇🏾\u200d♀\ufe0f",
            "💇🏿\u200d♀\ufe0f"
        ),
        "🚶" to listOf(
            "🚶🏻", "🚶🏼", "🚶🏽", "🚶🏾",
            "🚶🏿"
        ),
        "🚶\u200d♂\ufe0f" to listOf(
            "🚶🏻\u200d♂\ufe0f", "🚶🏼\u200d♂\ufe0f", "🚶🏽\u200d♂\ufe0f", "🚶🏾\u200d♂\ufe0f",
            "🚶🏿\u200d♂\ufe0f"
        ),
        "🚶\u200d♀\ufe0f" to listOf(
            "🚶🏻\u200d♀\ufe0f", "🚶🏼\u200d♀\ufe0f", "🚶🏽\u200d♀\ufe0f", "🚶🏾\u200d♀\ufe0f",
            "🚶🏿\u200d♀\ufe0f"
        ),
        "🚶\u200d➡\ufe0f" to listOf(
            "🚶🏻\u200d➡\ufe0f", "🚶🏼\u200d➡\ufe0f", "🚶🏽\u200d➡\ufe0f", "🚶🏾\u200d➡\ufe0f",
            "🚶🏿\u200d➡\ufe0f"
        ),
        "🚶\u200d♀\ufe0f\u200d➡\ufe0f" to listOf(
            "🚶🏻\u200d♀\ufe0f\u200d➡\ufe0f", "🚶🏼\u200d♀\ufe0f\u200d➡\ufe0f", "🚶🏽\u200d♀\ufe0f\u200d➡\ufe0f", "🚶🏾\u200d♀\ufe0f\u200d➡\ufe0f",
            "🚶🏿\u200d♀\ufe0f\u200d➡\ufe0f"
        ),
        "🚶\u200d♂\ufe0f\u200d➡\ufe0f" to listOf(
            "🚶🏻\u200d♂\ufe0f\u200d➡\ufe0f", "🚶🏼\u200d♂\ufe0f\u200d➡\ufe0f", "🚶🏽\u200d♂\ufe0f\u200d➡\ufe0f", "🚶🏾\u200d♂\ufe0f\u200d➡\ufe0f",
            "🚶🏿\u200d♂\ufe0f\u200d➡\ufe0f"
        ),
        "🧍" to listOf(
            "🧍🏻", "🧍🏼", "🧍🏽", "🧍🏾",
            "🧍🏿"
        ),
        "🧍\u200d♂\ufe0f" to listOf(
            "🧍🏻\u200d♂\ufe0f", "🧍🏼\u200d♂\ufe0f", "🧍🏽\u200d♂\ufe0f", "🧍🏾\u200d♂\ufe0f",
            "🧍🏿\u200d♂\ufe0f"
        ),
        "🧍\u200d♀\ufe0f" to listOf(
            "🧍🏻\u200d♀\ufe0f", "🧍🏼\u200d♀\ufe0f", "🧍🏽\u200d♀\ufe0f", "🧍🏾\u200d♀\ufe0f",
            "🧍🏿\u200d♀\ufe0f"
        ),
        "🧎" to listOf(
            "🧎🏻", "🧎🏼", "🧎🏽", "🧎🏾",
            "🧎🏿"
        ),
        "🧎\u200d♂\ufe0f" to listOf(
            "🧎🏻\u200d♂\ufe0f", "🧎🏼\u200d♂\ufe0f", "🧎🏽\u200d♂\ufe0f", "🧎🏾\u200d♂\ufe0f",
            "🧎🏿\u200d♂\ufe0f"
        ),
        "🧎\u200d♀\ufe0f" to listOf(
            "🧎🏻\u200d♀\ufe0f", "🧎🏼\u200d♀\ufe0f", "🧎🏽\u200d♀\ufe0f", "🧎🏾\u200d♀\ufe0f",
            "🧎🏿\u200d♀\ufe0f"
        ),
        "🧎\u200d➡\ufe0f" to listOf(
            "🧎🏻\u200d➡\ufe0f", "🧎🏼\u200d➡\ufe0f", "🧎🏽\u200d➡\ufe0f", "🧎🏾\u200d➡\ufe0f",
            "🧎🏿\u200d➡\ufe0f"
        ),
        "🧎\u200d♀\ufe0f\u200d➡\ufe0f" to listOf(
            "🧎🏻\u200d♀\ufe0f\u200d➡\ufe0f", "🧎🏼\u200d♀\ufe0f\u200d➡\ufe0f", "🧎🏽\u200d♀\ufe0f\u200d➡\ufe0f", "🧎🏾\u200d♀\ufe0f\u200d➡\ufe0f",
            "🧎🏿\u200d♀\ufe0f\u200d➡\ufe0f"
        ),
        "🧎\u200d♂\ufe0f\u200d➡\ufe0f" to listOf(
            "🧎🏻\u200d♂\ufe0f\u200d➡\ufe0f", "🧎🏼\u200d♂\ufe0f\u200d➡\ufe0f", "🧎🏽\u200d♂\ufe0f\u200d➡\ufe0f", "🧎🏾\u200d♂\ufe0f\u200d➡\ufe0f",
            "🧎🏿\u200d♂\ufe0f\u200d➡\ufe0f"
        ),
        "🧑\u200d🦯" to listOf(
            "🧑🏻\u200d🦯", "🧑🏼\u200d🦯", "🧑🏽\u200d🦯", "🧑🏾\u200d🦯",
            "🧑🏿\u200d🦯"
        ),
        "🧑\u200d🦯\u200d➡\ufe0f" to listOf(
            "🧑🏻\u200d🦯\u200d➡\ufe0f", "🧑🏼\u200d🦯\u200d➡\ufe0f", "🧑🏽\u200d🦯\u200d➡\ufe0f", "🧑🏾\u200d🦯\u200d➡\ufe0f",
            "🧑🏿\u200d🦯\u200d➡\ufe0f"
        ),
        "👨\u200d🦯" to listOf(
            "👨🏻\u200d🦯", "👨🏼\u200d🦯", "👨🏽\u200d🦯", "👨🏾\u200d🦯",
            "👨🏿\u200d🦯"
        ),
        "👨\u200d🦯\u200d➡\ufe0f" to listOf(
            "👨🏻\u200d🦯\u200d➡\ufe0f", "👨🏼\u200d🦯\u200d➡\ufe0f", "👨🏽\u200d🦯\u200d➡\ufe0f", "👨🏾\u200d🦯\u200d➡\ufe0f",
            "👨🏿\u200d🦯\u200d➡\ufe0f"
        ),
        "👩\u200d🦯" to listOf(
            "👩🏻\u200d🦯", "👩🏼\u200d🦯", "👩🏽\u200d🦯", "👩🏾\u200d🦯",
            "👩🏿\u200d🦯"
        ),
        "👩\u200d🦯\u200d➡\ufe0f" to listOf(
            "👩🏻\u200d🦯\u200d➡\ufe0f", "👩🏼\u200d🦯\u200d➡\ufe0f", "👩🏽\u200d🦯\u200d➡\ufe0f", "👩🏾\u200d🦯\u200d➡\ufe0f",
            "👩🏿\u200d🦯\u200d➡\ufe0f"
        ),
        "🧑\u200d🦼" to listOf(
            "🧑🏻\u200d🦼", "🧑🏼\u200d🦼", "🧑🏽\u200d🦼", "🧑🏾\u200d🦼",
            "🧑🏿\u200d🦼"
        ),
        "🧑\u200d🦼\u200d➡\ufe0f" to listOf(
            "🧑🏻\u200d🦼\u200d➡\ufe0f", "🧑🏼\u200d🦼\u200d➡\ufe0f", "🧑🏽\u200d🦼\u200d➡\ufe0f", "🧑🏾\u200d🦼\u200d➡\ufe0f",
            "🧑🏿\u200d🦼\u200d➡\ufe0f"
        ),
        "👨\u200d🦼" to listOf(
            "👨🏻\u200d🦼", "👨🏼\u200d🦼", "👨🏽\u200d🦼", "👨🏾\u200d🦼",
            "👨🏿\u200d🦼"
        ),
        "👨\u200d🦼\u200d➡\ufe0f" to listOf(
            "👨🏻\u200d🦼\u200d➡\ufe0f", "👨🏼\u200d🦼\u200d➡\ufe0f", "👨🏽\u200d🦼\u200d➡\ufe0f", "👨🏾\u200d🦼\u200d➡\ufe0f",
            "👨🏿\u200d🦼\u200d➡\ufe0f"
        ),
        "👩\u200d🦼" to listOf(
            "👩🏻\u200d🦼", "👩🏼\u200d🦼", "👩🏽\u200d🦼", "👩🏾\u200d🦼",
            "👩🏿\u200d🦼"
        ),
        "👩\u200d🦼\u200d➡\ufe0f" to listOf(
            "👩🏻\u200d🦼\u200d➡\ufe0f", "👩🏼\u200d🦼\u200d➡\ufe0f", "👩🏽\u200d🦼\u200d➡\ufe0f", "👩🏾\u200d🦼\u200d➡\ufe0f",
            "👩🏿\u200d🦼\u200d➡\ufe0f"
        ),
        "🧑\u200d🦽" to listOf(
            "🧑🏻\u200d🦽", "🧑🏼\u200d🦽", "🧑🏽\u200d🦽", "🧑🏾\u200d🦽",
            "🧑🏿\u200d🦽"
        ),
        "🧑\u200d🦽\u200d➡\ufe0f" to listOf(
            "🧑🏻\u200d🦽\u200d➡\ufe0f", "🧑🏼\u200d🦽\u200d➡\ufe0f", "🧑🏽\u200d🦽\u200d➡\ufe0f", "🧑🏾\u200d🦽\u200d➡\ufe0f",
            "🧑🏿\u200d🦽\u200d➡\ufe0f"
        ),
        "👨\u200d🦽" to listOf(
            "👨🏻\u200d🦽", "👨🏼\u200d🦽", "👨🏽\u200d🦽", "👨🏾\u200d🦽",
            "👨🏿\u200d🦽"
        ),
        "👨\u200d🦽\u200d➡\ufe0f" to listOf(
            "👨🏻\u200d🦽\u200d➡\ufe0f", "👨🏼\u200d🦽\u200d➡\ufe0f", "👨🏽\u200d🦽\u200d➡\ufe0f", "👨🏾\u200d🦽\u200d➡\ufe0f",
            "👨🏿\u200d🦽\u200d➡\ufe0f"
        ),
        "👩\u200d🦽" to listOf(
            "👩🏻\u200d🦽", "👩🏼\u200d🦽", "👩🏽\u200d🦽", "👩🏾\u200d🦽",
            "👩🏿\u200d🦽"
        ),
        "👩\u200d🦽\u200d➡\ufe0f" to listOf(
            "👩🏻\u200d🦽\u200d➡\ufe0f", "👩🏼\u200d🦽\u200d➡\ufe0f", "👩🏽\u200d🦽\u200d➡\ufe0f", "👩🏾\u200d🦽\u200d➡\ufe0f",
            "👩🏿\u200d🦽\u200d➡\ufe0f"
        ),
        "🏃" to listOf(
            "🏃🏻", "🏃🏼", "🏃🏽", "🏃🏾",
            "🏃🏿"
        ),
        "🏃\u200d♂\ufe0f" to listOf(
            "🏃🏻\u200d♂\ufe0f", "🏃🏼\u200d♂\ufe0f", "🏃🏽\u200d♂\ufe0f", "🏃🏾\u200d♂\ufe0f",
            "🏃🏿\u200d♂\ufe0f"
        ),
        "🏃\u200d♀\ufe0f" to listOf(
            "🏃🏻\u200d♀\ufe0f", "🏃🏼\u200d♀\ufe0f", "🏃🏽\u200d♀\ufe0f", "🏃🏾\u200d♀\ufe0f",
            "🏃🏿\u200d♀\ufe0f"
        ),
        "🏃\u200d➡\ufe0f" to listOf(
            "🏃🏻\u200d➡\ufe0f", "🏃🏼\u200d➡\ufe0f", "🏃🏽\u200d➡\ufe0f", "🏃🏾\u200d➡\ufe0f",
            "🏃🏿\u200d➡\ufe0f"
        ),
        "🏃\u200d♀\ufe0f\u200d➡\ufe0f" to listOf(
            "🏃🏻\u200d♀\ufe0f\u200d➡\ufe0f", "🏃🏼\u200d♀\ufe0f\u200d➡\ufe0f", "🏃🏽\u200d♀\ufe0f\u200d➡\ufe0f", "🏃🏾\u200d♀\ufe0f\u200d➡\ufe0f",
            "🏃🏿\u200d♀\ufe0f\u200d➡\ufe0f"
        ),
        "🏃\u200d♂\ufe0f\u200d➡\ufe0f" to listOf(
            "🏃🏻\u200d♂\ufe0f\u200d➡\ufe0f", "🏃🏼\u200d♂\ufe0f\u200d➡\ufe0f", "🏃🏽\u200d♂\ufe0f\u200d➡\ufe0f", "🏃🏾\u200d♂\ufe0f\u200d➡\ufe0f",
            "🏃🏿\u200d♂\ufe0f\u200d➡\ufe0f"
        ),
        "🧑\u200d🩰" to listOf(
            "🧑🏻\u200d🩰", "🧑🏼\u200d🩰", "🧑🏽\u200d🩰", "🧑🏾\u200d🩰",
            "🧑🏿\u200d🩰"
        ),
        "💃" to listOf(
            "💃🏻", "💃🏼", "💃🏽", "💃🏾",
            "💃🏿"
        ),
        "🕺" to listOf(
            "🕺🏻", "🕺🏼", "🕺🏽", "🕺🏾",
            "🕺🏿"
        ),
        "🕴" to listOf(
            "🕴🏻", "🕴🏼", "🕴🏽", "🕴🏾",
            "🕴🏿"
        ),
        "👯" to listOf(
            "👯🏻", "👯🏼", "👯🏽", "👯🏾",
            "👯🏿"
        ),
        "👯\u200d♂\ufe0f" to listOf(
            "👯🏻\u200d♂\ufe0f", "👯🏼\u200d♂\ufe0f", "👯🏽\u200d♂\ufe0f", "👯🏾\u200d♂\ufe0f",
            "👯🏿\u200d♂\ufe0f"
        ),
        "👯\u200d♀\ufe0f" to listOf(
            "👯🏻\u200d♀\ufe0f", "👯🏼\u200d♀\ufe0f", "👯🏽\u200d♀\ufe0f", "👯🏾\u200d♀\ufe0f",
            "👯🏿\u200d♀\ufe0f"
        ),
        "🧖" to listOf(
            "🧖🏻", "🧖🏼", "🧖🏽", "🧖🏾",
            "🧖🏿"
        ),
        "🧖\u200d♂\ufe0f" to listOf(
            "🧖🏻\u200d♂\ufe0f", "🧖🏼\u200d♂\ufe0f", "🧖🏽\u200d♂\ufe0f", "🧖🏾\u200d♂\ufe0f",
            "🧖🏿\u200d♂\ufe0f"
        ),
        "🧖\u200d♀\ufe0f" to listOf(
            "🧖🏻\u200d♀\ufe0f", "🧖🏼\u200d♀\ufe0f", "🧖🏽\u200d♀\ufe0f", "🧖🏾\u200d♀\ufe0f",
            "🧖🏿\u200d♀\ufe0f"
        ),
        "🧗" to listOf(
            "🧗🏻", "🧗🏼", "🧗🏽", "🧗🏾",
            "🧗🏿"
        ),
        "🧗\u200d♂\ufe0f" to listOf(
            "🧗🏻\u200d♂\ufe0f", "🧗🏼\u200d♂\ufe0f", "🧗🏽\u200d♂\ufe0f", "🧗🏾\u200d♂\ufe0f",
            "🧗🏿\u200d♂\ufe0f"
        ),
        "🧗\u200d♀\ufe0f" to listOf(
            "🧗🏻\u200d♀\ufe0f", "🧗🏼\u200d♀\ufe0f", "🧗🏽\u200d♀\ufe0f", "🧗🏾\u200d♀\ufe0f",
            "🧗🏿\u200d♀\ufe0f"
        ),
        "🏇" to listOf(
            "🏇🏻", "🏇🏼", "🏇🏽", "🏇🏾",
            "🏇🏿"
        ),
        "🏂" to listOf(
            "🏂🏻", "🏂🏼", "🏂🏽", "🏂🏾",
            "🏂🏿"
        ),
        "🏌" to listOf(
            "🏌🏻", "🏌🏼", "🏌🏽", "🏌🏾",
            "🏌🏿"
        ),
        "🏌\ufe0f\u200d♂\ufe0f" to listOf(
            "🏌🏻\u200d♂\ufe0f", "🏌🏼\u200d♂\ufe0f", "🏌🏽\u200d♂\ufe0f", "🏌🏾\u200d♂\ufe0f",
            "🏌🏿\u200d♂\ufe0f"
        ),
        "🏌\ufe0f\u200d♀\ufe0f" to listOf(
            "🏌🏻\u200d♀\ufe0f", "🏌🏼\u200d♀\ufe0f", "🏌🏽\u200d♀\ufe0f", "🏌🏾\u200d♀\ufe0f",
            "🏌🏿\u200d♀\ufe0f"
        ),
        "🏄" to listOf(
            "🏄🏻", "🏄🏼", "🏄🏽", "🏄🏾",
            "🏄🏿"
        ),
        "🏄\u200d♂\ufe0f" to listOf(
            "🏄🏻\u200d♂\ufe0f", "🏄🏼\u200d♂\ufe0f", "🏄🏽\u200d♂\ufe0f", "🏄🏾\u200d♂\ufe0f",
            "🏄🏿\u200d♂\ufe0f"
        ),
        "🏄\u200d♀\ufe0f" to listOf(
            "🏄🏻\u200d♀\ufe0f", "🏄🏼\u200d♀\ufe0f", "🏄🏽\u200d♀\ufe0f", "🏄🏾\u200d♀\ufe0f",
            "🏄🏿\u200d♀\ufe0f"
        ),
        "🚣" to listOf(
            "🚣🏻", "🚣🏼", "🚣🏽", "🚣🏾",
            "🚣🏿"
        ),
        "🚣\u200d♂\ufe0f" to listOf(
            "🚣🏻\u200d♂\ufe0f", "🚣🏼\u200d♂\ufe0f", "🚣🏽\u200d♂\ufe0f", "🚣🏾\u200d♂\ufe0f",
            "🚣🏿\u200d♂\ufe0f"
        ),
        "🚣\u200d♀\ufe0f" to listOf(
            "🚣🏻\u200d♀\ufe0f", "🚣🏼\u200d♀\ufe0f", "🚣🏽\u200d♀\ufe0f", "🚣🏾\u200d♀\ufe0f",
            "🚣🏿\u200d♀\ufe0f"
        ),
        "🏊" to listOf(
            "🏊🏻", "🏊🏼", "🏊🏽", "🏊🏾",
            "🏊🏿"
        ),
        "🏊\u200d♂\ufe0f" to listOf(
            "🏊🏻\u200d♂\ufe0f", "🏊🏼\u200d♂\ufe0f", "🏊🏽\u200d♂\ufe0f", "🏊🏾\u200d♂\ufe0f",
            "🏊🏿\u200d♂\ufe0f"
        ),
        "🏊\u200d♀\ufe0f" to listOf(
            "🏊🏻\u200d♀\ufe0f", "🏊🏼\u200d♀\ufe0f", "🏊🏽\u200d♀\ufe0f", "🏊🏾\u200d♀\ufe0f",
            "🏊🏿\u200d♀\ufe0f"
        ),
        "⛹\ufe0f" to listOf(
            "⛹🏻", "⛹🏼", "⛹🏽", "⛹🏾",
            "⛹🏿"
        ),
        "⛹\ufe0f\u200d♂\ufe0f" to listOf(
            "⛹🏻\u200d♂\ufe0f", "⛹🏼\u200d♂\ufe0f", "⛹🏽\u200d♂\ufe0f", "⛹🏾\u200d♂\ufe0f",
            "⛹🏿\u200d♂\ufe0f"
        ),
        "⛹\ufe0f\u200d♀\ufe0f" to listOf(
            "⛹🏻\u200d♀\ufe0f", "⛹🏼\u200d♀\ufe0f", "⛹🏽\u200d♀\ufe0f", "⛹🏾\u200d♀\ufe0f",
            "⛹🏿\u200d♀\ufe0f"
        ),
        "🏋" to listOf(
            "🏋🏻", "🏋🏼", "🏋🏽", "🏋🏾",
            "🏋🏿"
        ),
        "🏋\ufe0f\u200d♂\ufe0f" to listOf(
            "🏋🏻\u200d♂\ufe0f", "🏋🏼\u200d♂\ufe0f", "🏋🏽\u200d♂\ufe0f", "🏋🏾\u200d♂\ufe0f",
            "🏋🏿\u200d♂\ufe0f"
        ),
        "🏋\ufe0f\u200d♀\ufe0f" to listOf(
            "🏋🏻\u200d♀\ufe0f", "🏋🏼\u200d♀\ufe0f", "🏋🏽\u200d♀\ufe0f", "🏋🏾\u200d♀\ufe0f",
            "🏋🏿\u200d♀\ufe0f"
        ),
        "🚴" to listOf(
            "🚴🏻", "🚴🏼", "🚴🏽", "🚴🏾",
            "🚴🏿"
        ),
        "🚴\u200d♂\ufe0f" to listOf(
            "🚴🏻\u200d♂\ufe0f", "🚴🏼\u200d♂\ufe0f", "🚴🏽\u200d♂\ufe0f", "🚴🏾\u200d♂\ufe0f",
            "🚴🏿\u200d♂\ufe0f"
        ),
        "🚴\u200d♀\ufe0f" to listOf(
            "🚴🏻\u200d♀\ufe0f", "🚴🏼\u200d♀\ufe0f", "🚴🏽\u200d♀\ufe0f", "🚴🏾\u200d♀\ufe0f",
            "🚴🏿\u200d♀\ufe0f"
        ),
        "🚵" to listOf(
            "🚵🏻", "🚵🏼", "🚵🏽", "🚵🏾",
            "🚵🏿"
        ),
        "🚵\u200d♂\ufe0f" to listOf(
            "🚵🏻\u200d♂\ufe0f", "🚵🏼\u200d♂\ufe0f", "🚵🏽\u200d♂\ufe0f", "🚵🏾\u200d♂\ufe0f",
            "🚵🏿\u200d♂\ufe0f"
        ),
        "🚵\u200d♀\ufe0f" to listOf(
            "🚵🏻\u200d♀\ufe0f", "🚵🏼\u200d♀\ufe0f", "🚵🏽\u200d♀\ufe0f", "🚵🏾\u200d♀\ufe0f",
            "🚵🏿\u200d♀\ufe0f"
        ),
        "🤸" to listOf(
            "🤸🏻", "🤸🏼", "🤸🏽", "🤸🏾",
            "🤸🏿"
        ),
        "🤸\u200d♂\ufe0f" to listOf(
            "🤸🏻\u200d♂\ufe0f", "🤸🏼\u200d♂\ufe0f", "🤸🏽\u200d♂\ufe0f", "🤸🏾\u200d♂\ufe0f",
            "🤸🏿\u200d♂\ufe0f"
        ),
        "🤸\u200d♀\ufe0f" to listOf(
            "🤸🏻\u200d♀\ufe0f", "🤸🏼\u200d♀\ufe0f", "🤸🏽\u200d♀\ufe0f", "🤸🏾\u200d♀\ufe0f",
            "🤸🏿\u200d♀\ufe0f"
        ),
        "🤼" to listOf(
            "🤼🏻", "🤼🏼", "🤼🏽", "🤼🏾",
            "🤼🏿"
        ),
        "🤼\u200d♂\ufe0f" to listOf(
            "🤼🏻\u200d♂\ufe0f", "🤼🏼\u200d♂\ufe0f", "🤼🏽\u200d♂\ufe0f", "🤼🏾\u200d♂\ufe0f",
            "🤼🏿\u200d♂\ufe0f"
        ),
        "🤼\u200d♀\ufe0f" to listOf(
            "🤼🏻\u200d♀\ufe0f", "🤼🏼\u200d♀\ufe0f", "🤼🏽\u200d♀\ufe0f", "🤼🏾\u200d♀\ufe0f",
            "🤼🏿\u200d♀\ufe0f"
        ),
        "🤽" to listOf(
            "🤽🏻", "🤽🏼", "🤽🏽", "🤽🏾",
            "🤽🏿"
        ),
        "🤽\u200d♂\ufe0f" to listOf(
            "🤽🏻\u200d♂\ufe0f", "🤽🏼\u200d♂\ufe0f", "🤽🏽\u200d♂\ufe0f", "🤽🏾\u200d♂\ufe0f",
            "🤽🏿\u200d♂\ufe0f"
        ),
        "🤽\u200d♀\ufe0f" to listOf(
            "🤽🏻\u200d♀\ufe0f", "🤽🏼\u200d♀\ufe0f", "🤽🏽\u200d♀\ufe0f", "🤽🏾\u200d♀\ufe0f",
            "🤽🏿\u200d♀\ufe0f"
        ),
        "🤾" to listOf(
            "🤾🏻", "🤾🏼", "🤾🏽", "🤾🏾",
            "🤾🏿"
        ),
        "🤾\u200d♂\ufe0f" to listOf(
            "🤾🏻\u200d♂\ufe0f", "🤾🏼\u200d♂\ufe0f", "🤾🏽\u200d♂\ufe0f", "🤾🏾\u200d♂\ufe0f",
            "🤾🏿\u200d♂\ufe0f"
        ),
        "🤾\u200d♀\ufe0f" to listOf(
            "🤾🏻\u200d♀\ufe0f", "🤾🏼\u200d♀\ufe0f", "🤾🏽\u200d♀\ufe0f", "🤾🏾\u200d♀\ufe0f",
            "🤾🏿\u200d♀\ufe0f"
        ),
        "🤹" to listOf(
            "🤹🏻", "🤹🏼", "🤹🏽", "🤹🏾",
            "🤹🏿"
        ),
        "🤹\u200d♂\ufe0f" to listOf(
            "🤹🏻\u200d♂\ufe0f", "🤹🏼\u200d♂\ufe0f", "🤹🏽\u200d♂\ufe0f", "🤹🏾\u200d♂\ufe0f",
            "🤹🏿\u200d♂\ufe0f"
        ),
        "🤹\u200d♀\ufe0f" to listOf(
            "🤹🏻\u200d♀\ufe0f", "🤹🏼\u200d♀\ufe0f", "🤹🏽\u200d♀\ufe0f", "🤹🏾\u200d♀\ufe0f",
            "🤹🏿\u200d♀\ufe0f"
        ),
        "🧘" to listOf(
            "🧘🏻", "🧘🏼", "🧘🏽", "🧘🏾",
            "🧘🏿"
        ),
        "🧘\u200d♂\ufe0f" to listOf(
            "🧘🏻\u200d♂\ufe0f", "🧘🏼\u200d♂\ufe0f", "🧘🏽\u200d♂\ufe0f", "🧘🏾\u200d♂\ufe0f",
            "🧘🏿\u200d♂\ufe0f"
        ),
        "🧘\u200d♀\ufe0f" to listOf(
            "🧘🏻\u200d♀\ufe0f", "🧘🏼\u200d♀\ufe0f", "🧘🏽\u200d♀\ufe0f", "🧘🏾\u200d♀\ufe0f",
            "🧘🏿\u200d♀\ufe0f"
        ),
        "🛀" to listOf(
            "🛀🏻", "🛀🏼", "🛀🏽", "🛀🏾",
            "🛀🏿"
        ),
        "🛌" to listOf(
            "🛌🏻", "🛌🏼", "🛌🏽", "🛌🏾",
            "🛌🏿"
        ),
        "🧑\u200d🤝\u200d🧑" to listOf(
            "🧑🏻\u200d🤝\u200d🧑🏻", "🧑🏻\u200d🤝\u200d🧑🏼", "🧑🏻\u200d🤝\u200d🧑🏽", "🧑🏻\u200d🤝\u200d🧑🏾",
            "🧑🏻\u200d🤝\u200d🧑🏿", "🧑🏼\u200d🤝\u200d🧑🏻", "🧑🏼\u200d🤝\u200d🧑🏼", "🧑🏼\u200d🤝\u200d🧑🏽",
            "🧑🏼\u200d🤝\u200d🧑🏾", "🧑🏼\u200d🤝\u200d🧑🏿", "🧑🏽\u200d🤝\u200d🧑🏻", "🧑🏽\u200d🤝\u200d🧑🏼",
            "🧑🏽\u200d🤝\u200d🧑🏽", "🧑🏽\u200d🤝\u200d🧑🏾", "🧑🏽\u200d🤝\u200d🧑🏿", "🧑🏾\u200d🤝\u200d🧑🏻",
            "🧑🏾\u200d🤝\u200d🧑🏼", "🧑🏾\u200d🤝\u200d🧑🏽", "🧑🏾\u200d🤝\u200d🧑🏾", "🧑🏾\u200d🤝\u200d🧑🏿",
            "🧑🏿\u200d🤝\u200d🧑🏻", "🧑🏿\u200d🤝\u200d🧑🏼", "🧑🏿\u200d🤝\u200d🧑🏽", "🧑🏿\u200d🤝\u200d🧑🏾",
            "🧑🏿\u200d🤝\u200d🧑🏿"
        ),
        "👭" to listOf(
            "👭🏻", "👩🏻\u200d🤝\u200d👩🏼", "👩🏻\u200d🤝\u200d👩🏽", "👩🏻\u200d🤝\u200d👩🏾",
            "👩🏻\u200d🤝\u200d👩🏿", "👩🏼\u200d🤝\u200d👩🏻", "👭🏼", "👩🏼\u200d🤝\u200d👩🏽",
            "👩🏼\u200d🤝\u200d👩🏾", "👩🏼\u200d🤝\u200d👩🏿", "👩🏽\u200d🤝\u200d👩🏻", "👩🏽\u200d🤝\u200d👩🏼",
            "👭🏽", "👩🏽\u200d🤝\u200d👩🏾", "👩🏽\u200d🤝\u200d👩🏿", "👩🏾\u200d🤝\u200d👩🏻",
            "👩🏾\u200d🤝\u200d👩🏼", "👩🏾\u200d🤝\u200d👩🏽", "👭🏾", "👩🏾\u200d🤝\u200d👩🏿",
            "👩🏿\u200d🤝\u200d👩🏻", "👩🏿\u200d🤝\u200d👩🏼", "👩🏿\u200d🤝\u200d👩🏽", "👩🏿\u200d🤝\u200d👩🏾",
            "👭🏿"
        ),
        "👫" to listOf(
            "👫🏻", "👩🏻\u200d🤝\u200d👨🏼", "👩🏻\u200d🤝\u200d👨🏽", "👩🏻\u200d🤝\u200d👨🏾",
            "👩🏻\u200d🤝\u200d👨🏿", "👩🏼\u200d🤝\u200d👨🏻", "👫🏼", "👩🏼\u200d🤝\u200d👨🏽",
            "👩🏼\u200d🤝\u200d👨🏾", "👩🏼\u200d🤝\u200d👨🏿", "👩🏽\u200d🤝\u200d👨🏻", "👩🏽\u200d🤝\u200d👨🏼",
            "👫🏽", "👩🏽\u200d🤝\u200d👨🏾", "👩🏽\u200d🤝\u200d👨🏿", "👩🏾\u200d🤝\u200d👨🏻",
            "👩🏾\u200d🤝\u200d👨🏼", "👩🏾\u200d🤝\u200d👨🏽", "👫🏾", "👩🏾\u200d🤝\u200d👨🏿",
            "👩🏿\u200d🤝\u200d👨🏻", "👩🏿\u200d🤝\u200d👨🏼", "👩🏿\u200d🤝\u200d👨🏽", "👩🏿\u200d🤝\u200d👨🏾",
            "👫🏿"
        ),
        "👬" to listOf(
            "👬🏻", "👨🏻\u200d🤝\u200d👨🏼", "👨🏻\u200d🤝\u200d👨🏽", "👨🏻\u200d🤝\u200d👨🏾",
            "👨🏻\u200d🤝\u200d👨🏿", "👨🏼\u200d🤝\u200d👨🏻", "👬🏼", "👨🏼\u200d🤝\u200d👨🏽",
            "👨🏼\u200d🤝\u200d👨🏾", "👨🏼\u200d🤝\u200d👨🏿", "👨🏽\u200d🤝\u200d👨🏻", "👨🏽\u200d🤝\u200d👨🏼",
            "👬🏽", "👨🏽\u200d🤝\u200d👨🏾", "👨🏽\u200d🤝\u200d👨🏿", "👨🏾\u200d🤝\u200d👨🏻",
            "👨🏾\u200d🤝\u200d👨🏼", "👨🏾\u200d🤝\u200d👨🏽", "👬🏾", "👨🏾\u200d🤝\u200d👨🏿",
            "👨🏿\u200d🤝\u200d👨🏻", "👨🏿\u200d🤝\u200d👨🏼", "👨🏿\u200d🤝\u200d👨🏽", "👨🏿\u200d🤝\u200d👨🏾",
            "👬🏿"
        ),
        "💏" to listOf(
            "💏🏻", "💏🏼", "💏🏽", "💏🏾",
            "💏🏿"
        ),
        "👩\u200d❤\ufe0f\u200d💋\u200d👨" to listOf(
            "👩🏻\u200d❤\ufe0f\u200d💋\u200d👨🏻", "👩🏻\u200d❤\ufe0f\u200d💋\u200d👨🏼", "👩🏻\u200d❤\ufe0f\u200d💋\u200d👨🏽", "👩🏻\u200d❤\ufe0f\u200d💋\u200d👨🏾",
            "👩🏻\u200d❤\ufe0f\u200d💋\u200d👨🏿", "👩🏼\u200d❤\ufe0f\u200d💋\u200d👨🏻", "👩🏼\u200d❤\ufe0f\u200d💋\u200d👨🏼", "👩🏼\u200d❤\ufe0f\u200d💋\u200d👨🏽",
            "👩🏼\u200d❤\ufe0f\u200d💋\u200d👨🏾", "👩🏼\u200d❤\ufe0f\u200d💋\u200d👨🏿", "👩🏽\u200d❤\ufe0f\u200d💋\u200d👨🏻", "👩🏽\u200d❤\ufe0f\u200d💋\u200d👨🏼",
            "👩🏽\u200d❤\ufe0f\u200d💋\u200d👨🏽", "👩🏽\u200d❤\ufe0f\u200d💋\u200d👨🏾", "👩🏽\u200d❤\ufe0f\u200d💋\u200d👨🏿", "👩🏾\u200d❤\ufe0f\u200d💋\u200d👨🏻",
            "👩🏾\u200d❤\ufe0f\u200d💋\u200d👨🏼", "👩🏾\u200d❤\ufe0f\u200d💋\u200d👨🏽", "👩🏾\u200d❤\ufe0f\u200d💋\u200d👨🏾", "👩🏾\u200d❤\ufe0f\u200d💋\u200d👨🏿",
            "👩🏿\u200d❤\ufe0f\u200d💋\u200d👨🏻", "👩🏿\u200d❤\ufe0f\u200d💋\u200d👨🏼", "👩🏿\u200d❤\ufe0f\u200d💋\u200d👨🏽", "👩🏿\u200d❤\ufe0f\u200d💋\u200d👨🏾",
            "👩🏿\u200d❤\ufe0f\u200d💋\u200d👨🏿"
        ),
        "👨\u200d❤\ufe0f\u200d💋\u200d👨" to listOf(
            "👨🏻\u200d❤\ufe0f\u200d💋\u200d👨🏻", "👨🏻\u200d❤\ufe0f\u200d💋\u200d👨🏼", "👨🏻\u200d❤\ufe0f\u200d💋\u200d👨🏽", "👨🏻\u200d❤\ufe0f\u200d💋\u200d👨🏾",
            "👨🏻\u200d❤\ufe0f\u200d💋\u200d👨🏿", "👨🏼\u200d❤\ufe0f\u200d💋\u200d👨🏻", "👨🏼\u200d❤\ufe0f\u200d💋\u200d👨🏼", "👨🏼\u200d❤\ufe0f\u200d💋\u200d👨🏽",
            "👨🏼\u200d❤\ufe0f\u200d💋\u200d👨🏾", "👨🏼\u200d❤\ufe0f\u200d💋\u200d👨🏿", "👨🏽\u200d❤\ufe0f\u200d💋\u200d👨🏻", "👨🏽\u200d❤\ufe0f\u200d💋\u200d👨🏼",
            "👨🏽\u200d❤\ufe0f\u200d💋\u200d👨🏽", "👨🏽\u200d❤\ufe0f\u200d💋\u200d👨🏾", "👨🏽\u200d❤\ufe0f\u200d💋\u200d👨🏿", "👨🏾\u200d❤\ufe0f\u200d💋\u200d👨🏻",
            "👨🏾\u200d❤\ufe0f\u200d💋\u200d👨🏼", "👨🏾\u200d❤\ufe0f\u200d💋\u200d👨🏽", "👨🏾\u200d❤\ufe0f\u200d💋\u200d👨🏾", "👨🏾\u200d❤\ufe0f\u200d💋\u200d👨🏿",
            "👨🏿\u200d❤\ufe0f\u200d💋\u200d👨🏻", "👨🏿\u200d❤\ufe0f\u200d💋\u200d👨🏼", "👨🏿\u200d❤\ufe0f\u200d💋\u200d👨🏽", "👨🏿\u200d❤\ufe0f\u200d💋\u200d👨🏾",
            "👨🏿\u200d❤\ufe0f\u200d💋\u200d👨🏿"
        ),
        "👩\u200d❤\ufe0f\u200d💋\u200d👩" to listOf(
            "👩🏻\u200d❤\ufe0f\u200d💋\u200d👩🏻", "👩🏻\u200d❤\ufe0f\u200d💋\u200d👩🏼", "👩🏻\u200d❤\ufe0f\u200d💋\u200d👩🏽", "👩🏻\u200d❤\ufe0f\u200d💋\u200d👩🏾",
            "👩🏻\u200d❤\ufe0f\u200d💋\u200d👩🏿", "👩🏼\u200d❤\ufe0f\u200d💋\u200d👩🏻", "👩🏼\u200d❤\ufe0f\u200d💋\u200d👩🏼", "👩🏼\u200d❤\ufe0f\u200d💋\u200d👩🏽",
            "👩🏼\u200d❤\ufe0f\u200d💋\u200d👩🏾", "👩🏼\u200d❤\ufe0f\u200d💋\u200d👩🏿", "👩🏽\u200d❤\ufe0f\u200d💋\u200d👩🏻", "👩🏽\u200d❤\ufe0f\u200d💋\u200d👩🏼",
            "👩🏽\u200d❤\ufe0f\u200d💋\u200d👩🏽", "👩🏽\u200d❤\ufe0f\u200d💋\u200d👩🏾", "👩🏽\u200d❤\ufe0f\u200d💋\u200d👩🏿", "👩🏾\u200d❤\ufe0f\u200d💋\u200d👩🏻",
            "👩🏾\u200d❤\ufe0f\u200d💋\u200d👩🏼", "👩🏾\u200d❤\ufe0f\u200d💋\u200d👩🏽", "👩🏾\u200d❤\ufe0f\u200d💋\u200d👩🏾", "👩🏾\u200d❤\ufe0f\u200d💋\u200d👩🏿",
            "👩🏿\u200d❤\ufe0f\u200d💋\u200d👩🏻", "👩🏿\u200d❤\ufe0f\u200d💋\u200d👩🏼", "👩🏿\u200d❤\ufe0f\u200d💋\u200d👩🏽", "👩🏿\u200d❤\ufe0f\u200d💋\u200d👩🏾",
            "👩🏿\u200d❤\ufe0f\u200d💋\u200d👩🏿"
        ),
        "💑" to listOf(
            "💑🏻", "💑🏼", "💑🏽", "💑🏾",
            "💑🏿"
        ),
        "👩\u200d❤\ufe0f\u200d👨" to listOf(
            "👩🏻\u200d❤\ufe0f\u200d👨🏻", "👩🏻\u200d❤\ufe0f\u200d👨🏼", "👩🏻\u200d❤\ufe0f\u200d👨🏽", "👩🏻\u200d❤\ufe0f\u200d👨🏾",
            "👩🏻\u200d❤\ufe0f\u200d👨🏿", "👩🏼\u200d❤\ufe0f\u200d👨🏻", "👩🏼\u200d❤\ufe0f\u200d👨🏼", "👩🏼\u200d❤\ufe0f\u200d👨🏽",
            "👩🏼\u200d❤\ufe0f\u200d👨🏾", "👩🏼\u200d❤\ufe0f\u200d👨🏿", "👩🏽\u200d❤\ufe0f\u200d👨🏻", "👩🏽\u200d❤\ufe0f\u200d👨🏼",
            "👩🏽\u200d❤\ufe0f\u200d👨🏽", "👩🏽\u200d❤\ufe0f\u200d👨🏾", "👩🏽\u200d❤\ufe0f\u200d👨🏿", "👩🏾\u200d❤\ufe0f\u200d👨🏻",
            "👩🏾\u200d❤\ufe0f\u200d👨🏼", "👩🏾\u200d❤\ufe0f\u200d👨🏽", "👩🏾\u200d❤\ufe0f\u200d👨🏾", "👩🏾\u200d❤\ufe0f\u200d👨🏿",
            "👩🏿\u200d❤\ufe0f\u200d👨🏻", "👩🏿\u200d❤\ufe0f\u200d👨🏼", "👩🏿\u200d❤\ufe0f\u200d👨🏽", "👩🏿\u200d❤\ufe0f\u200d👨🏾",
            "👩🏿\u200d❤\ufe0f\u200d👨🏿"
        ),
        "👨\u200d❤\ufe0f\u200d👨" to listOf(
            "👨🏻\u200d❤\ufe0f\u200d👨🏻", "👨🏻\u200d❤\ufe0f\u200d👨🏼", "👨🏻\u200d❤\ufe0f\u200d👨🏽", "👨🏻\u200d❤\ufe0f\u200d👨🏾",
            "👨🏻\u200d❤\ufe0f\u200d👨🏿", "👨🏼\u200d❤\ufe0f\u200d👨🏻", "👨🏼\u200d❤\ufe0f\u200d👨🏼", "👨🏼\u200d❤\ufe0f\u200d👨🏽",
            "👨🏼\u200d❤\ufe0f\u200d👨🏾", "👨🏼\u200d❤\ufe0f\u200d👨🏿", "👨🏽\u200d❤\ufe0f\u200d👨🏻", "👨🏽\u200d❤\ufe0f\u200d👨🏼",
            "👨🏽\u200d❤\ufe0f\u200d👨🏽", "👨🏽\u200d❤\ufe0f\u200d👨🏾", "👨🏽\u200d❤\ufe0f\u200d👨🏿", "👨🏾\u200d❤\ufe0f\u200d👨🏻",
            "👨🏾\u200d❤\ufe0f\u200d👨🏼", "👨🏾\u200d❤\ufe0f\u200d👨🏽", "👨🏾\u200d❤\ufe0f\u200d👨🏾", "👨🏾\u200d❤\ufe0f\u200d👨🏿",
            "👨🏿\u200d❤\ufe0f\u200d👨🏻", "👨🏿\u200d❤\ufe0f\u200d👨🏼", "👨🏿\u200d❤\ufe0f\u200d👨🏽", "👨🏿\u200d❤\ufe0f\u200d👨🏾",
            "👨🏿\u200d❤\ufe0f\u200d👨🏿"
        ),
        "👩\u200d❤\ufe0f\u200d👩" to listOf(
            "👩🏻\u200d❤\ufe0f\u200d👩🏻", "👩🏻\u200d❤\ufe0f\u200d👩🏼", "👩🏻\u200d❤\ufe0f\u200d👩🏽", "👩🏻\u200d❤\ufe0f\u200d👩🏾",
            "👩🏻\u200d❤\ufe0f\u200d👩🏿", "👩🏼\u200d❤\ufe0f\u200d👩🏻", "👩🏼\u200d❤\ufe0f\u200d👩🏼", "👩🏼\u200d❤\ufe0f\u200d👩🏽",
            "👩🏼\u200d❤\ufe0f\u200d👩🏾", "👩🏼\u200d❤\ufe0f\u200d👩🏿", "👩🏽\u200d❤\ufe0f\u200d👩🏻", "👩🏽\u200d❤\ufe0f\u200d👩🏼",
            "👩🏽\u200d❤\ufe0f\u200d👩🏽", "👩🏽\u200d❤\ufe0f\u200d👩🏾", "👩🏽\u200d❤\ufe0f\u200d👩🏿", "👩🏾\u200d❤\ufe0f\u200d👩🏻",
            "👩🏾\u200d❤\ufe0f\u200d👩🏼", "👩🏾\u200d❤\ufe0f\u200d👩🏽", "👩🏾\u200d❤\ufe0f\u200d👩🏾", "👩🏾\u200d❤\ufe0f\u200d👩🏿",
            "👩🏿\u200d❤\ufe0f\u200d👩🏻", "👩🏿\u200d❤\ufe0f\u200d👩🏼", "👩🏿\u200d❤\ufe0f\u200d👩🏽", "👩🏿\u200d❤\ufe0f\u200d👩🏾",
            "👩🏿\u200d❤\ufe0f\u200d👩🏿"
        ),
    )

    /** 不区分基础表情或某个肤色版本：返回同一族 [基础, 肤色…]，未知返回 null。 */
    private val families: Map<String, List<String>> = buildMap {
        variants.forEach { (base, tones) ->
            val family = listOf(base) + tones
            family.forEach { put(it, family) }
        }
    }

    fun familyFor(emoji: String): List<String>? = families[emoji]

    fun hasVariants(emoji: String): Boolean = families[emoji]?.size?.let { it > 1 } == true
}
