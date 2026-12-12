package com.cashbook.app

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import kotlin.math.max
import java.util.Calendar

/**
 * Budget alert. When a new bank SMS arrives, recompute this month's spending
 * from the same ledger the screen uses and post at 80% and 100% of the limit.
 */
class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (context.checkSelfPermission(Manifest.permission.READ_SMS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val now = Calendar.getInstance()
        val store = Store(context)
        val monthKey = Ledger.monthKey(now)
        val budget = store.budgetCents(monthKey)
        if (budget <= 0) return

        val start = Ledger.monthStart(now)
        val end = Ledger.monthEnd(now)
        val ledger = Ledger.load(context).txns
        var spent = ledger.filter { it.spent && it.millis in start..end }.sumOf { it.cents }
        // The triggering SMS may not be in the inbox yet; count it from the intent too.
        for (msg in Telephony.Sms.Intents.getMessagesFromIntent(intent)) {
            val source = Parser.sourceOf(msg.originatingAddress ?: "") ?: continue
            val txn = Parser.parse(System.currentTimeMillis(), msg.messageBody ?: "", source) ?: continue
            if (!txn.spent) continue
            val inInbox = ledger.any { it.source == source && it.raw == msg.messageBody && it.cents == txn.cents }
            if (!inInbox) spent += txn.cents
        }

        val percent = (max(spent, 0L) * 100 / budget).toInt()
        val alerted = store.alerted(monthKey)
        val leftText = Ledger.money(budget - spent)
        val budgetText = Ledger.money(budget)

        when {
            percent >= 100 && alerted < 100 -> {
                val posted = Notifier.post(
                    context,
                    context.getString(R.string.alert_100_title),
                    context.getString(R.string.alert_100_text, leftText, budgetText)
                )
                if (posted) store.setAlerted(monthKey, 100)
            }
            percent >= 80 && alerted < 80 -> {
                val posted = Notifier.post(
                    context,
                    context.getString(R.string.alert_80_title),
                    context.getString(R.string.alert_80_text, leftText, budgetText)
                )
                if (posted) store.setAlerted(monthKey, 80)
            }
        }
    }
}