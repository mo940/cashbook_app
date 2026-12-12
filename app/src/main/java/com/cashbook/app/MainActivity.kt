package com.cashbook.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.KeyguardManager
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ListView
import android.widget.RadioGroup
import android.widget.SimpleAdapter
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var balanceCib: TextView
    private lateinit var balanceCibDate: TextView
    private lateinit var balanceVf: TextView
    private lateinit var balanceVfDate: TextView
    private lateinit var spentTile: TextView
    private lateinit var receivedTile: TextView
    private lateinit var budgetTile: TextView
    private lateinit var tileBudget: View
    private lateinit var statsDivider: View
    private lateinit var list: ListView
    private lateinit var monthLabel: TextView
    private lateinit var search: EditText

    private lateinit var store: Store
    private var scan = Ledger.Scan(emptyList(), 0, 0, 0)
    private val month = Calendar.getInstance()
    private val dateFmt = SimpleDateFormat("dd/MM/yyyy", Locale.US)
    private val monthFmt = SimpleDateFormat("MMMM yyyy", Locale.getDefault())

    private var needsUnlock = true
    private var authInFlight = false
    private var contentLoaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        store = Store(this)

        status = findViewById(R.id.status)
        balanceCib = findViewById(R.id.balanceCib)
        balanceCibDate = findViewById(R.id.balanceCibDate)
        balanceVf = findViewById(R.id.balanceVf)
        balanceVfDate = findViewById(R.id.balanceVfDate)
        balanceCib.setOnClickListener { showBalanceEditDialog("CIB") }
        balanceVf.setOnClickListener { showBalanceEditDialog("Vodafone Cash") }
        spentTile = findViewById(R.id.spentTile)
        receivedTile = findViewById(R.id.receivedTile)
        budgetTile = findViewById(R.id.budgetTile)
        tileBudget = findViewById(R.id.tileBudget)
        statsDivider = findViewById(R.id.statsDivider)
        list = findViewById(R.id.list)
        monthLabel = findViewById(R.id.monthLabel)
        search = findViewById(R.id.search)

        normalizeMonth()

        val prev = findViewById<View>(R.id.prev)
        val next = findViewById<View>(R.id.next)
        prev.setOnClickListener {
            month.add(Calendar.MONTH, -1)
            normalizeMonth()
            refresh()
        }
        next.setOnClickListener {
            month.add(Calendar.MONTH, 1)
            normalizeMonth()
            refresh()
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = render()
            override fun afterTextChanged(s: Editable?) = Unit
        })
        findViewById<View>(R.id.add).setOnClickListener { showAddDialog() }
    }

    override fun onResume() {
        super.onResume()
        if (needsUnlock && !authInFlight) {
            val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            if (keyguard.isDeviceSecure) {
                val intent = keyguard.createConfirmDeviceCredentialIntent(
                    getString(R.string.unlock_title),
                    getString(R.string.unlock_prompt)
                )
                if (intent != null) {
                    authInFlight = true
                    @Suppress("DEPRECATION")
                    startActivityForResult(intent, REQ_UNLOCK)
                    return
                }
            }
            needsUnlock = false
        }
        if (!needsUnlock && !authInFlight && !contentLoaded) proceed()
    }

    override fun onStop() {
        super.onStop()
        needsUnlock = true
        contentLoaded = false
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_UNLOCK) {
            authInFlight = false
            if (resultCode == RESULT_OK) {
                needsUnlock = false
                proceed()
            } else {
                finish()
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.menu_budget) {
            showBudgetDialog()
            return true
        }
        if (item.itemId == R.id.menu_goals) {
            showGoalsDialog()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun proceed() {
        if (contentLoaded &&
            checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
        ) {
            refresh()
            return
        }
        val permissions = ArrayList<String>()
        if (checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.READ_SMS)
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (permissions.isNotEmpty()) {
            contentLoaded = true
            requestPermissions(permissions.toTypedArray(), REQ_PERMS)
            return
        }
        contentLoaded = true
        refresh()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_PERMS) return
        if (checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
            refresh()
        } else {
            status.text = getString(R.string.need_permission) + "\n" + getString(R.string.only_bank_senders)
        }
    }

    private fun normalizeMonth() {
        month.set(Calendar.DAY_OF_MONTH, 1)
        month.set(Calendar.HOUR_OF_DAY, 0)
        month.set(Calendar.MINUTE, 0)
        month.set(Calendar.SECOND, 0)
        month.set(Calendar.MILLISECOND, 0)
        val now = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (month.after(now)) month.timeInMillis = now.timeInMillis
    }

    private fun refresh() {
        scan = Ledger.load(this)
        render()
    }

    private fun render() {
        val monthName = monthFmt.format(Date(month.timeInMillis))
        monthLabel.text = monthName

        val start = Ledger.monthStart(month)
        val end = Ledger.monthEnd(month)
        val monthTxns = scan.txns.filter { it.millis in start..end }
        val spentTxns = monthTxns.filter { it.spent }
        val spent = spentTxns.sumOf { it.cents }
        val received = monthTxns.filter { !it.spent }.sumOf { it.cents }
        val currency = getString(R.string.currency)
        val monthKey = Ledger.monthKey(month)
        val budget = store.budgetCents(monthKey)
        checkBudgetAlert(spent, budget, monthKey)

        renderBalance(balanceCib, balanceCibDate, "CIB")
        renderBalance(balanceVf, balanceVfDate, "Vodafone Cash")

        spentTile.text = Ledger.money(spent) + " " + currency
        receivedTile.text = Ledger.money(received) + " " + currency
        if (budget > 0) {
            tileBudget.visibility = View.VISIBLE
            statsDivider.visibility = View.VISIBLE
            val diff = budget - spent
            budgetTile.text = Ledger.money(diff) + " " + currency
        } else {
            tileBudget.visibility = View.GONE
            statsDivider.visibility = View.GONE
        }

        val scanText = getString(R.string.scan_status, scan.scanned, scan.matched, scan.unknown)
        status.text = if (scan.txns.isEmpty()) {
            getString(R.string.none_yet) + " · " + scanText
        } else {
            getString(R.string.txn_count, spentTxns.size) + " · " + scanText
        }

        val query = search.text.toString().trim().lowercase(Locale.ROOT)
        val visible = monthTxns.filter { txn ->
            if (query.isEmpty()) return@filter true
            val haystack = txn.label + " " + txn.source + " " + Ledger.money(txn.cents) + " " +
                dateFmt.format(Date(txn.millis)) + " " + txn.raw
            haystack.lowercase(Locale.ROOT).contains(query)
        }
        val rows = visible.map {
            mapOf(
                "label" to it.label,
                "amount" to "${if (it.spent) "-" else "+"}${Ledger.money(it.cents)} $currency",
                "source" to it.source,
                "date" to dateFmt.format(Date(it.millis))
            ) to it
        }
        list.adapter = SimpleAdapter(
            this,
            rows.map { it.first },
            R.layout.row_txn,
            arrayOf("label", "amount", "source", "date"),
            intArrayOf(R.id.label, R.id.amount, R.id.source, R.id.date)
        )
        list.setOnItemClickListener { _, _, position, _ -> showEditDialog(rows[position].second) }
    }

    private fun showAddDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_add_txn, null)
        val amount = view.findViewById<EditText>(R.id.amountEdit)
        val labelEdit = view.findViewById<EditText>(R.id.labelEdit)
        val kind = view.findViewById<RadioGroup>(R.id.kindGroup)
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.add_title)
            .setView(view)
            .setPositiveButton(R.string.action_save, null)
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val cents = amount.text.toString().let { Parser.parseCents(it) }
                if (cents == null || cents <= 0) {
                    Toast.makeText(this, R.string.invalid_amount, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val label = labelEdit.text.toString().trim()
                    .ifEmpty { getString(R.string.source_manual) }
                val spent = kind.checkedRadioButtonId != R.id.kindReceived
                store.addManual(
                    ManualTxn(
                        id = store.nextManualId(),
                        millis = System.currentTimeMillis(),
                        cents = cents,
                        spent = spent,
                        label = label,
                    )
                )
                dialog.dismiss()
                refresh()
            }
        }
        dialog.show()
    }

    private fun showEditDialog(txn: Txn) {
        val view = layoutInflater.inflate(R.layout.dialog_edit_txn, null)
        val labelEdit = view.findViewById<EditText>(R.id.labelEdit)
        val hideBox = view.findViewById<CheckBox>(R.id.hideBox)
        val rawText = view.findViewById<TextView>(R.id.rawText)

        labelEdit.setText(txn.label)
        if (txn.manual) {
            rawText.visibility = View.GONE
            hideBox.visibility = View.GONE
        } else {
            rawText.text = txn.raw
        }

        val builder = AlertDialog.Builder(this)
            .setTitle(R.string.edit_title)
            .setView(view)
            .setPositiveButton(R.string.action_save, null)
            .setNegativeButton(R.string.action_cancel, null)
        if (txn.manual) {
            builder.setNeutralButton(R.string.action_delete) { _, _ ->
                store.removeManual(txn.key.substringAfter("m|").toLong())
                refresh()
            }
        }
        val dialog = builder.create()
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val label = labelEdit.text.toString().trim()
                if (label.isNotEmpty()) {
                    if (txn.manual) {
                        store.updateManualLabel(txn.key.substringAfter("m|").toLong(), label)
                    } else if (Ledger.isGeneric(txn.parsedLabel)) {
                        store.putOverride(txn.key, label)
                    } else {
                        store.putMerchantLabel(txn.parsedLabel, label)
                    }
                }
                if (!txn.manual && hideBox.isChecked) store.hide(txn.key)
                dialog.dismiss()
                refresh()
            }
        }
        dialog.show()
    }

    private fun renderBalance(view: TextView, dateView: TextView, source: String) {
        val srcTxns = scan.txns.filter { it.source == source }
        val override = store.balanceOverride(source)
        val overrideAt = store.balanceOverrideTime(source)
        val cents = Ledger.balanceFrom(srcTxns, override, overrideAt)
        if (cents == null) {
            view.visibility = View.GONE
            dateView.visibility = View.GONE
            return
        }
        view.visibility = View.VISIBLE
        dateView.visibility = View.VISIBLE
        view.text = getString(R.string.account_balance_line, source, Ledger.money(cents), getString(R.string.currency))
        val bank = srcTxns.firstOrNull { it.balance != null }
        val bankWins = override <= 0 || (bank != null && bank.millis > overrideAt)
        dateView.text = if (bankWins) getString(R.string.balance_date, dateFmt.format(Date(bank!!.millis)))
        else getString(R.string.edited_balance, dateFmt.format(Date(overrideAt)))
    }

    private fun showBalanceEditDialog(source: String) {
        val view = layoutInflater.inflate(R.layout.dialog_budget, null)
        val input = view.findViewById<EditText>(R.id.budgetEdit)
        input.setHint(R.string.balance_edit_hint)
        val current = Ledger.balanceFrom(
            scan.txns.filter { it.source == source },
            store.balanceOverride(source),
            store.balanceOverrideTime(source),
        ) ?: 0L
        if (current != 0L) input.setText(Ledger.money(current).replace(",", ""))
        val dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.balance_edit_title, source))
            .setView(view)
            .setPositiveButton(R.string.action_save, null)
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val text = input.text.toString().trim()
                val cents = if (text.isEmpty()) 0L else Parser.parseCents(text)
                if (cents == null || (text.isNotEmpty() && cents <= 0)) {
                    Toast.makeText(this, R.string.invalid_amount, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                store.setBalanceOverride(source, cents)
                dialog.dismiss()
                refresh()
            }
        }
        dialog.show()
    }

    private fun checkBudgetAlert(spent: Long, budget: Long, monthKey: String) {
        if (budget <= 0) return
        val percent = ((kotlin.math.max(spent, 0L) * 100) / budget).toInt()
        val alerted = store.alerted(monthKey)
        val leftText = Ledger.money(budget - spent)
        val budgetText = Ledger.money(budget)
        when {
            percent >= 100 && alerted < 100 -> {
                if (Notifier.post(this, getString(R.string.alert_100_title),
                        getString(R.string.alert_100_text, leftText, budgetText)))
                    store.setAlerted(monthKey, 100)
            }
            percent >= 80 && alerted < 80 -> {
                if (Notifier.post(this, getString(R.string.alert_80_title),
                        getString(R.string.alert_80_text, leftText, budgetText)))
                    store.setAlerted(monthKey, 80)
            }
        }
    }

    private fun showBudgetDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_budget, null)
        val input = view.findViewById<EditText>(R.id.budgetEdit)
        val monthKey = Ledger.monthKey(month)
        val monthName = monthFmt.format(Date(month.timeInMillis))
        val suggested = store.suggestedBudgetCents(monthKey)
        if (suggested > 0) input.setText(Ledger.money(suggested).replace(",", ""))

        val dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.budget_title, monthName))
            .setView(view)
            .setPositiveButton(R.string.action_save, null)
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val text = input.text.toString().trim()
                if (text.isEmpty()) {
                    store.setBudget(monthKey, 0)
                    dialog.dismiss()
                    refresh()
                    return@setOnClickListener
                }
                val cents = Parser.parseCents(text)
                if (cents == null || cents <= 0) {
                    Toast.makeText(this, R.string.invalid_amount, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                store.setBudget(monthKey, cents)
                dialog.dismiss()
                refresh()
            }
        }
        dialog.show()
    }

    private fun showGoalsDialog() {
        val goals = store.goals()
        val items = goals.map { goalLine(it) } + getString(R.string.goal_add)
        AlertDialog.Builder(this)
            .setTitle(R.string.goals_title)
            .setItems(items.toTypedArray()) { _, which ->
                if (which == goals.size) showAddGoalDialog()
                else showGoalOptions(goals[which])
            }
            .setNegativeButton(R.string.action_close, null)
            .show()
    }

    private fun goalLine(goal: Goal): String {
        val currency = getString(R.string.currency)
        val base = goal.name + " · " + getString(
            R.string.goal_progress,
            Ledger.money(goal.savedCents), Ledger.money(goal.targetCents), currency
        )
        val remaining = goal.targetCents - goal.savedCents
        if (remaining <= 0) return base + " · " + getString(R.string.goal_done)
        val months = Ledger.goalMonthsNeeded(remaining, goal.perMonthCents)
        if (months < 0) return base
        // shortcut: cap at 50 years so absurd plans still show a sane month name
        val whenDate = Calendar.getInstance().apply { add(Calendar.MONTH, months.coerceAtMost(600L).toInt()) }
        return base + " · " + getString(
            R.string.goal_months, months.coerceAtMost(600L), monthFmt.format(whenDate.time)
        )
    }

    private fun showGoalOptions(goal: Goal) {
        AlertDialog.Builder(this)
            .setTitle(goalLine(goal))
            .setItems(arrayOf(getString(R.string.goal_deposit), getString(R.string.goal_remove))) { _, which ->
                if (which == 0) showGoalDepositDialog(goal)
                else {
                    store.removeGoal(goal.id)
                    showGoalsDialog()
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
                showGoalsDialog()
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
                showGoalsDialog()
            }
        }
        dialog.show()
    }

    private companion object {
        const val REQ_UNLOCK = 42
        const val REQ_PERMS = 7
    }
}