package com.octinix.sms.data.userstate

import java.security.MessageDigest

/** Identifies a message across phones, where provider ids differ: address, date and a hash of the body. */
object MessageFingerprint {
    fun of(address: String, date: Long, body: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(body.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return address + "|" + date + "|" + hash.take(32)
    }

    /** Address and date parts of a fingerprint, or null when it is malformed. */
    fun parts(fp: String): Pair<String, Long>? {
        val last = fp.lastIndexOf('|')
        if (last <= 0) return null
        val mid = fp.lastIndexOf('|', last - 1)
        if (mid < 0) return null
        val date = fp.substring(mid + 1, last).toLongOrNull() ?: return null
        return fp.substring(0, mid) to date
    }
}
