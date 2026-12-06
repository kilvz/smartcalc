package com.smarcalc.not

import com.smarcalc.not.util.CalcEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalcEngineTest {
    private fun eval(s: String): Double = CalcEngine.evaluate(s) ?: Double.NaN

    @Test fun basics() {
        assertEquals(14.0, eval("2+3×4"), 1e-9)
        assertEquals(3.0, eval("9÷3"), 1e-9)
        assertEquals(20.0, eval("(2+3)×4"), 1e-9)
        assertEquals(50.0, eval("200×25%"), 1e-9)
    }

    @Test fun powersAndFactorial() {
        assertEquals(512.0, eval("2^3^2"), 1e-6)
        assertEquals(120.0, eval("5!"), 1e-9)
        assertEquals(9.0, eval("3²"), 1e-9)
        assertEquals(27.0, eval("3³"), 1e-9)
    }

    @Test fun functions() {
        assertEquals(0.5, eval("sin(30)"), 1e-9)
        assertEquals(1.0, eval("cos(0)"), 1e-9)
        assertEquals(3.0, eval("√9"), 1e-9)
        assertEquals(0.30103, eval("log(2)"), 1e-5)
        assertEquals(1.0, eval("ln(e)"), 1e-9)
        assertEquals(5.0, eval("abs(-5)"), 1e-9)
    }

    @Test fun constantsAndImplicit() {
        assertEquals(6.283185307179586, eval("2π"), 1e-9)
        assertEquals(14.0, eval("2(3+4)"), 1e-9)
        assertEquals(Math.E, eval("e"), 1e-12)
    }

    @Test fun errors() {
        assertEquals("Error", CalcEngine.format(Double.POSITIVE_INFINITY))
        assertTrue(CalcEngine.evaluate("1÷0") == null)
        assertTrue(CalcEngine.evaluate("sin(") == null)
    }
}
