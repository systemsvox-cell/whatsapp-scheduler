package com.whatscheduler.app

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.whatscheduler.app.databinding.ActivityScheduleBinding
import java.text.SimpleDateFormat
import java.util.*

class ScheduleActivity : AppCompatActivity() {

    private lateinit var binding: ActivityScheduleBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityScheduleBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.rvWeek.layoutManager = LinearLayoutManager(this)
        binding.rvWeek.adapter = WeekAdapter(buildRows())
    }

    override fun onResume() {
        super.onResume()
        binding.rvWeek.adapter = WeekAdapter(buildRows())
    }

    private fun buildRows(): List<WeekRow> {
        val appts = AppointmentStore.loadAll(this)
        // DayOfWeek.value: Monday=1 ... Sunday=7
        val days = listOf(
            6 to "السبت",
            7 to "الأحد",
            1 to "الاثنين",
            2 to "الثلاثاء",
            3 to "الأربعاء",
            4 to "الخميس",
            5 to "الجمعة"
        )
        val cal = Calendar.getInstance()
        val rows = mutableListOf<WeekRow>()
        for ((dow, name) in days) {
            rows.add(WeekRow.Header(name))
            val dayAppts = appts.filter { a ->
                cal.timeInMillis = a.dateTimeMillis
                val javaDow = ((cal.get(Calendar.DAY_OF_WEEK) + 5) % 7) + 1 // Calendar.SUNDAY=1 -> 7, MONDAY=2->1, etc.
                javaDow == dow
            }.sortedBy {
                val c = Calendar.getInstance().apply { timeInMillis = it.dateTimeMillis }
                c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
            }
            if (dayAppts.isEmpty()) {
                rows.add(WeekRow.Empty)
            } else {
                for (a in dayAppts) rows.add(WeekRow.Item(a))
            }
        }
        return rows
    }
}

sealed class WeekRow {
    data class Header(val name: String) : WeekRow()
    data class Item(val appt: Appointment) : WeekRow()
    data object Empty : WeekRow()
}

class WeekAdapter(private val rows: List<WeekRow>) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val fmt = SimpleDateFormat("hh:mm a", Locale.getDefault())
    private val fmtDate = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())

    companion object {
        const val TYPE_HEADER = 0
        const val TYPE_ITEM = 1
        const val TYPE_EMPTY = 2
    }

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is WeekRow.Header -> TYPE_HEADER
        is WeekRow.Item -> TYPE_ITEM
        is WeekRow.Empty -> TYPE_EMPTY
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inf = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderVH(inf.inflate(R.layout.item_day_header, parent, false))
            TYPE_ITEM -> ItemVH(inf.inflate(R.layout.item_week_appt, parent, false))
            else -> EmptyVH(inf.inflate(R.layout.item_week_appt, parent, false))
        }
    }

    override fun getItemCount(): Int = rows.size

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is WeekRow.Header -> (holder as HeaderVH).tv.text = row.name
            is WeekRow.Empty -> {
                val h = holder as EmptyVH
                h.title.text = "— لا يوجد مواعيد"
                h.meta.text = ""
            }
            is WeekRow.Item -> {
                val h = holder as ItemVH
                val a = row.appt
                val time = fmt.format(Date(a.dateTimeMillis))
                val date = fmtDate.format(Date(a.dateTimeMillis))
                val repeat = if (a.repeatWeekly) "أسبوعي" else "مرة واحدة"
                val status = if (a.enabled) "مفعّل" else "متوقف"
                h.title.text = "$time  -  ${a.title.ifBlank { "موعد" }}"
                h.meta.text = "الرقم/الاسم: ${a.contact.ifBlank { "-" }} | $date | $repeat | تنبيه قبل ${a.leadMinutes} دقيقة | $status"
            }
        }
    }

    class HeaderVH(v: View) : RecyclerView.ViewHolder(v) { val tv: TextView = v.findViewById(R.id.tvDayHeader) }
    class ItemVH(v: View) : RecyclerView.ViewHolder(v) {
        val title: TextView = v.findViewById(R.id.tvWeekTitle)
        val meta: TextView = v.findViewById(R.id.tvWeekMeta)
    }
    class EmptyVH(v: View) : RecyclerView.ViewHolder(v) {
        val title: TextView = v.findViewById(R.id.tvWeekTitle)
        val meta: TextView = v.findViewById(R.id.tvWeekMeta)
    }
}
