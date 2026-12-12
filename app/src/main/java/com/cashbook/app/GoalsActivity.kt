package com.cashbook.app

import android.app.Activity
import android.app.AlertDialog
import android.content.DialogInterface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class GoalsActivity : Activity() {

    private lateinit var store: Store
    private lateinit var summary: TextView
    private lateinit var list: ListView
    private var goals: List<Goal> = emptyList()
    private val monthFmt = SimpleDateFormat("MMMM yyyy", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_goals)
        store = Store(this)
        summary = findViewById(R.id.goalSummary)
        list = findViewById(R.id.goalList)
        list.adapter = GoalAdapter()
        list.setOnItemClickListener { _, _, position, _ -> showGoalOptions(goals[position]) }
        findViewById<View>(R.id.goalBack).setOnClickListener { finish() }
        findViewById<View>(R.id.goalAdd).setOnClickListener { showAddGoalDialog() }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        goals = store.goals()
        if (goals.isEmpty()) {
            summary.text = getString(R.string.goal_empty)
        } else {
            val currency = getString(R.string.currency)
            summary.text = getString(
                R.string.goal_summary,
                Ledger.money(goals.sumOf { it.savedCents }),
                Ledger.money(goals.sumOf { it.targetCents }),
                currency,
            )
        }
        (list.adapter as BaseAdapter).notifyDataSetChanged()
    }

    private fun planText(goal: Goal): String {
        val remaining = goal.targetCents - goal.savedCents
        if (remaining <= 0) return getString(R.string.goal_done)
        val months = Ledger.goalMonthsNeeded(remaining, goal.perMonthCents)
        if (months < 0) return ""
        // shortcut: cap at 50 years so absurd plans still show a sane month name
        val capped = months.coerceAtMost(600L)
        val whenDate = Calendar.getInstance().apply { add(Calendar.MONTH, capped.toInt()) }
        return getString(R.string.goal_months, capped, monthFmt.format(whenDate.time))
    }

    private inner class GoalAdapter : BaseAdapter() {
        override fun getCount() = goals.size
        override fun getItem(position: Int) = goals[position]
        override fun getItemId(position: Int) = goals[position].id

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: LayoutInflater.from(this@GoalsActivity)
                .inflate(R.layout.row_goal, parent, false)
            val goal = goals[position]
            val currency = getString(R.string.currency)
            view.findViewById<TextView>(R.id.goalName).text = goal.name
            view.findViewById<TextView>(R.id.goalAmount).text =
                Ledger.money(goal.savedCents) + " / " + Ledger.money(goal.targetCents) + " " + currency
            view.findViewById<TextView>(R.id.goalPerMonth).text =
                getString(R.string.goal_per_month, Ledger.money(goal.perMonthCents), currency)
            view.findViewById<TextView>(R.id.goalPlan).text = planText(goal)
            view.findViewById<ProgressBar>(R.id.goalProgress).progress =
                if (goal.targetCents <= 0) 0
                else (goal.savedCents * 100 / goal.targetCents).coerceIn(0L, 100L).toInt()
            return view
        }
    }

    private fun showGoalOptions(goal: Goal) {
        AlertDialog.Builder(this)
            .setTitle(goal.name)
            .setItems(arrayOf(getString(R.string.goal_deposit), getString(R.string.goal_remove))) { _, which ->
                if (which == 0) showGoalDepositDialog(goal)
                else {
                    store.removeGoal(goal.id)
                    refresh()
                }
            }
            .show()
    }

    private fun showGoalDepositDialog(goal: Goal) {
        val view = layoutInflater.inflate(R.layout.dialog_budget, null)
        val input = view.findViewById<EditText>(R.id.budgetEdit)
        input.setHint(R.string.amount_hint)
        val dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.goal_deposit_title, goal.name))
            .setView(view)
            .setPositiveButton(R.string.action_save, null)
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val cents = Parser.parseCents(input.text.toString())
                if (cents == null || cents <= 0) {
                    Toast.makeText(this, R.string.invalid_amount, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                store.addGoalSaved(goal.id, cents)
                dialog.dismiss()
                refresh()
            }
        }
        dialog.show()
    }

    private fun showAddGoalDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_goal, null)
        val nameEdit = view.findViewById<EditText>(R.id.goalNameEdit)
        val amountEdit = view.findViewById<EditText>(R.id.goalAmountEdit)
        val perMonthEdit = view.findViewById<EditText>(R.id.goalPerMonthEdit)
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.goal_add_title)
            .setView(view)
            .setPositiveButton(R.string.action_save, null)
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val name = nameEdit.text.toString().trim()
                val target = Parser.parseCents(amountEdit.text.toString())
                val perMonth = Parser.parseCents(perMonthEdit.text.toString())
                if (name.isEmpty() || target == null || target <= 0 || perMonth == null || perMonth <= 0) {
                    Toast.makeText(this, R.string.invalid_amount, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                store.addGoal(Goal(store.nextGoalId(), name, target, 0L, perMonth))
                dialog.dismiss()
                refresh()
            }
        }
        dialog.show()
    }
}
