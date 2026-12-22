package com.zai.apktranslator

import com.zai.apktranslator.core.Scripts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phan loai chu viet va quy tac khoang trang (dung boi Spacing/QaChecks/engine). */
class ScriptsTest {

    @Test
    fun script_classification_and_no_space_rules() {
        assertEquals(Scripts.S.HAN, Scripts.of('设'))
        assertEquals(Scripts.S.KANA, Scripts.of('あ'))
        assertEquals(Scripts.S.HANGUL, Scripts.of('가'))
        assertEquals(Scripts.S.THAI, Scripts.of('ก'))
        assertEquals(Scripts.S.DEVANAGARI, Scripts.of('स'))
        assertEquals(Scripts.S.CYRILLIC, Scripts.of('Я'))
        assertEquals(Scripts.S.ARABIC, Scripts.of('ع'))
        assertEquals(Scripts.S.GREEK, Scripts.of('Ω'))
        assertEquals(Scripts.S.OTHER, Scripts.of('a'))
        assertEquals(Scripts.S.OTHER, Scripts.of('ạ'))

        assertTrue(Scripts.isNoSpace('设'))
        assertTrue(Scripts.isNoSpace('あ'))
        assertTrue(Scripts.isNoSpace('ก'))
        assertFalse(Scripts.isNoSpace('a'))
        assertFalse(Scripts.isNoSpace(' '))
        assertFalse(Scripts.isNoSpace('가'))
    }
}
