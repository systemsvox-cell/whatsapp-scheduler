package com.whatscheduler.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.*

class AppointmentAdapter(
    private val onEdit: (Appointment) -> Unit,
    private val onDelete: (Appointment) -> Unit,
    private val onToggle: (Appointment) -> Unit
) : RecyclerView.Adapter<AppointmentAdapter.VH>() {

    private val items = mutableListOf<Appointment>()
    private val fmt = SimpleDateFormat("EEEE dd/MM/yyyy hh:mm a", Locale.getDefault())

    fun submit(list: List<Appointment>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_appointment, parent, false)
        return VH(v)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val a = items[position]
        holder.tvTitle.text = a.title.ifBlank { "موعد" }
        holder.tvContact.text = "الرقم/الاسم: ${a.contact.ifBlank { "غير محدد" }}"
        val whenStr = fmt.format(Date(a.dateTimeMillis))
        val repeat = if (a.repeatWeekly) " (أسبوعي)" else ""
        holder.tvDateTime.text = "الوقت: $whenStr$repeat"
        holder.tvLead.text = "تنبيه قبل: ${a.leadMinutes} دقيقة"
        val now = System.currentTimeMillis()
        holder.tvStatus.text = when {
            !a.enabled -> "متوقف"
            a.dateTimeMillis < now && !a.repeatWeekly -> "فات"
            else -> "مفعّل"
        }
        holder.tvStatus.setTextColor(
            when {
                !a.enabled -> 0xFF888888.toInt()
                a.dateTimeMillis < now && !a.repeatWeekly -> 0xFFC62828.toInt()
                else -> 0xFF128C7E.toInt()
            }
        )
        holder.btnToggle.text = if (a.enabled) "إيقاف" else "تفعيل"
        holder.btnEdit.setOnClickListener { onEdit(a) }
        holder.btnDelete.setOnClickListener { onDelete(a) }
        holder.btnToggle.setOnClickListener { onToggle(a) }
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tvTitle: TextView = v.findViewById(R.id.tvTitle)
        val tvContact: TextView = v.findViewById(R.id.tvContact)
        val tvDateTime: TextView = v.findViewById(R.id.tvDateTime)
        val tvLead: TextView = v.findViewById(R.id.tvLead)
        val tvStatus: TextView = v.findViewById(R.id.tvStatus)
        val btnEdit: Button = v.findViewById(R.id.btnEdit)
        val btnDelete: Button = v.findViewById(R.id.btnDelete)
        val btnToggle: Button = v.findViewById(R.id.btnToggle)
    }
}
