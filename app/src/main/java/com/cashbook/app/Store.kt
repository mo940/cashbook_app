package com.cashbook.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class ManualTxn(
    val id: Long,
    val millis: Long,
    val cents: Long,
    val spent: Boolean,
    val label: String,
)

data class Goal(
    val id: Long,
    val name: String,
    val targetCents: Long,
    val savedCents: Long,
    val perMonthCents: Long,
)

/**
 * Small private store for everything the app adds on top of the SMS inbox:
 * label overrides, merchant memory, hidden rows, manual entries and per-month budgets.
 */
class Store(context: Context) {

    private val prefs = context.getSharedPreferences("cashbook", Context.MODE_PRIVATE)

    fun budgetCents(monthKey: String): Long = prefs.getLong("budget_$monthKey", 0L)

    fun balanceOverride(source: String): Long = prefs.getLong("balance_$source", 0L)

    fun balanceOverrideTime(source: String): Long = prefs.getLong("balance_ts_$source", 0L)

    fun setBalanceOverride(source: String, cents: Long) {
        if (cents <= 0L) {
            prefs.edit().remove("balance_$source").remove("balance_ts_$source").apply()
        } else {
            prefs.edit()
                .putLong("balance_$source", cents)
                .putLong("balance_ts_$source", System.currentTimeMillis())
                .apply()
        }
    }

    fun suggestedBudgetCents(monthKey: String): Long {
        val own = budgetCents(monthKey)
        return if (own > 0) own else prefs.getLong(KEY_LAST_BUDGET, 0L)
    }

    fun setBudget(monthKey: String, cents: Long) {
        if (cents <= 0) {
            prefs.edit().remove("budget_$monthKey").apply()
        } else {
            prefs.edit().putLong("budget_$monthKey", cents).putLong(KEY_LAST_BUDGET, cents).apply()
        }
    }

    fun labelOverrides(): Map<String, String> = readMap(KEY_LABELS)

    fun putOverride(key: String, label: String) {
        writeMap(KEY_LABELS, labelOverrides().toMutableMap().apply { put(key, label) })
    }

    fun merchantLabels(): Map<String, String> = readMap(KEY_MERCHANTS)

    fun putMerchantLabel(rawLabel: String, label: String) {
        writeMap(
            KEY_MERCHANTS,
            merchantLabels().toMutableMap().apply { put(rawLabel.uppercase(Locale.ROOT), label) }
        )
    }

    fun hidden(): Set<String> {
        val out = HashSet<String>()
        val array = JSONArray(prefs.getString(KEY_HIDDEN, "[]") ?: "[]")
        for (i in 0 until array.length()) out.add(array.getString(i))
        return out
    }

    fun hide(key: String) {
        val set = hidden().toMutableSet().apply { add(key) }
        val array = JSONArray()
        set.forEach { array.put(it) }
        prefs.edit().putString(KEY_HIDDEN, array.toString()).apply()
    }

    fun manual(): List<ManualTxn> {
        val out = ArrayList<ManualTxn>()
        val array = JSONArray(prefs.getString(KEY_MANUAL, "[]") ?: "[]")
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            out.add(
                ManualTxn(
                    id = item.getLong("id"),
                    millis = item.getLong("millis"),
                    cents = item.getLong("cents"),
                    spent = item.getBoolean("spent"),
                    label = item.getString("label"),
                )
            )
        }
        return out
    }

    fun addManual(txn: ManualTxn) {
        val array = JSONArray()
        manual().forEach { array.put(toJson(it)) }
        array.put(toJson(txn))
        prefs.edit().putString(KEY_MANUAL, array.toString()).apply()
    }

    fun updateManualLabel(id: Long, label: String) {
        val array = JSONArray()
        manual().forEach { array.put(toJson(if (it.id == id) it.copy(label = label) else it)) }
        prefs.edit().putString(KEY_MANUAL, array.toString()).apply()
    }

    fun removeManual(id: Long) {
        val array = JSONArray()
        manual().forEach { if (it.id != id) array.put(toJson(it)) }
        prefs.edit().putString(KEY_MANUAL, array.toString()).apply()
    }

    fun nextManualId(): Long = (manual().maxOfOrNull { it.id } ?: 0L) + 1

    fun goals(): List<Goal> {
        val out = ArrayList<Goal>()
        val array = JSONArray(prefs.getString(KEY_GOALS, "[]") ?: "[]")
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            out.add(
                Goal(
                    id = item.getLong("id"),
                    name = item.getString("name"),
                    targetCents = item.getLong("target"),
                    savedCents = item.getLong("saved"),
                    perMonthCents = item.getLong("perMonth"),
                )
            )
        }
        return out
    }

    fun addGoal(goal: Goal) = writeGoals(goals() + goal)

    fun addGoalSaved(id: Long, cents: Long) =
        writeGoals(goals().map { if (it.id == id) it.copy(savedCents = it.savedCents + cents) else it })

    fun removeGoal(id: Long) = writeGoals(goals().filter { it.id != id })

    fun nextGoalId(): Long = (goals().maxOfOrNull { it.id } ?: 0L) + 1

    private fun writeGoals(goals: List<Goal>) {
        val array = JSONArray()
        goals.forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("target", it.targetCents)
                    .put("saved", it.savedCents)
                    .put("perMonth", it.perMonthCents)
            )
        }
        prefs.edit().putString(KEY_GOALS, array.toString()).apply()
    }

    fun alerted(monthKey: String): Int = prefs.getInt("alert_$monthKey", 0)

    fun setAlerted(monthKey: String, level: Int) {
        if (level > alerted(monthKey)) prefs.edit().putInt("alert_$monthKey", level).apply()
    }

    private fun toJson(txn: ManualTxn): JSONObject = JSONObject()
        .put("id", txn.id)
        .put("millis", txn.millis)
        .put("cents", txn.cents)
        .put("spent", txn.spent)
        .put("label", txn.label)

    private fun readMap(key: String): Map<String, String> {
        val out = HashMap<String, String>()
        val obj = JSONObject(prefs.getString(key, "{}") ?: "{}")
        for (name in obj.keys()) out[name] = obj.getString(name)
        return out
    }

    private fun writeMap(key: String, map: Map<String, String>) {
        val obj = JSONObject()
        map.forEach { (name, value) -> obj.put(name, value) }
        prefs.edit().putString(key, obj.toString()).apply()
    }

    private companion object {
        const val KEY_LAST_BUDGET = "last_budget"
        const val KEY_LABELS = "labels"
        const val KEY_MERCHANTS = "merchants"
        const val KEY_HIDDEN = "hidden"
        const val KEY_MANUAL = "manual"
        const val KEY_GOALS = "goals"
    }
}