package com.whatscheduler.app

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File

object AppointmentStore {
    private const val FILE_NAME = "appointments.json"
    private val gson = Gson()
    private val type = object : TypeToken<MutableList<Appointment>>() {}.type

    private fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    @Synchronized
    fun loadAll(context: Context): MutableList<Appointment> {
        val f = file(context)
        if (!f.exists()) return mutableListOf()
        return try {
            val text = f.readText()
            if (text.isBlank()) mutableListOf() else gson.fromJson(text, type) ?: mutableListOf()
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    @Synchronized
    fun saveAll(context: Context, list: List<Appointment>) {
        file(context).writeText(gson.toJson(list))
    }

    fun add(context: Context, appt: Appointment) {
        val list = loadAll(context)
        list.add(appt)
        saveAll(context, list)
    }

    fun update(context: Context, appt: Appointment) {
        val list = loadAll(context)
        val idx = list.indexOfFirst { it.id == appt.id }
        if (idx >= 0) list[idx] = appt else list.add(appt)
        saveAll(context, list)
    }

    fun delete(context: Context, id: String) {
        val list = loadAll(context)
        list.removeAll { it.id == id }
        saveAll(context, list)
    }

    fun getById(context: Context, id: String): Appointment? {
        return loadAll(context).find { it.id == id }
    }
}
