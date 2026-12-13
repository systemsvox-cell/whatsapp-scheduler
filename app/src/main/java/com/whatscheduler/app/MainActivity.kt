package com.whatscheduler.app

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.LayoutInflater
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.whatscheduler.app.databinding.ActivityMainBinding
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var adapter: AppointmentAdapter
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }

    private val openDoc = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importFromUri(uri)
    }

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        AlarmReceiver.createChannel(this)
        requestNotifPermission()

        val lead = prefs.getInt("default_lead", 30)
        binding.etDefaultLead.setText(lead.toString())

        adapter = AppointmentAdapter(
            onEdit = { showEditDialog(it) },
            onDelete = { confirmDelete(it) },
            onToggle = { toggle(it) }
        )
        binding.rvAppointments.layoutManager = LinearLayoutManager(this)
        binding.rvAppointments.adapter = adapter

        binding.btnImport.setOnClickListener {
            saveDefaultLead()
            openDoc.launch(arrayOf("text/plain", "text/*", "application/octet-stream"))
        }
        binding.btnAdd.setOnClickListener {
            saveDefaultLead()
            showEditDialog(null)
        }
        binding.btnWeekly.setOnClickListener {
            saveDefaultLead()
            startActivity(Intent(this, ScheduleActivity::class.java))
        }

        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        saveDefaultLead()
        refresh()
        AlarmScheduler.rescheduleAll(this)
    }

    private fun requestNotifPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun saveDefaultLead() {
        val v = binding.etDefaultLead.text.toString().toIntOrNull() ?: 30
        prefs.edit().putInt("default_lead", v).apply()
        ImportCache.defaultLeadMinutes = v
    }

    private fun defaultLead(): Int = binding.etDefaultLead.text.toString().toIntOrNull() ?: 30

    private fun refresh() {
        val list = AppointmentStore.loadAll(this).sortedBy { it.dateTimeMillis }
        adapter.submit(list)
        binding.tvEmpty.visibility = if (list.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
    }

    private fun handleIncomingIntent(intent: Intent) {
        if (intent.action == Intent.ACTION_SEND) {
            val type = intent.type ?: ""
            if (type.startsWith("text/") || type == "application/octet-stream") {
                // Try stream first (WhatsApp export shares as file stream)
                val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (streamUri != null) {
                    importFromUri(streamUri)
                    return
                }
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                if (!text.isNullOrBlank()) {
                    // Sometimes WhatsApp shares the text content directly
                    openImportWithText(text)
                }
            }
        }
    }

    private fun importFromUri(uri: Uri) {
        try {
            val text = contentResolver.openInputStream(uri)?.use { ins ->
                BufferedReader(InputStreamReader(ins)).readText()
            } ?: ""
            if (text.isBlank()) {
                Toast.makeText(this, "الملف فارغ أو لا يمكن قراءته", Toast.LENGTH_LONG).show()
                return
            }
            openImportWithText(text)
        } catch (e: Exception) {
            Toast.makeText(this, "خطأ في قراءة الملف: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun openImportWithText(text: String) {
        saveDefaultLead()
        ImportCache.chatText = text
        ImportCache.defaultLeadMinutes = defaultLead()
        startActivity(Intent(this, ImportActivity::class.java))
    }

    private fun showEditDialog(existing: Appointment?) {
        val appt = existing?.copy() ?: Appointment(
            dateTimeMillis = System.currentTimeMillis() + 60 * 60 * 1000,
            leadMinutes = defaultLead()
        )

        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        fun label(t: String) = TextView(this).apply { text = t; setPadding(0, 16, 0, 4) }
        fun field(hint: String, value: String, inputType: Int = android.text.InputType.TYPE_CLASS_TEXT): EditText {
            return EditText(this).apply {
                this.hint = hint
                setText(value)
                this.inputType = inputType
            }
        }

        val etTitle = field("مثال: مكالمة / اجتماع / متابعة", appt.title)
        val etContact = field("الرقم أو الاسم", appt.contact)
        val etNotes = field("ملاحظات", appt.notes)
        val etLead = field("30", appt.leadMinutes.toString(), android.text.InputType.TYPE_CLASS_NUMBER)
        val cbRepeat = CheckBox(this).apply { text = "تكرار أسبوعي"; isChecked = appt.repeatWeekly }
        val cbEnabled = CheckBox(this).apply { text = "التنبيه مفعّل"; isChecked = appt.enabled }

        val cal = Calendar.getInstance().apply { timeInMillis = appt.dateTimeMillis }
        val tvDate = TextView(this).apply {
            textSize = 16f
            setPadding(0, 8, 0, 8)
            text = formatDateTime(cal.timeInMillis)
        }

        val btnPickDate = Button(this).apply { text = "اختيار التاريخ" }
        val btnPickTime = Button(this).apply { text = "اختيار الوقت" }

        btnPickDate.setOnClickListener {
            DatePickerDialog(this, { _, y, m, d ->
                cal.set(Calendar.YEAR, y); cal.set(Calendar.MONTH, m); cal.set(Calendar.DAY_OF_MONTH, d)
                appt.dateTimeMillis = cal.timeInMillis
                tvDate.text = formatDateTime(cal.timeInMillis)
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }
        btnPickTime.setOnClickListener {
            TimePickerDialog(this, { _, h, min ->
                cal.set(Calendar.HOUR_OF_DAY, h); cal.set(Calendar.MINUTE, min); cal.set(Calendar.SECOND, 0)
                appt.dateTimeMillis = cal.timeInMillis
                tvDate.text = formatDateTime(cal.timeInMillis)
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), false).show()
        }

        layout.addView(label("عنوان الموعد"))
        layout.addView(etTitle)
        layout.addView(label("الرقم / الاسم (من واتساب)"))
        layout.addView(etContact)
        layout.addView(label("التاريخ والوقت"))
        layout.addView(tvDate)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(btnPickDate, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(btnPickTime, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        layout.addView(row)
        layout.addView(label("تنبيه قبل الموعد (بالدقائق)"))
        layout.addView(etLead)
        layout.addView(label("ملاحظات"))
        layout.addView(etNotes)
        layout.addView(cbRepeat)
        layout.addView(cbEnabled)
        scroll.addView(layout)

        AlertDialog.Builder(this)
            .setTitle(if (existing == null) "إضافة موعد" else "تعديل الموعد")
            .setView(scroll)
            .setPositiveButton("حفظ") { _, _ ->
                appt.title = etTitle.text.toString().trim().ifBlank { "موعد" }
                appt.contact = etContact.text.toString().trim()
                appt.notes = etNotes.text.toString().trim()
                appt.leadMinutes = etLead.text.toString().toIntOrNull() ?: defaultLead()
                appt.repeatWeekly = cbRepeat.isChecked
                appt.enabled = cbEnabled.isChecked
                appt.dateTimeMillis = cal.timeInMillis
                if (existing == null) AppointmentStore.add(this, appt) else AppointmentStore.update(this, appt)
                if (appt.enabled) AlarmScheduler.schedule(this, appt) else AlarmScheduler.cancel(this, appt.id)
                refresh()
                Toast.makeText(this, "تم الحفظ", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun confirmDelete(appt: Appointment) {
        AlertDialog.Builder(this)
            .setTitle("حذف الموعد")
            .setMessage("هل تريد حذف \"${appt.title}\"؟")
            .setPositiveButton("حذف") { _, _ ->
                AlarmScheduler.cancel(this, appt.id)
                AppointmentStore.delete(this, appt.id)
                refresh()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun toggle(appt: Appointment) {
        val updated = appt.copy(enabled = !appt.enabled)
        AppointmentStore.update(this, updated)
        if (updated.enabled) AlarmScheduler.schedule(this, updated) else AlarmScheduler.cancel(this, updated.id)
        refresh()
    }

    companion object {
        fun formatDateTime(millis: Long): String {
            return SimpleDateFormat("EEEE dd/MM/yyyy hh:mm a", Locale.getDefault()).format(Date(millis))
        }
    }
}
