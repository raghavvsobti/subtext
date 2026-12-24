package app.subtext

import android.text.InputType
import org.junit.Assert.*

class NumPadTest {
    @org.junit.Test fun picksThePad() {
        assertEquals(NumPad.Type.PLAIN, NumPad.typeFor(InputType.TYPE_CLASS_NUMBER))
        assertEquals(NumPad.Type.PLAIN, NumPad.typeFor(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertEquals(NumPad.Type.DECIMAL, NumPad.typeFor(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL))
        assertEquals(NumPad.Type.PHONE, NumPad.typeFor(InputType.TYPE_CLASS_PHONE))
        assertEquals(NumPad.Type.DATE, NumPad.typeFor(InputType.TYPE_CLASS_DATETIME))
        assertNull(NumPad.typeFor(InputType.TYPE_CLASS_TEXT))
        assertNull(NumPad.typeFor(InputType.TYPE_NULL))
    }

    @org.junit.Test fun everyPadHasAllDigitsAndNoLetters() {
        for (t in NumPad.Type.entries) {
            val keys = NumPad.layout(t).flatten()
            for (d in 0..9) assertEquals("$t $d", 1, keys.count { it == "$d" })
            assertTrue(keys.contains(NumPad.BACK) && keys.contains(NumPad.ENTER))
            assertTrue(keys.none { k -> k.any { it in 'a'..'z' || it in 'A'..'Z' } })
        }
    }
}
