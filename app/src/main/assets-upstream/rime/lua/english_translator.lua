local M = {}

function M.init(env)
  env.table_translator = Component.Translator(env.engine, "", "table_translator@translator")
end

function M.func(input, segment, env)
  local code = input:lower()
  local translation = env.table_translator:query(code, segment)
  if not translation then return end

  local ctx = env.engine.context
  local sentence_cap = input == code and input:match("^[a-z][a-z'%-]*$")
    and ctx:get_option("english_autocap") and ctx:get_option("english_autocap_sentence_start")
  local all_caps = input ~= code and input == input:upper() and #input:gsub("[^A-Z]", "") >= 2
  for cand in translation:iter() do
    if input ~= code and cand.preedit == code then
      cand.preedit = input
    end
    local text = cand.text
    if (input ~= code or sentence_cap) and text:sub(1, #code):lower() == code then
      if all_caps then
        text = text:upper()
      elseif sentence_cap then
        text = text:gsub("^%l", string.upper)
      else
        text = input .. text:sub(#code + 1)
      end
    end
    if text == cand.text then
      yield(cand)
    else
      yield(ShadowCandidate(cand, cand.type, text, cand.comment))
    end
  end
end

return M
