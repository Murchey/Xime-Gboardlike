package com.kingzcheung.xime.rerank

/** 与 rerank_mnn_jni.cc 对接；需先通过 MnnPredictionEngine.loadNativeLibrary 载入 libmnn_jni.so。 */
internal object RerankMnnNative {
    fun load(modelPath: String): Boolean = nativeLoad(modelPath)

    /** sequence 的最后一个 token 仅作预测目标；对 scoreStarts[i]+1 起到末尾的候选目标求总 logprob。 */
    fun score(sequences: Array<IntArray>, scoreStarts: IntArray): DoubleArray? = nativeScore(sequences, scoreStarts)

    fun release() = nativeRelease()

    private external fun nativeLoad(modelPath: String): Boolean
    private external fun nativeScore(sequences: Array<IntArray>, scoreStarts: IntArray): DoubleArray?
    private external fun nativeRelease()
}
