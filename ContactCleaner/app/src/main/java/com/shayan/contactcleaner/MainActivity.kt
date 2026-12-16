package com.shayan.contactcleaner

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ContentUris
import android.content.ContentValues
import android.content.pm.PackageManager
import android.os.Bundle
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
    data class ContactSnapshot(val total: Int, val accounts: List<AccountCount>, val rawIds: List<Long>)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS), 41)
        } else refresh()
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
            text = "پاک‌سازی مخاطبین"
            textSize = 25f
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
            text = "هشدار: حذف مخاطبین ممکن است با همگام‌سازی به حساب‌های متصل منتقل شود. نسخه‌های پشتیبان و دستگاه‌های دیگر تحت کنترل این برنامه نیستند. مخاطبین سیم‌کارت فقط در صورت نمایش توسط ارائه‌دهنده مخاطبین اندروید قابل شناسایی هستند."
            textSize = 14f
            setPadding(0, 12, 0, 18)
        }
        scanButton = Button(this).apply {
            text = "بررسی دوباره مخاطبین"
            setOnClickListener { refresh() }
        }
        deleteButton = Button(this).apply {
            text = "حذف همه مخاطبین شناسایی‌شده"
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

    private fun refresh() {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            summary.text = "برای شمارش و حذف مخاطبین باید مجوز مخاطبین را از تنظیمات برنامه بدهید."
            details.text = ""
            deleteButton.isEnabled = false
            return
        }
        val snapshot = readSnapshot()
        summary.text = "تعداد رکوردهای مخاطب قابل‌دسترسی: ${snapshot.total}"
        details.text = if (snapshot.accounts.isEmpty()) "مخاطبی پیدا نشد." else
            snapshot.accounts.joinToString("\n") { "${it.label}: ${it.count}" } +
                "\n\nتوجه: هر مخاطب ممکن است چند رکورد داشته باشد؛ عدد بالا تعداد رکوردهای خام است."
        deleteButton.isEnabled = snapshot.rawIds.isNotEmpty()
    }

    private fun readSnapshot(): ContactSnapshot {
        val counts = linkedMapOf<String, Int>()
        val ids = mutableListOf<Long>()
        val projection = arrayOf(
            ContactsContract.RawContacts._ID,
            ContactsContract.RawContacts.ACCOUNT_NAME,
            ContactsContract.RawContacts.ACCOUNT_TYPE,
            ContactsContract.RawContacts.DELETED
        )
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
                ids += cursor.getLong(idCol)
                val accountName = if (cursor.isNull(nameCol)) "" else cursor.getString(nameCol)
                val accountType = if (cursor.isNull(typeCol)) "" else cursor.getString(typeCol)
                val label = when {
                    accountType.contains("google", true) -> "حساب Google (${accountName.ifBlank { "بدون نام" }})"
                    accountType.contains("sim", true) || accountType.contains("usim", true) -> "سیم‌کارت"
                    accountType.isBlank() -> "حافظه گوشی / محلی"
                    else -> "حساب دیگر: ${accountType}"
                }
                counts[label] = (counts[label] ?: 0) + 1
            }
        }
        return ContactSnapshot(ids.size, counts.map { AccountCount(it.key, it.value) }, ids)
    }

    private fun confirmDelete() {
        val snapshot = readSnapshot()
        if (snapshot.rawIds.isEmpty()) {
            refresh()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("تأیید نهایی حذف")
            .setMessage("تعداد ${snapshot.total} رکورد مخاطب از منابعی که اندروید در اختیار برنامه گذاشته حذف می‌شود. اگر همگام‌سازی حساب فعال باشد، حذف ممکن است به حساب ابری منتقل شود. این عملیات را تأیید می‌کنی؟")
            .setNegativeButton("انصراف", null)
            .setPositiveButton("حذف مخاطبین") { _, _ -> deleteAll(snapshot.rawIds) }
            .show()
    }

    private fun deleteAll(ids: List<Long>) {
        var deleted = 0
        var failed = 0
        ids.forEach { id ->
            try {
                val uri = ContentUris.withAppendedId(ContactsContract.RawContacts.CONTENT_URI, id)
                if (contentResolver.delete(uri, null, null) > 0) deleted++ else failed++
            } catch (_: Exception) {
                failed++
            }
        }
        Toast.makeText(this, "حذف‌شده: $deleted | ناموفق: $failed", Toast.LENGTH_LONG).show()
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 41 && grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            refresh()
        } else {
            summary.text = "بدون مجوز مخاطبین امکان بررسی وجود ندارد."
            deleteButton.isEnabled = false
        }
    }
}
