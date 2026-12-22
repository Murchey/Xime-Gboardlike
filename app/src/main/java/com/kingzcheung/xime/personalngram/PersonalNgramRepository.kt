package com.kingzcheung.xime.personalngram

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import org.json.JSONArray
import java.io.File
import java.io.IOException

object PersonalNgramPreferences {
    private const val PREFS = "personal_ngram_prefs"
    private const val KEY_RERANK = "rerank_enabled"
    private const val KEY_SCHEDULE = "schedule_enabled"
    private const val KEY_HOUR = "schedule_hour"
    private const val KEY_MINUTE = "schedule_minute"
    private const val KEY_LAST_AT = "last_train_at"
    private const val KEY_LAST_TRIGGER = "last_train_trigger"
    private const val KEY_LAST_SENTENCES = "last_train_sentences"
    private const val KEY_LAST_CHARS = "last_train_chars"
    private const val KEY_USER_DICTS = "user_dicts"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isRerankEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_RERANK, false)
    fun setRerankEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_RERANK, enabled).apply()
    }

    fun isScheduleEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_SCHEDULE, true)

    fun selectedUserDicts(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_USER_DICTS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optString(i).takeIf { it.isNotBlank() }
            }.distinct()
        }.getOrDefault(emptyList())
    }

    fun setSelectedUserDicts(context: Context, names: Collection<String>) {
        val unique = names.filter { it.isNotBlank() }.distinct().sorted()
        val raw = JSONArray().apply { unique.forEach { put(it) } }.toString()
        prefs(context).edit().putString(KEY_USER_DICTS, raw).apply()
    }

    fun scheduleHour(context: Context): Int = prefs(context).getInt(KEY_HOUR, 3).coerceIn(0, 23)
    fun scheduleMinute(context: Context): Int = prefs(context).getInt(KEY_MINUTE, 0).coerceIn(0, 59)
    fun setSchedule(context: Context, enabled: Boolean, hour: Int, minute: Int) {
        prefs(context).edit()
            .putBoolean(KEY_SCHEDULE, enabled)
            .putInt(KEY_HOUR, hour.coerceIn(0, 23))
            .putInt(KEY_MINUTE, minute.coerceIn(0, 59))
            .apply()
    }

    fun lastTrainAt(context: Context): Long = prefs(context).getLong(KEY_LAST_AT, 0L)
    fun lastTrainTrigger(context: Context): String = prefs(context).getString(KEY_LAST_TRIGGER, "").orEmpty()
    fun setLastTraining(context: Context, sentenceCount: Int, charCount: Int, trainedAt: Long, trigger: String) {
        prefs(context).edit()
            .putLong(KEY_LAST_AT, trainedAt)
            .putString(KEY_LAST_TRIGGER, trigger)
            .putInt(KEY_LAST_SENTENCES, sentenceCount)
            .putInt(KEY_LAST_CHARS, charCount)
            .apply()
    }

    fun resetTraining(context: Context) {
        prefs(context).edit()
            .remove(KEY_LAST_AT)
            .remove(KEY_LAST_TRIGGER)
            .remove(KEY_LAST_SENTENCES)
            .remove(KEY_LAST_CHARS)
            .apply()
    }
}

data class PersonalNgramStatus(
    val rerankEnabled: Boolean,
    val scheduleEnabled: Boolean,
    val scheduleHour: Int,
    val scheduleMinute: Int,
    val lastTrainAt: Long,
    val lastTrigger: String,
    val modelExists: Boolean,
    val modelBytes: Long,
    val selectedUserDicts: List<String> = emptyList(),
)

/** 本机个人 N-gram 模型持久化；只触碰个人模型文件，不修改用户词典或旧版 .gram。 */
object PersonalNgramRepository {
    private const val DIR = "personal-ngram"
    private const val MODEL_FILE = "model.json"
    private const val LEGACY_CORPUS_FILE = "corpus.txt"

    private val lock = Any()

    @Volatile
    private var cachedModel: PersonalNgramModel? = null

    @Volatile
    private var cachedStamp: String? = null

    fun dir(context: Context): File = File(context.applicationContext.filesDir, DIR)
    fun modelFile(context: Context): File = File(dir(context), MODEL_FILE)

    fun hasModel(context: Context): Boolean = modelFile(context).let { it.isFile && it.length() > 0L }

