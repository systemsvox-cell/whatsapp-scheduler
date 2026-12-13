package com.whatscheduler.app

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.whatscheduler.app.databinding.ActivityImportBinding
import java.text.SimpleDateFormat
import java.util.*

class ImportActivity : AppCompatActivity() {

    private lateinit var binding: ActivityImportBinding
    private var allMessages: List<ChatMessage> = emptyList()
    private var suggestions: List<SuggestedAppointment> = emptyList()
    private var senders: List<String> = emptyList()
    private var selectedSenders: MutableSet<String> = mutableSetOf()
    private lateinit var adapter: MsgAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityImportBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val text = ImportCache.chatText
        if (text.isBlank()) {
            Toast.makeText(this, "لا يوجد شات مستورد", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        allMessages = ChatParser.parse(text)
        senders = ChatParser.uniqueSenders(allMessages)
        selectedSenders = senders.toMutableSet() // default: all
        binding.tvImportInfo.text = "تم العثور على ${allMessages.size} رسالة من ${senders.size} مرسل/رقم. اختر الأرقام ثم اضغط على رسالة لإنشاء موعد."

        adapter = MsgAdapter { suggestion -> showCreateDialog(suggestion) }
        binding.rvMessages.layoutManager = LinearLayoutManager(this)
        binding.rvMessages.adapter = adapter

        binding.btnPickSenders.setOnClickListener { showSenderPicker() }
        binding.btnAddDetected.setOnClickListener { addAllDetected() }

        applyFilter()
    }

    private fun showSenderPicker() {
        if (senders.isEmpty()) {
            Toast.makeText(this, "لم يتم التعرف على أسماء/أرقام في الملف", Toast.LENGTH_SHORT).show()
            return
        }
        val checked = senders.map { selectedSenders.contains(it) }.toBooleanArray()
        val items = senders.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("اختر الأرقام/الأسماء")
            .setMultiChoiceItems(items, checked) { _, which, isChecked ->
                if (isChecked) selectedSenders.add(items[which]) else selectedSenders.remove(items[which])
            }
            .setPositiveButton("تطبيق") { _, _ -> applyFilter() }
            .setNeutralButton("تحديد الكل") { _, _ ->
                selectedSenders.clear(); selectedSenders.addAll(senders); applyFilter()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun applyFilter() {
        val filtered = if (selectedSenders.isEmpty()) emptyList() else ChatParser.filterBySenders(allMessages, selectedSenders)
        suggestions = ChatParser.suggestAppointments(filtered)
        adapter.submit(suggestions)
        val label = if (selectedSenders.size == senders.size) "الكل" else "${selectedSenders.size} من ${senders.size}"
        binding.tvFilterStatus.text = "الفلتر: $label | الرسائل المعروضة: ${suggestions.size}"
    }

    private fun addAllDetected() {
        val detected = suggestions.filter { it.detectedMillis != null }
        if (detected.isEmpty()) {
            Toast.makeText(this, "لم يتم اكتشاف مواعيد تلقائيًا. اضغط على رسالة لإضافة موعد يدويًا.", Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("إضافة المواعيد المكتشفة")
            .setMessage("تم اكتشاف ${detected.size} رسالة تحتوي على وقت/تاريخ. هل تريد إنشاء موعد لكل واحدة؟ (يمكنك تعديلها لاحقًا)")
            .setPositiveButton("إضافة") { _, _ ->
                var count = 0
                for (s in detected) {
                    val appt = Appointment(
                        title = "موعد مع ${s.message.sender}".take(60),
                        contact = s.message.sender,
                        notes = s.message.message.take(200),
                        dateTimeMillis = s.detectedMillis!!,
                        leadMinutes = ImportCache.defaultLeadMinutes,
                        repeatWeekly = false,
                        enabled = true,
                        sourceMessage = s.message.message
                    )
                    AppointmentStore.add(this, appt)
                    AlarmScheduler.schedule(this, appt)
                    count++
                }
                Toast.makeText(this, "تمت إضافة $count موعد", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showCreateDialog(s: SuggestedAppointment) {
        val appt = Appointment(
            title = "موعد مع ${s.message.sender}".take(60),
            contact = s.message.sender,
            notes = s.message.message.take(300),
            dateTimeMillis = s.detectedMillis ?: (System.currentTimeMillis() + 3600_000),
            leadMinutes = ImportCache.defaultLeadMinutes,
            repeatWeekly = false,
            enabled = true,
            sourceMessage = s.message.message
        )

        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 24, 48, 8) }
        fun label(t: String) = TextView(this).apply { text = t; setPadding(0, 16, 0, 4) }
        fun field(hint: String, value: String, inputType: Int = android.text.InputType.TYPE_CLASS_TEXT) =
            EditText(this).apply { this.hint = hint; setText(value); this.inputType = inputType }

        val etTitle = field("العنوان", appt.title)
        val etContact = field("الرقم/الاسم", appt.contact)
        val etNotes = field("ملاحظات", appt.notes)
        val etLead = field("30", appt.leadMinutes.toString(), android.text.InputType.TYPE_CLASS_NUMBER)
        val cbRepeat = CheckBox(this).apply { text = "تكرار أسبوعي"; isChecked = appt.repeatWeekly }
        val cbEnabled = CheckBox(this).apply { text = "التنبيه مفعّل"; isChecked = appt.enabled }

        val cal = Calendar.getInstance().apply { timeInMillis = appt.dateTimeMillis }
        val tvDate = TextView(this).apply { textSize = 16f; setPadding(0, 8, 0, 8); text = MainActivity.formatDateTime(cal.timeInMillis) }
        val btnPickDate = Button(this).apply { text = "اختيار التاريخ" }
        val btnPickTime = Button(this).apply { text = "اختيار الوقت" }
        btnPickDate.setOnClickListener {
            DatePickerDialog(this, { _, y, m, d ->
                cal.set(Calendar.YEAR, y); cal.set(Calendar.MONTH, m); cal.set(Calendar.DAY_OF_MONTH, d)
                appt.dateTimeMillis = cal.timeInMillis; tvDate.text = MainActivity.formatDateTime(cal.timeInMillis)
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }
        btnPickTime.setOnClickListener {
            TimePickerDialog(this, { _, h, min ->
                cal.set(Calendar.HOUR_OF_DAY, h); cal.set(Calendar.MINUTE, min); cal.set(Calendar.SECOND, 0)
                appt.dateTimeMillis = cal.timeInMillis; tvDate.text = MainActivity.formatDateTime(cal.timeInMillis)
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), false).show()
        }

        layout.addView(label("عنوان الموعد")); layout.addView(etTitle)
        layout.addView(label("الرقم / الاسم")); layout.addView(etContact)
        layout.addView(label("التاريخ والوقت")); layout.addView(tvDate)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(btnPickDate, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(btnPickTime, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        layout.addView(row)
        layout.addView(label("تنبيه قبل الموعد (بالدقائق)")); layout.addView(etLead)
        layout.addView(label("ملاحظات")); layout.addView(etNotes)
        layout.addView(cbRepeat); layout.addView(cbEnabled)
        scroll.addView(layout)

        val note = if (s.detectedMillis != null) "\n\nتم اكتشاف وقت مقترح من الرسالة." else "\n\nلم يتم اكتشاف وقت تلقائيًا — اختر الوقت يدويًا."
        AlertDialog.Builder(this)
            .setTitle("إنشاء موعد")
            .setMessage("الرسالة: ${s.message.message.take(120)}$note")
            .setView(scroll)
            .setPositiveButton("حفظ الموعد") { _, _ ->
                appt.title = etTitle.text.toString().trim().ifBlank { "موعد" }
                appt.contact = etContact.text.toString().trim()
                appt.notes = etNotes.text.toString().trim()
                appt.leadMinutes = etLead.text.toString().toIntOrNull() ?: ImportCache.defaultLeadMinutes
                appt.repeatWeekly = cbRepeat.isChecked
                appt.enabled = cbEnabled.isChecked
                appt.dateTimeMillis = cal.timeInMillis
                AppointmentStore.add(this, appt)
                if (appt.enabled) AlarmScheduler.schedule(this, appt)
                Toast.makeText(this, "تم حفظ الموعد", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }
}

class MsgAdapter(
    private val onCreate: (SuggestedAppointment) -> Unit
) : RecyclerView.Adapter<MsgAdapter.VH>() {
    private val items = mutableListOf<SuggestedAppointment>()
    fun submit(list: List<SuggestedAppointment>) { items.clear(); items.addAll(list); notifyDataSetChanged() }
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_message, parent, false)
        return VH(v)
    }
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, position: Int) {
        val s = items[position]
        h.tvSender.text = s.message.sender
        h.tvTime.text = s.message.timestamp
        h.tvMessage.text = s.message.message
        if (s.detectedMillis != null) {
            h.tvDetected.visibility = View.VISIBLE
            val fmt = SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.getDefault())
            h.tvDetected.text = "⏱ وقت مقترح: ${fmt.format(Date(s.detectedMillis))} (${s.detectedLabel})"
        } else {
            h.tvDetected.visibility = View.GONE
        }
        h.btnCreate.setOnClickListener { onCreate(s) }
        h.itemView.setOnClickListener { onCreate(s) }
    }
    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tvSender: TextView = v.findViewById(R.id.tvSender)
        val tvTime: TextView = v.findViewById(R.id.tvTime)
        val tvMessage: TextView = v.findViewById(R.id.tvMessage)
        val tvDetected: TextView = v.findViewById(R.id.tvDetected)
        val btnCreate: Button = v.findViewById(R.id.btnCreate)
    }
}
