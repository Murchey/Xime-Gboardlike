package com.kingzcheung.xime.service

import org.junit.Assert.*
import org.junit.Test

class EditorClearTest {
    @Test fun middleKeepsSuffix() {
        assertEquals(EditorSnapshot("后文😀", 0, 0), EditorSnapshot("前文后文😀", 2, 2).clearedBeforeCursor())
    }
    @Test fun beginningIsUnchanged() {
        val before = EditorSnapshot("abc", 0, 0)
        assertSame(before, before.clearedBeforeCursor())
    }
    @Test fun endClearsAll() {
        assertEquals(EditorSnapshot("", 0, 0), EditorSnapshot("abc", 3, 3).clearedBeforeCursor())
    }
    @Test fun reversedSelectionIsPreserved() {
        assertEquals(EditorSnapshot("cdef", 2, 0), EditorSnapshot("abcdef", 4, 2).clearedBeforeCursor())
    }
    @Test fun undoRedoRestoresWholeTransaction() {
        val before = EditorSnapshot("前文😀后文", 4, 4)
        var current = before.clearedBeforeCursor()
        val after = current
        val history = EditorUndoHistory()
        history.record(1, before, current, true)
        val replace: (EditorSnapshot, EditorSnapshot) -> Boolean = { expected, target ->
            assertEquals(expected, current)
            current = target
            true
        }
        assertTrue(history.apply(1, current, false, replace))
        assertEquals(before, current)
        assertTrue(history.apply(1, current, true, replace))
        assertEquals(after, current)
    }
}
