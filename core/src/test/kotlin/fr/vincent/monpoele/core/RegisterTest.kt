package fr.vincent.monpoele.core

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class RegisterTest {
    @Test
    fun `calcule toutes les formules de ce poele`() {
        val expected = mapOf(
            "#" to 7.0, "#/2" to 3.5, "#*2" to 14.0, "(#/8)" to 0.875, "int(#/4) +1" to 2.0, "(#-1)*4" to 24.0,
            "#+30" to 37.0, "#-30" to -23.0, "-#+2*3" to -1.0,
        )
        expected.forEach { (formula, value) -> assertEquals(value, Formula.eval(formula, 7.0), formula) }
        assertThrows(StoveException::class.java) { Formula.eval("#^2", 7.0) }
        assertThrows(StoveException::class.java) { Formula.eval("(#", 7.0) }
    }

    @Test
    fun `lit et ecrit l'annee en decimal code binaire`() {
        val year = Register("year", 1, formula = "#+2000", inverse = "#-2000", bcd = true, min = 15.0, max = 50.0)
        assertEquals(2026.0, year.decode(0x26))
        assertEquals(0x26, year.encode(2026))
        assertNull(year.decode(0x2F))
    }
}
