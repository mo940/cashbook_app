package com.cashbook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class LedgerTest {

    @Test
    fun moneyFormatsCentsWithThousands() {
        assertEquals("1,234.56", Ledger.money(123456L))
        assertEquals("0.00", Ledger.money(0L))
        assertEquals("3,000.00", Ledger.money(300000L))
    }

    @Test
    fun moneyFormatsNegativeAmounts() {
        assertEquals("-1.50", Ledger.money(-150L))
        assertEquals("-1,234.56", Ledger.money(-123456L))
        assertEquals("-0.05", Ledger.money(-5L))
    }

    @Test
    fun monthKeyUsesYearAndMonth() {
        val cal = Calendar.getInstance().apply { set(2026, Calendar.NOVEMBER, 15) }
        assertEquals("2026-11", Ledger.monthKey(cal))
    }

    @Test
    fun monthRangeCoversWholeMonth() {
        val cal = Calendar.getInstance().apply { set(2026, Calendar.NOVEMBER, 15, 12, 0, 0) }
        val mid = cal.timeInMillis
        assertTrue(mid >= Ledger.monthStart(cal))
        assertTrue(mid <= Ledger.monthEnd(cal))
        val dec = (cal.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
        assertTrue(Ledger.monthStart(dec) > Ledger.monthEnd(cal))
    }

    @Test
    fun displayLabelPrefersOverrideThenMerchantThenParsed() {
        val key = Ledger.smsKey("CIB", 1L, "body")
        assertEquals("Transfer", Ledger.displayLabel("Transfer", key, emptyMap(), emptyMap()))
        assertEquals("Boushra", Ledger.displayLabel("Transfer", key, mapOf(key to "Boushra"), emptyMap()))
        assertEquals("Amazon", Ledger.displayLabel("AMAZON RETAIL", key, emptyMap(), mapOf("AMAZON RETAIL" to "Amazon")))
        assertEquals("Amazon Retail", Ledger.displayLabel("Amazon Retail", key, emptyMap(), emptyMap()))
    }

    @Test
    fun keysSeparateSmsAndManual() {
        assertEquals("m|7", Ledger.manualKey(7L))
        assertTrue(Ledger.smsKey("CIB", 5L, "x").startsWith("s|CIB|5|"))
    }

    private fun txn(millis: Long, cents: Long, spent: Boolean, balance: Long? = null) =
        Txn(millis, cents, spent, "X", "CIB", "raw", balance = balance)

    @Test
    fun balanceFromUsesBankFigure() {
        val txns = listOf(txn(300, 100, true, balance = 415216), txn(200, 50, false))
        assertEquals(415216L, Ledger.balanceFrom(txns, 0L, 0L))
    }

    @Test
    fun manualBaseAddsLaterMovementsOnly() {
        val txns = listOf(txn(300, 10000, true), txn(200, 5000, false), txn(100, 999999, true))
        assertEquals(95000L, Ledger.balanceFrom(txns, 100000L, 150L))
    }

    @Test
    fun newerBankMessageBeatsManualBase() {
        val txns = listOf(txn(300, 10000, true, balance = 50000))
        assertEquals(50000L, Ledger.balanceFrom(txns, 100000L, 200L))
    }

    @Test
    fun noFigureAndNoBaseMeansNoBalance() {
        assertNull(Ledger.balanceFrom(listOf(txn(100, 100, true)), 0L, 0L))
    }

    @Test
    fun goalMonthsNeededCeilsAndNeedsPlan() {
        assertEquals(-1L, Ledger.goalMonthsNeeded(1000, 0))
        assertEquals(0L, Ledger.goalMonthsNeeded(0, 50000))
        assertEquals(2L, Ledger.goalMonthsNeeded(100000, 50000))
        assertEquals(3L, Ledger.goalMonthsNeeded(100001, 50000))
    }
}
