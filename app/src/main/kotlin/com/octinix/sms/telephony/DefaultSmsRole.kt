package com.octinix.sms.telephony

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent

object DefaultSmsRole {
    fun isHeld(context: Context): Boolean {
        val roles = context.getSystemService(RoleManager::class.java)
        return roles.isRoleAvailable(RoleManager.ROLE_SMS) && roles.isRoleHeld(RoleManager.ROLE_SMS)
    }

    fun requestIntent(context: Context): Intent =
        context.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_SMS)
}
