package com.jrees.wowcompanion

import com.winlator.contents.ContentProfile
import com.winlator.contents.ContentsManager
import com.winlator.core.WineInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import com.winlator.xenvironment.ImageFs
import java.io.File

/**
 * The opt-in Proton and DXVK (LabWine, LabDxvk) lie where the launcher's own lookup finds them. Test 1705 unpacked the Proton into a folder
 * without the "proton-" the lookup adds, so every start with it ended in "Container creation failed" (the user, 2026-12-28)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LabFoldersTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Test fun theLaunchersLookupFindsTheNewProton() {
        val dir = File(ImageFs.getSharedProtonDir(app), LabWine.FOLDER).apply { mkdirs() }
        // the profile.json of proton-11.0-3-arm64ec.wcp as it ships
        File(dir, "profile.json").writeText("""{"type":"Proton","versionName":"11.0-3-arm64ec","versionCode":1,"description":"d","files":[],
            "wine":{"binPath":"bin","libPath":"lib","prefixPack":"prefixPack.txz"}}""")
        File(dir, "bin").mkdirs(); File(dir, "lib").mkdirs(); File(dir, "prefixPack.txz").writeText("x")
        val m = ContentsManager(app).apply { syncContents() }
        val p = m.getProfileByEntryName(LabWine.WINE_VERSION)
        assertNotNull(p)
        assertEquals(dir.canonicalPath, ContentsManager.getInstallDir(app, p).canonicalPath)
        assertEquals("where the container's starter pack is looked for", dir.canonicalPath,
            File(WineInfo.fromIdentifier(app, m, LabWine.WINE_VERSION).path).canonicalPath)
    }

    @Test fun andTheNewDxvk() {
        val dir = File(ContentsManager.getContentTypeDir(app, ContentProfile.ContentType.CONTENT_TYPE_DXVK), LabDxvk.VERSION).apply { mkdirs() }
        File(dir, "profile.json").writeText("""{"type":"DXVK","versionName":"${LabDxvk.VERSION}","versionCode":1,"description":"d",
            "files":[{"source":"system32/dxgi.dll","target":"${'$'}{system32}/dxgi.dll"},{"source":"system32/d3d11.dll","target":"${'$'}{system32}/d3d11.dll"}]}""")
        val p = ContentsManager(app).apply { syncContents() }.getProfileByEntryName("dxvk-${LabDxvk.VERSION}-1")
        assertNotNull(p)
        assertEquals(dir.canonicalPath, ContentsManager.getInstallDir(app, p).canonicalPath)
    }
}