    /** 旧版本的上屏采集中止后，清掉遗留的 corpus.txt 中间文件。 */
    fun purgeLegacyCollectedCorpus(context: Context) {
        synchronized(lock) {
            runCatching { File(dir(context), LEGACY_CORPUS_FILE).delete() }
        }
    }

    fun saveModel(context: Context, model: PersonalNgramModel) {
        synchronized(lock) {
            val file = modelFile(context)
            val parent = file.parentFile
            if (parent != null && !parent.exists()) parent.mkdirs()
            val tmp = File(parent, "$MODEL_FILE.tmp")
            tmp.writeText(model.toJson(), Charsets.UTF_8)
            if (file.exists()) file.delete()
            if (!tmp.renameTo(file)) {
                file.writeText(model.toJson(), Charsets.UTF_8)
                tmp.delete()
            }
            cachedModel = null
            cachedStamp = null
        }
    }

    fun loadModel(context: Context): PersonalNgramModel? {
        val file = modelFile(context)
        if (!file.isFile || file.length() <= 0L) {
            cachedModel = null
            cachedStamp = null
            return null
        }
        val stamp = "${file.length()}:${file.lastModified()}"
        if (stamp == cachedStamp) return cachedModel
        synchronized(lock) {
            if (stamp == cachedStamp) return cachedModel
            val parsed = runCatching {
                val text = file.readText(Charsets.UTF_8)
                PersonalNgramModel.fromJson(text)
            }.getOrNull()
            cachedModel = parsed
            cachedStamp = if (parsed != null) stamp else null
            return parsed
        }
    }

    /** 读取并校验个人微调模型文件；不限制导入大小，仅在完全合法时原子替换当前模型，失败保留原模型。 */
    fun importModel(context: Context, uri: Uri): Result<PersonalNgramModel> = runCatching {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("无法读取所选文件")
        val bytes = input.use { it.readBytes() }
        val model = PersonalNgramModel.fromJson(bytes.toString(Charsets.UTF_8))
            ?: throw IOException("不是有效的个人微调模型文件")
        saveModel(context, model)
        model
    }

    /** 将当前个人微调模型导出到系统文件选择器给定的 Uri。 */
    fun exportModel(context: Context, uri: Uri): Result<Long> = runCatching {
        val file = modelFile(context)
        if (!file.isFile || file.length() <= 0L) throw IOException("个人微调模型不存在")
        val output = context.contentResolver.openOutputStream(uri) ?: throw IOException("无法打开导出位置")
        output.use { out ->
            file.inputStream().use { input -> input.copyTo(out) }
        }
        file.length()
    }

    fun status(context: Context): PersonalNgramStatus {
        synchronized(lock) {
            val model = modelFile(context)
            return PersonalNgramStatus(
                rerankEnabled = PersonalNgramPreferences.isRerankEnabled(context),
                scheduleEnabled = PersonalNgramPreferences.isScheduleEnabled(context),
                scheduleHour = PersonalNgramPreferences.scheduleHour(context),
                scheduleMinute = PersonalNgramPreferences.scheduleMinute(context),
                lastTrainAt = PersonalNgramPreferences.lastTrainAt(context),
                lastTrigger = PersonalNgramPreferences.lastTrainTrigger(context),
                modelExists = model.isFile && model.length() > 0L,
                modelBytes = if (model.isFile) model.length() else 0L,
                selectedUserDicts = PersonalNgramPreferences.selectedUserDicts(context),
            )
        }
    }

    /** 恢复备份后丢弃内存模型缓存，确保下次重排重新读取落盘文件。 */
    fun invalidateModelCache() {
        synchronized(lock) {
            cachedModel = null
            cachedStamp = null
        }
    }

    fun clearData(context: Context) {
        synchronized(lock) {
            dir(context).listFiles()?.forEach { runCatching { it.delete() } }
            cachedModel = null
            cachedStamp = null
        }
        PersonalNgramPreferences.resetTraining(context)
    }
}

object PersonalNgramRerank {
    fun scores(context: Context, candidates: List<Pair<Int, String>>): Map<Int, Double>? {
        if (!PersonalNgramPreferences.isRerankEnabled(context)) return null
        val model = PersonalNgramRepository.loadModel(context) ?: return null
        if (candidates.size < 2) return null
        val out = HashMap<Int, Double>(candidates.size)
        for ((index, text) in candidates) {
            val score = model.score(text) ?: return null
            out[index] = score
        }
        return out
    }
}
