--[[
	#302@abcdefg233  #305@Mirtle

	自动大写英文词汇：
	- 关闭 english_autocap option 时保持原行为
	- 输入首字母大写，候选词转换为首字母大写： Hello → Hello
	- 输入至少前 2 个字母大写，候选词转换为全部大写： HEllo → HELLO
	- 开启 english_autocap option 后，小写英文候选也自动首字母大写： hello → Hello

    大写时无法动态调整词频
--]]
local function autocap_filter(input, env)
    local code = env.engine.context.input -- 输入码
    local codeLen = #code
    local autoCap = env.engine.context:get_option("english_autocap")
    local sentenceStart = env.engine.context:get_option("english_autocap_sentence_start")
    local codeAllUCase = false
    local codeUCase = false
    local autoCapThisCode = false

    -- 标点输入码不转换，单字母英文也可在句首自动大写。
    if code:find("^%p") then
        for cand in input:iter() do
            yield(cand)
        end
        return
    -- 输入码前 2 - n 位大写
    elseif code:find("^%u%u+.*") then
        codeAllUCase = true
    -- 输入码首位大写
    elseif code:find("^%u.*") then
        codeUCase = true
    -- 宿主允许且位于句首时，纯小写英文候选首字母大写
    elseif autoCap and sentenceStart and code:find("^%l[%l'%-]*$") then
        codeUCase = true
        autoCapThisCode = true
    else
        for cand in input:iter() do
            yield(cand)
        end
        return
    end

    local pureCode = code:gsub("[%s%p]", "")     -- 删除标点和空格的输入码
    local pureCodeLower = pureCode:lower()
    for cand in input:iter() do
        local text = cand.text                   -- 候选词
        local pureText = text:gsub("[%s%p]", "") -- 删除标点和空格的候选词
        local autoCandidate = autoCapThisCode
            and text:find("^%l[%a'%-]*$") ~= nil
            and pureText:lower():sub(1, #pureCodeLower) == pureCodeLower
        if
            text:find("[^%w%p%s]") or                 -- 候选词包含非字母和数字、非标点符号、非空格的字符
            text:find("%s") or                        -- 候选词中包含空格
            (autoCapThisCode and not autoCandidate) or -- 自动大写只处理纯小写、且与输入前缀匹配的英文候选
            (not autoCandidate and
                (pureText:find("^" .. code) or       -- 输入码完全匹配候选词
                    (cand.type ~= "completion" and   -- 单词与其对应的编码不一致
                        pureCode:lower() ~= pureText:lower())))
        then
            yield(cand)
        -- 输入码前 2~10 位大写，候选词转换为全大写
        elseif codeAllUCase then
            text = text:upper()
            yield(Candidate(cand.type, 0, codeLen, text, cand.comment))
        -- 输入码首位大写，候选词转换为首位大写
        elseif codeUCase then
            text = text:gsub("^%a", string.upper)
            yield(Candidate(cand.type, 0, codeLen, text, cand.comment))
        else
            yield(cand)
        end
    end
end

return autocap_filter
