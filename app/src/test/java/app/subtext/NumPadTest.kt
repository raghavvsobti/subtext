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

    @org.junit.Test fun copiedTextFitsTheBox() {
        val p = NumPad.Type.PLAIN; val d = NumPad.Type.DECIMAL; val ph = NumPad.Type.PHONE; val dt = NumPad.Type.DATE
        assertEquals("482913", NumPad.fit(p, " 482913 "))
        assertEquals("482913", NumPad.fit(p, "482 913"))
        assertEquals("482913", NumPad.fit(p, "Your OTP is 482913. Do not share it."))
        assertEquals("1234567890123456", NumPad.fit(p, "1234 5678 9012 3456"))
        assertEquals("12500", NumPad.fit(p, "12,500"))
        assertNull(NumPad.fit(p, "1250.50"))
        assertNull(NumPad.fit(p, "-50"))
        assertNull(NumPad.fit(p, "see you at 8"))
        assertEquals("1250.50", NumPad.fit(d, "AED 1,250.50"))
        assertEquals("100000", NumPad.fit(d, "₹1,00,000"))
        assertEquals("-3.5", NumPad.fit(d, "-3.5"))
        assertNull(NumPad.fit(d, "12,5"))
        assertEquals("+971501234567", NumPad.fit(ph, "+971 50 123 4567"))
        assertEquals("0501234567", NumPad.fit(ph, "Call me on 050-123-4567 please"))
        assertEquals("*121#", NumPad.fit(ph, "*121#"))
        assertNull(NumPad.fit(ph, "050 123 4567 or 052 765 4321"))
        assertNull(NumPad.fit(ph, "hello"))
        assertEquals("24/12/2026", NumPad.fit(dt, "24/12/2026"))
        assertNull(NumPad.fit(dt, "24 Dec"))
        for (t in NumPad.Type.entries) { assertNull(NumPad.fit(t, "")); assertNull(NumPad.fit(t, "hello there")) }
    }
}
