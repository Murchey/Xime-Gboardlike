package com.kingzcheung.xime.personalngram

import android.content.Context
import android.net.Uri
import com.kingzcheung.xime.rerank.CandidateRerankSchemaPatch
import com.kingzcheung.xime.rime.RimeConfigHelper
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.UserDictIoManager
import com.kingzcheung.xime.ui.keyboard.isT9Schema
import com.kingzcheung.xime.util.FileLogger

enum class PersonalNgramTrigger(val wire: String, val displayName: String) {
    MANUAL("manual", "手动"),
    DAILY("daily", "每日定时"),
    IMPORT("import", "导入");

    companion object {
        fun fromWire(value: String): PersonalNgramTrigger? = values().firstOrNull { it.wire == value }
    }
}

sealed class PersonalNgramTrainResult {
    data class Success(
        val sentences: Int,
        val chars: Int,
        val trainedAt: Long,
        val modelBytes: Long,
        val trigger: PersonalNgramTrigger,
    ) : PersonalNgramTrainResult()

    data class InsufficientData(val chars: Int, val required: Int) : PersonalNgramTrainResult()
    data class Failed(val message: String) : PersonalNgramTrainResult()
}

sealed class PersonalNgramImportResult {
    data class Success(
        val sentences: Int,
        val chars: Int,
        val modelBytes: Long,
        val trainedAt: Long,
    ) : PersonalNgramImportResult()

    data class Failed(val message: String) : PersonalNgramImportResult()
}

object PersonalNgramTrainer {
    private const val TAG = "PersonalNgramTrainer"
    const val MIN_USER_DICT_CORPUS_CHARS = 1
    private val trainLock = Any()

    fun train(context: Context, trigger: PersonalNgramTrigger): PersonalNgramTrainResult {
        val app = context.applicationContext
        synchronized(trainLock) {
            return try {
                PersonalNgramRepository.purgeLegacyCollectedCorpus(app)
                val lines = readSelectedUserDicts(app)
                val chars = lines.sumOf { it.length }
                if (chars < MIN_USER_DICT_CORPUS_CHARS) {
                    return PersonalNgramTrainResult.InsufficientData(chars, MIN_USER_DICT_CORPUS_CHARS)
                }
                FileLogger.i(TAG, "personal ngram corpus: userDictWords=${lines.size} chars=$chars")
                val now = System.currentTimeMillis()
                val model = PersonalNgramModel.train(lines, now)
                    ?: return PersonalNgramTrainResult.InsufficientData(chars, MIN_USER_DICT_CORPUS_CHARS)
                PersonalNgramRepository.saveModel(app, model)
                PersonalNgramPreferences.setLastTraining(app, model.sentenceCount, model.charCount, now, trigger.wire)
                PersonalNgramPreferences.setRerankEnabled(app, true)
                applyRerankSchema(app)
                PersonalNgramTrainResult.Success(
                    sentences = model.sentenceCount,
                    chars = model.charCount,
                    trainedAt = now,
                    modelBytes = PersonalNgramRepository.modelFile(app).length(),
                    trigger = trigger,
                )
            } catch (t: Throwable) {
                FileLogger.w(TAG, "personal ngram train failed: ${t.message}")
                PersonalNgramTrainResult.Failed(t.message ?: "训练失败")
            }
        }
    }

    /** 导入合法的个人微调模型并立即启用个人重排；失败时保留原模型。 */
    fun import(context: Context, uri: Uri): PersonalNgramImportResult {
        val app = context.applicationContext
        synchronized(trainLock) {
            return try {
                val model = PersonalNgramRepository.importModel(app, uri).getOrThrow()
                val trainedAt = if (model.trainedAt > 0L) model.trainedAt else System.currentTimeMillis()
                PersonalNgramPreferences.setLastTraining(
                    app,
                    model.sentenceCount,
                    model.charCount,
                    trainedAt,
                    PersonalNgramTrigger.IMPORT.wire,
                )
                PersonalNgramPreferences.setRerankEnabled(app, true)
                applyRerankSchema(app)
                FileLogger.i(TAG, "imported personal ngram model: sentences=${model.sentenceCount} chars=${model.charCount}")
                PersonalNgramImportResult.Success(
                    sentences = model.sentenceCount,
                    chars = model.charCount,
                    modelBytes = PersonalNgramRepository.modelFile(app).length(),
                    trainedAt = trainedAt,
                )
            } catch (t: Throwable) {
                FileLogger.w(TAG, "import personal ngram model failed: ${t.message}")
                PersonalNgramImportResult.Failed(t.message ?: "导入失败")
            }
        }
    }

    /** 只读所选已积累用户词典中的有效中文词条；不改写词典。 */
    private fun readSelectedUserDicts(app: Context): List<String> {
        val selected = PersonalNgramPreferences.selectedUserDicts(app)
        if (selected.isEmpty()) return emptyList()
        val available = runCatching {
            UserDictIoManager.list(app).map { it.name }.toSet()
        }.getOrDefault(emptySet())
        val out = ArrayList<String>()
        for (name in selected) {
            if (name !in available) continue
            val entries = runCatching { UserDictIoManager.readEntries(name) }
                .onFailure { FileLogger.w(TAG, "read selected user dict failed: ${it.message}") }
                .getOrDefault(emptyList())
            if (entries.isNotEmpty()) out += PersonalNgramUserDict.corpusLines(entries)
        }
        return out
    }

    /** 启用个人重排后补上 n-best schema 补丁，并按需增量部署，使训练后可立即重排。 */
    private fun applyRerankSchema(app: Context) {
        runCatching {
            val userDataDir = SchemaManager.getRimeDir(app).absolutePath
            val changed = CandidateRerankSchemaPatch.ensureAll(userDataDir, enabled = true) { id ->
                !isT9Schema(id)
            }
            if (changed > 0) {
                RimeConfigHelper.deployInstalledSchema(app)
            }
        }.onFailure {
            FileLogger.w(TAG, "apply personal rerank schema failed: ${it.message}")
        }
    }
}
