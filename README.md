# Cashbook — CIB + Vodafone Cash spending from SMS

Reads the phone's SMS inbox, keeps messages from CIB and Vodafone Cash senders, and
shows spending per month as cards. No internet permission: messages stay on the phone.

## Build and install

```sh
./build.sh
```

Needs the local toolchain at `~/.local/opt` (JDK 17, Android SDK, Gradle 8.9) and the
phone connected by USB with **USB debugging** on (Settings → About phone → Software
information → tap **Build number** 7× → Developer options → USB debugging → Allow on
the popup). First open: allow SMS, then notifications. The screen asks for the phone's
own lock every time it opens (only if the phone has a PIN/pattern/fingerprint).

## Features

- Month arrows `‹ November 2026 ›`; each month has its own total, cards and budget.
- Search box filters the shown month by shop, amount, date or source.
- Bottom bar switches **Transactions · Goals · Budget**.
- Budget per month: Budget tab → Set budget, saved for that month only; the `Budget left`
  tile shows what remains (negative when over); SMS arriving at 80% and at 100%
  posts one notification each.
- Tap a card to change "what it was for"; the text is remembered for every message
  from the same shop. Generic rows (Transfer, ATM) change only that row. Wrong rows
  can be hidden.
- Goals tab: add a saving dream (name, target amount, what you save per month);
  each row shows progress, how many months are left and around when you get there
  (e.g. `New phone · 5,000 / 60,000 EGP · about 19 months · around July 2028`).
  Tap a goal to log money saved or delete it.
- `+` adds a manual entry (spent or received, dated today); manual rows can be edited
  or deleted.
- Two account balances (CIB / Vodafone Cash), each independent: newest bank figure
  from that account's messages wins; otherwise a manual base (tap the figure to
  set it) plus every movement of that account that arrived after the base.
  Movements read from messages add on receive and subtract on spend, per account.
- English and Arabic labels via `values/` and `values-ar/`; dark mode follows the phone.

Edits, manual entries, goals and budgets live in a private prefs file; clearing app data
erases them. SMS texts stay in the inbox and are re-read on every load, but only the
last 5 months are scanned — older messages never reach the list.

## Permissions

| Permission | Why |
|---|---|
| `READ_SMS` | read CIB / Vodafone Cash messages |
| `RECEIVE_SMS` | budget alert when a new bank SMS arrives |
| `POST_NOTIFICATIONS` | show the 80% / 100% alerts (Android 13+) |

No `INTERNET` permission.

## Files

| File | Role |
|---|---|
| `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties` | build setup |
| `app/build.gradle.kts` | app id, SDK levels, JUnit test dependency |
| `app/src/main/AndroidManifest.xml` | permissions, SMS receiver, one screen |
| `res/layout/activity_main.xml` | month row, search, summary card, list, `+` |
| `res/layout/row_txn.xml` | transaction card |
| `res/layout/dialog_{add_txn,edit_txn,budget}.xml` | dialogs |
| `res/drawable/{card_bg,fab_bg}.xml` | rounded card, round `+` button |
| `res/menu/main_menu.xml` | Budget item |
| `res/values{,-ar}/strings.xml` | English / Arabic texts |
| `res/values{,-night}/colors.xml`, `themes.xml` | palette, light + dark |
| `java/com/cashbook/app/MainActivity.kt` | screen, lock, dialogs, month/search |
| `java/com/cashbook/app/Ledger.kt` | inbox + edits merge, month helpers |
| `java/com/cashbook/app/Store.kt` | prefs: labels, hidden, manual, budgets |
| `java/com/cashbook/app/Parser.kt` | SMS parsing, typed amounts |
| `java/com/cashbook/app/SmsReceiver.kt`, `Notifier.kt` | budget alerts |
| `app/src/test/java/com/cashbook/app/ParserTest.kt` | parser tests incl. masked real SMS samples |
| `app/src/test/java/com/cashbook/app/LedgerTest.kt` | money format, month range, label merge |

## Parsing

1. Sender must contain `CIB`, or be `VF-CASH`/`VFCASH`; others (including plain
   `VODAFONE` marketing SMS) are skipped.
2. First amount in reading order counts (`EGP`/`LE`/`L.E`/`جنيه`/`جنية`/`ج.م`/`جم`
   before or after, `بمبلغ` before).
3. Income words beat spend words; messages with neither are "not recognised".
   Arabic `خصم` counts only as `خصم مبلغ` — loan/marketing ads say "خصم 50%".
4. Merchant = first `at X`/`عند X`; otherwise the type (`Transfer`, `Withdrawal`,
   `Purchase`, `Payment`, `Other`); `ATM` stays `ATM`.
5. Arabic-Indic digits are converted before matching.
6. CIB messages naming a hidden account (currently the one ending `1053`, see
   `Parser.HIDDEN_ACCOUNTS`) are skipped; the account ending `4001` is the one you want.
7. The usable balance after the transaction (`الرصيد المتاح`, `current ... balance`)
   is kept per row; the newest one is what the "In account" figure shows.

## Limits

- Numeric short-code senders are not matched until added to `Parser.sourceOf`.
- Two SMS per transaction (alert + confirmation) can count twice; add dedupe when samples show it.
- Deleting an SMS removes it from the app (no stored history).
- Alerts depend on `RECEIVE_SMS` + notification permission; a denied permission means no alert.
- Budget is per month; a month with no saved limit never alerts.
- Launcher icon is a custom amber card (adaptive icon on Android 8+, vector fallback on older).