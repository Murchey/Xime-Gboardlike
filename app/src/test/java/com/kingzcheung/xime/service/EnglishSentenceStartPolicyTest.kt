package com.kingzcheung.xime.service

import android.text.InputType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnglishSentenceStartPolicyTest {
    @Test fun `requires preference editor support and cursor sentence mode`() {
        val sentence = InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        assertTrue(EnglishSentenceStartPolicy.shouldCapitalize(true, true, false, sentence))
        assertFalse(EnglishSentenceStartPolicy.shouldCapitalize(false, true, false, sentence))
        assertFalse(EnglishSentenceStartPolicy.shouldCapitalize(true, false, false, sentence))
        assertFalse(EnglishSentenceStartPolicy.shouldCapitalize(true, true, true, sentence))
        assertFalse(EnglishSentenceStartPolicy.shouldCapitalize(true, true, false, 0))
        assertFalse(EnglishSentenceStartPolicy.shouldCapitalize(true, true, false, InputType.TYPE_TEXT_FLAG_CAP_WORDS))
    }

    @Test fun `pre-shift also requires eligible layout and no pending composition`() {
        val sentence = InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        assertTrue(EnglishSentenceStartPolicy.shouldAutoShift(true, true, false, true, false, sentence))
        assertFalse(EnglishSentenceStartPolicy.shouldAutoShift(true, true, false, false, false, sentence))
        assertFalse(EnglishSentenceStartPolicy.shouldAutoShift(true, true, false, true, true, sentence))
        assertFalse(EnglishSentenceStartPolicy.shouldAutoShift(false, true, false, true, false, sentence))
        assertFalse(EnglishSentenceStartPolicy.shouldAutoShift(true, true, true, true, false, sentence))
        assertFalse(EnglishSentenceStartPolicy.shouldAutoShift(true, true, false, true, false, 0))
    }

}
