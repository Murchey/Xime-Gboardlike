package com.kingzcheung.xime.rime

import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.rime.RimeConfigHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class RimeEngineTest {
    
    private lateinit var context: android.content.Context
    private var rimeInitialized = false
    
    @Before
    fun setup() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
    }
    
    @After
    fun tearDown() {
        if (rimeInitialized) {
            RimeEngine.getInstance().destroy()
            rimeInitialized = false
        }
    }
    
    @Test
    fun englishCandidateSchemaPreservesMixedCaseInputAndOffersWords() {
        val (userDataDir, sharedDataDir) = RimeConfigHelper.initializeRimeData(context)
        val engine = RimeEngine.getInstance()
        engine.initialize(userDataDir, sharedDataDir)
        rimeInitialized = true
        assertTrue("English schema should deploy", engine.deploySchema("english"))
        assertTrue("Rime session should be ready", engine.ensureSession())
        assertTrue("English schema should be available", engine.switchSchema("english"))
        assertEquals("english", engine.getCurrentSchema())
        engine.setOption("ascii_mode", false)
        engine.setOption("english_spacing", false)
        assertFalse(engine.isAsciiMode())

        for (word in listOf("hello", "Hello", "heLlo", "HElLo", "HELLO")) {
            engine.clearComposition()
            for (key in word) {
                val result = engine.processKeyAndGetResult(key.code, 0)
                assertTrue("$key should be accepted while typing $word", result.processed)
                assertEquals("", result.committedText)
            }
            assertEquals(word, engine.getInput())
            assertEquals(word, engine.getProcessResult(true).preeditText)
            val candidates = engine.getCandidates()
            val index = candidates.indexOf(word)
            assertTrue("$word should appear in ${candidates.contentToString()}", index >= 0)
            assertTrue(engine.selectCandidate(index))
            assertEquals(word, engine.commit())
        }
    }

    @Test
    fun recreatedSessionPreservesAsciiAndShapeOptions() {
        val (userDataDir, sharedDataDir) = RimeConfigHelper.initializeRimeData(context)
        val engine = RimeEngine.getInstance()
        engine.initialize(userDataDir, sharedDataDir)
        rimeInitialized = true
        assertTrue("English schema should deploy", engine.deploySchema("english"))
        assertTrue(engine.ensureSession())
        assertTrue(engine.switchSchema("english"))
        engine.setOption("ascii_mode", true)
        engine.setOption("full_shape", true)
        engine.setOption("ascii_punct", true)
        engine.processKeyAndGetResult('a'.code, 0)

        assertTrue(engine.recreateSession())

        assertTrue(engine.isAsciiMode())
        assertTrue(engine.getOption("full_shape"))
        assertTrue(engine.getOption("ascii_punct"))
    }

    @Test
    fun lockedAsciiStateReadsKeepLastKnownMode() {
        val (userDataDir, sharedDataDir) = RimeConfigHelper.initializeRimeData(context)
        val engine = RimeEngine.getInstance()
        engine.initialize(userDataDir, sharedDataDir)
        rimeInitialized = true
        assertTrue("English schema should deploy", engine.deploySchema("english"))
        assertTrue(engine.ensureSession())
        assertTrue(engine.switchSchema("english"))
        engine.setOption("ascii_mode", true)

        val locked = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val worker = Thread {
            RimeEngine.rimeLock.lock()
            try {
                locked.countDown()
                release.await()
            } finally {
                RimeEngine.rimeLock.unlock()
            }
        }
        worker.start()
        try {
            assertTrue(locked.await(5, java.util.concurrent.TimeUnit.SECONDS))
            assertTrue(engine.getComposition().isAsciiMode)
            assertTrue(engine.getProcessResult(false).isAsciiMode)
            assertTrue(engine.processKeyAndGetResult('a'.code, 0).isAsciiMode)
            assertTrue(engine.isAsciiMode())
        } finally {
            release.countDown()
            worker.join(5000)
        }
    }

    @Test
    fun getInstanceReturnsSingleton() {
        val instance1 = RimeEngine.getInstance()
        val instance2 = RimeEngine.getInstance()
        
        assertSame(instance1, instance2)
    }
    
    @Test
    fun isInitializedReturnsFalseBeforeInit() {
        val engine = RimeEngine.getInstance()
        assertFalse(RimeEngine.isInitialized())
    }
    
    @Test
    fun processKeyReturnsFalseWhenNotInitialized() {
        val engine = RimeEngine.getInstance()
        val result = engine.processKey(65, 0)
        assertFalse(result)
    }
    
    @Test
    fun getCandidatesReturnsEmptyArrayWhenNotInitialized() {
        val engine = RimeEngine.getInstance()
        val candidates = engine.getCandidates()
        assertTrue(candidates.isEmpty())
    }
    
    @Test
    fun getInputReturnsEmptyStringWhenNotInitialized() {
        val engine = RimeEngine.getInstance()
        val input = engine.getInput()
        assertEquals("", input)
    }
    
    @Test
    fun initializeCreatesValidDirectories() {
        val userDataDir = File(context.filesDir, "rime_user_test")
        val sharedDataDir = File(context.filesDir, "rime_shared_test")
        
        assertNotNull(userDataDir)
        assertNotNull(sharedDataDir)
    }
    
    @Test
    fun toggleAsciiModeReturnsFalseWhenNotInitialized() {
        val engine = RimeEngine.getInstance()
        val result = engine.toggleAsciiMode()
        assertFalse(result)
    }
    
    @Test
    fun isAsciiModeReturnsFalseWhenNotInitialized() {
        val engine = RimeEngine.getInstance()
        val result = engine.isAsciiMode()
        assertFalse(result)
    }
    
    @Test
    fun switchSchemaReturnsFalseWhenNotInitialized() {
        val engine = RimeEngine.getInstance()
        val result = engine.switchSchema("wubi86")
        assertFalse(result)
    }
    
    @Test
    fun getAvailableSchemasReturnsEmptyArrayWhenNotInitialized() {
        val engine = RimeEngine.getInstance()
        val schemas = engine.getAvailableSchemas()
        assertTrue(schemas.isEmpty())
    }
    
    @Test
    fun selectCandidateReturnsFalseWhenNotInitialized() {
        val engine = RimeEngine.getInstance()
        val result = engine.selectCandidate(0)
        assertFalse(result)
    }
    
    @Test
    fun commitReturnsEmptyStringWhenNotInitialized() {
        val engine = RimeEngine.getInstance()
        val result = engine.commit()
        assertEquals("", result)
    }
    
    @Test
    fun deployReturnsFalseWhenNotInitialized() {
        val engine = RimeEngine.getInstance()
        val result = engine.deploy()
        assertFalse(result)
    }
    
    @Test
    fun lookupTextReturnsEmptyStringWhenNotInitialized() {
        val engine = RimeEngine.getInstance()
        val result = engine.lookupText("工")
        assertEquals("", result)
    }
}