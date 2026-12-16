package com.shayan.contactcleaner

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ContentUris
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var root: LinearLayout
    private lateinit var summary: TextView
    private lateinit var details: TextView
    private lateinit var scanButton: Button
    private lateinit var deleteButton: Button

    data class AccountCount(val label: String, val count: Int)
    data class Snapshot(
        val contactIds: List<Long>,
        val accounts: List<AccountCount>,
        val callLogIds: List<Long>,
        val callLogReadable: Boolean
    )

    private val requiredPermissions = arrayOf(
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.WRITE_CONTACTS,
        Manifest.permission.READ_CALL_LOG,
        Manifest.permission.WRITE_CALL_LOG
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        requestMissingPermissions()
    }

    private fun buildUi() {
        val scroll = ScrollView(this)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 28)
            layoutParams = ViewGroup.LayoutParams(-1, -2)
        }
        scroll.addView(root)
        setContentView(scroll)

        val title = TextView(this).apply {
            text = "پاک‌سازی مخاطبین و سوابق تماس"
            textSize = 23f
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 22)
        }
        summary = TextView(this).apply {
            textSize = 18f
            setPadding(0, 12, 0, 12)
        }
        details = TextView(this).apply {
            textSize = 15f
            setPadding(0, 8, 0, 18)
        }
        val warning = TextView(this).apply {
            text = "هشدار: حذف مخاطبین و سوابق تماس برگشت‌پذیر نیست. دسترسی به سوابق تماس در اندروید محدود است و ممکن است دستگاه اجازه خواندن یا حذف آن را به این برنامه ندهد. مخاطبین و سوابقی که سیستم در اختیار برنامه نگذارد قابل حذف نیستند. نسخه‌های پشتیبان و اطلاعات همگام‌سازی‌شده خارج از کنترل این برنامه‌اند."
            textSize = 14f
            setPadding(0, 12, 0, 18)
        }
        scanButton = Button(this).apply {
            text = "بررسی دوباره"
            setOnClickListener { refresh() }
        }
        deleteButton = Button(this).apply {
            text = "حذف مخاطبین و سوابق تماس"
            isEnabled = false
            setOnClickListener { confirmDelete() }
        }

        root.addView(title)
        root.addView(summary)
        root.addView(details)
        root.addView(warning)
        root.addView(scanButton, matchWidth())
        root.addView(deleteButton, matchWidth())
    }

    private fun matchWidth() = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun requestMissingPermissions() {
        val missing = requiredPermissions.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), 41)
        } else {
            refresh()
        }
    }

    private fun refresh() {
        val snapshot = readSnapshot()
        val contactReadable = hasPermission(Manifest.permission.READ_CONTACTS)
        val contactWritable = hasPermission(Manifest.permission.WRITE_CONTACTS)
        val callLogWritable = hasPermission(Manifest.permission.WRITE_CALL_LOG)

        summary.text = buildString {
            append("رکوردهای مخاطب: ")
            append(if (contactReadable) snapshot.contactIds.size else "بدون مجوز خواندن")
            append("\nسوابق تماس: ")
            append(if (snapshot.callLogReadable) snapshot.callLogIds.size else "بدون دسترسی خواندن")
        }

        val lines = mutableListOf<String>()
        if (snapshot.accounts.isNotEmpty()) {
            lines += snapshot.accounts.map { "${it.label}: ${it.count}" }
        }
        if (!contactWritable) lines += "مجوز حذف مخاطبین داده نشده است."
        if (!snapshot.callLogReadable) lines += "برای شمارش سوابق تماس، مجوز خواندن سوابق تماس لازم است."
        if (snapshot.callLogReadable && !callLogWritable) lines += "مجوز حذف سوابق تماس داده نشده است."
        if (lines.isEmpty()) lines += "موردی برای نمایش وجود ندارد."
        lines += "توجه: تعداد مخاطبین بر اساس رکوردهای خام است؛ یک شخص ممکن است چند رکورد داشته باشد."
        details.text = lines.joinToString("\n")

        val canDeleteContacts = contactReadable && contactWritable && snapshot.contactIds.isNotEmpty()
        val canDeleteCallLogs = snapshot.callLogReadable && callLogWritable && snapshot.callLogIds.isNotEmpty()
        deleteButton.isEnabled = canDeleteContacts || canDeleteCallLogs
    }

    private fun hasPermission(permission: String): Boolean =
        checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun readSnapshot(): Snapshot {
        val counts = linkedMapOf<String, Int>()
        val contactIds = mutableListOf<Long>()

        if (hasPermission(Manifest.permission.READ_CONTACTS)) {
            val projection = arrayOf(
                ContactsContract.RawContacts._ID,
                ContactsContract.RawContacts.ACCOUNT_NAME,
                ContactsContract.RawContacts.ACCOUNT_TYPE,
                ContactsContract.RawContacts.DELETED
            )
            try {
                contentResolver.query(
                    ContactsContract.RawContacts.CONTENT_URI,
                    projection,
                    "${ContactsContract.RawContacts.DELETED}=0",
                    null,
                    null
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(ContactsContract.RawContacts._ID)
                    val nameCol = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_NAME)
                    val typeCol = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE)
                    while (cursor.moveToNext()) {
                        contactIds += cursor.getLong(idCol)
                        val accountName = if (cursor.isNull(nameCol)) "" else cursor.getString(nameCol)
                        val accountType = if (cursor.isNull(typeCol)) "" else cursor.getString(typeCol)
                        val label = when {
                            accountType.contains("google", true) -> "حساب Google (${accountName.ifBlank { "بدون نام" }})"
                            accountType.contains("sim", true) || accountType.contains("usim", true) -> "سیم‌کارت"
                            accountType.isBlank() -> "حافظه گوشی / محلی"
                            else -> "حساب دیگر: $accountType"
                        }
                        counts[label] = (counts[label] ?: 0) + 1
                    }
                }
            } catch (_: Exception) {
                // Keep the readable list empty if the system provider denies access.
            }
        }

        val callLogIds = mutableListOf<Long>()
        val callLogReadable = hasPermission(Manifest.permission.READ_CALL_LOG)
        if (callLogReadable) {
            try {
                contentResolver.query(
                    CallLog.Calls.CONTENT_URI,
                    arrayOf(CallLog.Calls._ID),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(CallLog.Calls._ID)
                    while (cursor.moveToNext()) callLogIds += cursor.getLong(idCol)
                }
            } catch (_: Exception) {
                return Snapshot(contactIds, counts.map { AccountCount(it.key, it.value) }, emptyList(), false)
            }
        }
        return Snapshot(contactIds, counts.map { AccountCount(it.key, it.value) }, callLogIds, callLogReadable)
    }

    private fun confirmDelete() {
        val snapshot = readSnapshot()
        val canDeleteContacts = hasPermission(Manifest.permission.WRITE_CONTACTS) &&
            hasPermission(Manifest.permission.READ_CONTACTS) && snapshot.contactIds.isNotEmpty()
        val canDeleteCallLogs = hasPermission(Manifest.permission.WRITE_CALL_LOG) &&
            snapshot.callLogReadable && snapshot.callLogIds.isNotEmpty()

        if (!canDeleteContacts && !canDeleteCallLogs) {
            refresh()
            return
        }

        val contactCount = if (canDeleteContacts) snapshot.contactIds.size else 0
        val callCount = if (canDeleteCallLogs) snapshot.callLogIds.size else 0
        AlertDialog.Builder(this)
            .setTitle("تأیید نهایی حذف")
            .setMessage(
                "این موارد حذف می‌شوند:\nمخاطبین: $contactCount\nسوابق تماس: $callCount\n\n" +
                    "این عملیات برگشت‌پذیر نیست و فقط مواردی را شامل می‌شود که اندروید اجازه دسترسی به آن‌ها را داده است. ادامه می‌دهی؟"
            )
            .setNegativeButton("انصراف", null)
            .setPositiveButton("حذف موارد انتخاب‌شده") { _, _ ->
                deleteSelected(snapshot, canDeleteContacts, canDeleteCallLogs)
            }
            .show()
    }

    private fun deleteSelected(snapshot: Snapshot, deleteContacts: Boolean, deleteCallLogs: Boolean) {
        var contactsDeleted = 0
        var contactsFailed = 0
        var callsDeleted = 0
        var callsFailed = 0

        if (deleteContacts) {
            snapshot.contactIds.forEach { id ->
                try {
                    val uri = ContentUris.withAppendedId(ContactsContract.RawContacts.CONTENT_URI, id)
                    if (contentResolver.delete(uri, null, null) > 0) contactsDeleted++ else contactsFailed++
                } catch (_: Exception) {
                    contactsFailed++
                }
            }
        }

        if (deleteCallLogs) {
            snapshot.callLogIds.forEach { id ->
                try {
                    val uri = ContentUris.withAppendedId(CallLog.Calls.CONTENT_URI, id)
                    if (contentResolver.delete(uri, null, null) > 0) callsDeleted++ else callsFailed++
                } catch (_: Exception) {
                    callsFailed++
                }
            }
        }

        Toast.makeText(
            this,
            "مخاطبین: حذف $contactsDeleted، ناموفق $contactsFailed | تماس‌ها: حذف $callsDeleted، ناموفق $callsFailed",
            Toast.LENGTH_LONG
        ).show()
        refresh()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 41) refresh()
    }
}
