package com.octinix.sms.data

enum class AutoBackupInterval(val days: Long?) {
    OFF(null),
    DAILY(1),
    WEEKLY(7),
}
