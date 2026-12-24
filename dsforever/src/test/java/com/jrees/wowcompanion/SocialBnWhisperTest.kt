package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The Social room's Whisper on a Battle.net friend (issue 754): to the friend by their key (Social.lua's `bk`), never an ordinary whisper
 * to the character they play; a character friend, and a friend from an add-on without the key, as before.
 */
class SocialBnWhisperTest {
    private fun rows(vararg bn: JSONObject): List<SocialModel.Row> {
        val m = SocialModel()
        m.apply(JSONObject().put("type", "social").put("k", "friends").put("v", "so18").put("s", JSONObject()
            .put("bn", JSONArray().apply { bn.forEach { put(it) } })
            .put("list", JSONArray().put(JSONObject().put("n", "Thrall").put("on", true)))), 0L)
        return m.rows(SocialModel.Tab.FRIENDS)
    }

    private fun friend() = JSONObject().put("tag", "Pal").put("on", true).put("char", "Thrall").put("realm", "Area52")

    @Test fun whisperGoesToTheFriendNotTheCharacter() {
        val (bn, char) = rows(friend().put("bk", "77"))
        assertEquals("Thrall~bn:77", bn.tell)
        assertTrue(ChatNames.canWhisper(bn.tell!!))
        assertEquals("bn:77", ChatNames.forCommand(bn.tell!!))
        assertEquals("the invite still names the character", "Thrall-Area52", bn.actName)
        assertEquals("a character friend: an ordinary whisper", "Thrall", char.tell)
        assertEquals("Thrall", ChatNames.forCommand(char.tell!!))
    }

    @Test fun withoutAKeyOrACharacterAsBefore() {
        assertEquals("Thrall-Area52", rows(friend())[0].tell)
        assertNull(rows(JSONObject().put("tag", "Pal").put("on", true))[0].tell)
    }

    @Test fun theRoomAsksForIt() {
        val src = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
            .map { File(it) }.first { it.isDirectory }
        val v = File(src, "SocialView.kt").readText()
        assertTrue(v.contains("if (act == Act.WHISPER) { r.tell?.let { if (canWhisper(it)) onWhisper(it) }; return }"))
    }
}
