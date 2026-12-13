package com.octinix.sms.data

enum class OtpAutoDelete(val ageMs: Long?) {
    OFF(null),
    HOUR_1(3_600_000),
    HOURS_24(86_400_000),
    DAYS_7(604_800_000),
}
