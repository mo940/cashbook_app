package com.cashbook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParserTest {

    private fun parse(body: String, source: String = "CIB") = Parser.parse(0L, body, source)

    @Test
    fun cibPurchaseUsesTransactionAmountNotBalance() {
        val t = parse(
            "CIB: Purchase of EGP 250.00 on card ending 1234 at CARREFOUR on 30/11/2026. Available balance EGP 12,345.67"
        )!!
        assertEquals(25000L, t.cents)
        assertTrue(t.spent)
        assertEquals("CARREFOUR", t.label)
        assertEquals("CIB", t.source)
    }

    @Test
    fun cibCreditIsIncome() {
        val t = parse("CIB: Credit of EGP 500.00 to account 1234 - salary")!!
        assertEquals(50000L, t.cents)
        assertEquals(false, t.spent)
    }

    @Test
    fun vodafoneTransferOutIsSpend() {
        val t = parse(
            "تم تحويل مبلغ 100 جنيه إلى 01012345678. رصيدك الحالي 300 جنيه",
            source = "Vodafone Cash"
        )!!
        assertEquals(10000L, t.cents)
        assertTrue(t.spent)
        assertEquals("Transfer", t.label)
        assertEquals("Vodafone Cash", t.source)
    }

    @Test
    fun vodafoneReceivedIsIncome() {
        val t = parse(
            "تم استلام 50 جنيه من 01098765432. رصيدك الحالي 350 جنيه",
            source = "Vodafone Cash"
        )!!
        assertEquals(5000L, t.cents)
        assertEquals(false, t.spent)
    }

    @Test
    fun transferIntoMyAccountIsIncomeNotSpend() {
        val en = parse("CIB: EGP 3,000.00 has been transferred to your account ending 4001 from BOUSHRA. Available balance EGP 8,000.00")!!
        assertEquals(false, en.spent)
        assertEquals(300000L, en.cents)
        val ar = parse("تم تحويل مبلغ ٣٠٠٠ جنيه إلى حسابك من بوشرة", source = "CIB")!!
        assertEquals(false, ar.spent)
        assertEquals(300000L, ar.cents)
    }

    @Test
    fun hiddenAccountMessagesAreSkipped() {
        assertNull(parse("CIB: Purchase of EGP 250.00 from account 1053 at CARREFOUR"))
        assertNull(parse("تم إيداع 200 جنيه في حساب 1053", source = "CIB"))
        assertNull(parse("CIB: Credit of EGP 1,000.00 to your a/c 005201053 - refund"))
        assertNull(parse("CIB: Your credit card 1053 was charged EGP 154,216.00 at ALIBABA CLOUD on 01/12/2026"))
        val t = parse("CIB: Credit of EGP 500.00 to account 4001 - salary")!!
        assertEquals(50000L, t.cents)
        val own = parse("CIB: Your credit card 4001 was charged EGP 500.00 at AMAZON")!!
        assertTrue(own.spent)
        assertEquals(50000L, own.cents)
    }

    @Test
    fun sendersAreRecognized() {
        assertEquals("Vodafone Cash", Parser.sourceOf("VF-CASH"))
        assertEquals("Vodafone Cash", Parser.sourceOf("VFCASH"))
        assertEquals("CIB", Parser.sourceOf("CIB"))
        assertNull(Parser.sourceOf("VODAFONE"))
        assertNull(Parser.sourceOf("VODAFONE CASH"))
        assertNull(Parser.sourceOf("VFS-GLOBAL"))
        assertNull(Parser.sourceOf("01012345678"))
    }

    // samples below mirror real CIB / VF-Cash wording with names and numbers masked

    @Test
    fun cibDebitCardPurchaseArabic() {
        val t = parse(
            "تم خصم مبلغ  EGP 215.00 من بطاقة الخصم المباشر المنتهية بـ **8493 عند Amazon Retail في 30/11/26 07:28 ، الرصيد المتاح 4152.16 EGP"
        )!!
        assertTrue(t.spent)
        assertEquals(21500L, t.cents)
        assertEquals("Amazon Retail", t.label)
        assertEquals(415216L, t.balance)
    }

    @Test
    fun cibInstantTransferInIsIncome() {
        val t = parse(
            "يرجى العلم انه تم تنفيذ تحويل لحظي بمبلغ 3000.00 جم إلى حسابك المنتهي بـ ********4001 من منى أحمد برقم مرجعي abc123 بتاريخ 01-12-2026 11:57"
        )!!
        assertEquals(false, t.spent)
        assertEquals(300000L, t.cents)
        assertEquals("Transfer", t.label)
    }

    @Test
    fun cibInstantTransferOutIsSpend() {
        val t = parse(
            "يرجى العلم انه تم تنفيذ تحويل لحظي بمبلغ 25000.00 جم من حسابك المنتهي بـ ********4001 برقم مرجعي b2a0557a بتاريخ 13-09-2026 20:12"
        )!!
        assertTrue(t.spent)
        assertEquals(2500000L, t.cents)
    }

    @Test
    fun cibCreditCard1053WordingIsHidden() {
        assertNull(parse("تم سداد مبلغ 2998.10 جم فى بطاقتكم الائتمانية المنتهية بـ 1053 بتاريخ 25-11-26"))
        assertNull(parse("Your credit card #1053 was charged for USD .52 at ALIBABA CLOUD on 01/12/26 at 02:48."))
        assertNull(parse("عميل CIB العزيز، استفيد بـ 1% كاش باك وخصم 50% على المصاريف بحد أدنى 100,000 جم"))
    }

    @Test
    fun vfWalletArabicMessages() {
        val income = parse("تم استلام مبلغ 1000 جنيه من رقم 01000000000 المسجل بإسم منى احمد على رقم محفظتك 01000000001.", source = "Vodafone Cash")!!
        assertEquals(false, income.spent)
        assertEquals(100000L, income.cents)
        val withdrawal = parse(
            "تم سحب 2000.00 جنية من محفظة فودافون كاش. رصيد حسابك الحالي 889.35 جنيه. تاريخ العملية 20:52 26-11-19 رقم العملية; 025968233517.",
            source = "Vodafone Cash"
        )!!
        assertTrue(withdrawal.spent)
        assertEquals(200000L, withdrawal.cents)
        assertEquals(88935L, withdrawal.balance)
    }

    @Test
    fun vfWalletEnglishMessages() {
        val transferOut = parse(
            "1300 L.E were successfully transferred to 01000000000 the transfer fee is 1 LE, your current Vodafone Cash balance is 1179.35 L.E.",
            source = "Vodafone Cash"
        )!!
        assertTrue(transferOut.spent)
        assertEquals(130000L, transferOut.cents)
        assertEquals(117935L, transferOut.balance)
        val recharge = parse(
            "75.6 L.E was successfully recharged to your mobile balance; your current Vodafone Cash balance is 2031.35 LE",
            source = "Vodafone Cash"
        )!!
        assertTrue(recharge.spent)
        assertEquals(7560L, recharge.cents)
        val balanceOnly = parse(
            "Your current Vodafone Cash balance is 2480.35 LE  Trx date: 31-10-26 12:07 Trx ID 025275290465.",
            source = "Vodafone Cash"
        )
        assertNull(balanceOnly)
    }

    @Test
    fun availableBalanceIsCaptured() {
        val cib = parse("CIB: Purchase of EGP 250.00 at CARREFOUR. Available balance EGP 12,345.67")!!
        assertEquals(1234567L, cib.balance)
        val voda = parse("تم تحويل مبلغ 100 جنيه إلى 01012345678. رصيدك الحالي 300 جنيه", source = "Vodafone Cash")!!
        assertEquals(30000L, voda.balance)
        val stmt = parse("CIB: Your statement balance EGP 900.00 is due. Payment of EGP 900.00 received")!!
        assertNull(stmt.balance)
    }

    @Test
    fun arabicIndicDigitsAreNormalized() {
        val t = parse(
            "تم تحويل ١٠٠ جنيه إلى 01012345678",
            source = "Vodafone Cash"
        )!!
        assertEquals(10000L, t.cents)
        assertTrue(t.spent)
    }

    @Test
    fun balanceOnlyMessageIsIgnored() {
        assertNull(parse("رصيدك الحالي 300 جنيه", source = "Vodafone Cash"))
    }

    @Test
    fun messageWithoutAmountIsIgnored() {
        assertNull(parse("CIB: your monthly statement is ready"))
    }

    @Test
    fun singleDecimalAmountIsParsed() {
        val t = parse("CIB: Purchase of EGP 1,250.5 at SHOP")!!
        assertEquals(125050L, t.cents)
        assertTrue(t.spent)
        assertEquals("SHOP", t.label)
    }

    @Test
    fun statementAndBalancePhrasesAreNotTheTransactionAmount() {
        // statement balance is a bill, not a movement — "Purchase" holds the real amount
        val en = parse("CIB: Your statement balance EGP 900.00 is due. Purchase of EGP 250.00 at SHOP")!!
        assertEquals(25000L, en.cents)
        assertTrue(en.spent)
        // Arabic: رصيد before the balance — the تحويل (transfer) amount is the real transaction
        val ar = parse("رصيد الحساب ٥٠٠ جنيه. تم تحويل ٣٥٠ جنيه إلى 01012345678", source = "Vodafone Cash")!!
        assertEquals(35000L, ar.cents)
        assertTrue(ar.spent)
        assertEquals("Transfer", ar.label)
    }

    @Test
    fun typedAmountsAreConvertedToCents() {
        assertEquals(125050L, Parser.parseCents("1,250.5"))
        assertEquals(125050L, Parser.parseCents("1,250.50"))
        assertEquals(25000L, Parser.parseCents("250"))
        assertEquals(50L, Parser.parseCents(".5"))
        assertNull(Parser.parseCents("abc"))
        assertNull(Parser.parseCents("1.234"))
        assertEquals(12300L, Parser.parseCents("١٢٣"))
        assertEquals(-500L, Parser.parseCents("-5"))
        assertEquals(-125050L, Parser.parseCents("-1,250.50"))
    }

    @Test
    fun cibOtpMessagesAreSkipped() {
        // CIB OTP: "الرقم السري المتغير" (OTP code) for an online purchase — not a real transaction
        val otp1 = parse("الرقم السري المتغير الخاص بعملية الشراء الالكترونية من Talabat لبطاقة رقم 8493 بمبلغ EGP 684.98 و سينتهي صلاحيته خلال 10 دقائق. يرجي عدم مشاركة هذا الرقم مع أي شخص لأي سبب. OTP: 640042")
        assertNull(otp1)

        val otp2 = parse("الرقم السري المتغير الخاص بعملية الشراء الالكترونية من Amazon Mar لبطاقة رقم 8493 بمبلغ EGP 525.00 و سينتهي صلاحيته خلال 10 دقائق. يرجي عدم مشاركة هذا الرقم مع أي شخص لأي سبب. OTP: 540977")
        assertNull(otp2)

        // foreign currency OTP
        val otp3 = parse("1053 بمبلغ USD 1.00 و سينتهي صلاحيته خلال 10 دقائق. يرجي عدم مشاركة هذا الرقم مع أي شخص لأي سبب. OTP: 919323")
        assertNull(otp3)
    }

    @Test
    fun vfCashAtmPinIsSkipped() {
        // VF-Cash ATM PIN message with "الرقم السري المتغير" — OTP, not a real transaction
        val otp = parse(
            "برجاء عدم مشاركة الرقم السري المتغير مع أي شخص. الرقم السري لماكينة الـATM هو 451476 ، والحد الأقصي للسحب هو 1000.0 جنيه؛ يرجي العلم أن الرقم السري صالح للاستخدام لمرة واحدة فقط",
            source = "Vodafone Cash"
        )
        assertNull(otp)
    }

    @Test
    fun cibOtpSenderIsNotRecognized() {
        // "CIB OTP" sender should not return a source
        assertNull(Parser.sourceOf("CIB OTP"))
    }
}