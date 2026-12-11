package com.andrewjsohn.malpan

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.Phrase
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.ui.MainViewModel
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class BackupTest {
    private fun vm(dir: File) = MainViewModel(
        ApplicationProvider.getApplicationContext<Application>(),
        Store(File(dir, "d.json"), Dispatchers.Unconfined), FakeVoice(), FakeMachine(), FakeInk(),
    )
    private fun dir() = File.createTempFile("malpan", "").also { it.delete(); it.mkdirs() }

    @Test fun backupRestoresHerPhrasesOnAFreshInstall() {
        val a = vm(dir())
        val mine = listOf(Phrase("석션 해 주세요", "Please suction me."), Phrase("물 주세요", "Water, please."))
        a.updateSettings { it.copy(quickPhrases = mine, groupBoxes = 5) }
        val file = a.backupText()

        val freshDir = dir()
        val b = vm(freshDir)
        val d = b.readBackup(file)
        assertNotNull(d)
        b.restoreBackup(d!!)
        assertEquals(mine, b.settings.quickPhrases)
        assertEquals(5, b.settings.groupBoxes)
        // Saved straight away: a reopened app has it too.
        Thread.sleep(50)
        assertEquals(mine, vm(freshDir).settings.quickPhrases)
    }

    @Test fun aWrongFileChangesNothing() {
        val a = vm(dir())
        val mine = listOf(Phrase("석션 해 주세요", "Please suction me."))
        a.updateSettings { it.copy(quickPhrases = mine) }
        for (bad in listOf("", "hello", "{}", "[1,2]", """{"name":"other app"}""", """{"settings":{"quickPhrases":"x"},"categories":[]}""")) {
            assertNull(bad, a.readBackup(bad))
        }
        assertEquals(mine, a.settings.quickPhrases)
    }
}
