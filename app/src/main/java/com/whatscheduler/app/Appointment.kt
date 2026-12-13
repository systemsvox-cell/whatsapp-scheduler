package com.whatscheduler.app

import java.util.UUID

data class Appointment(
    val id: String = UUID.randomUUID().toString(),
    var title: String = "",
    var contact: String = "",
    var notes: String = "",
    var dateTimeMillis: Long = 0L,
    var leadMinutes: Int = 30,
    var repeatWeekly: Boolean = false,
    var enabled: Boolean = true,
    var sourceMessage: String = ""
)
