package com.sorteragent.app.data

import android.content.Context
import android.os.Build
import android.os.UserManager
import android.provider.Settings
import com.sorteragent.app.core.AgentName

/** Reads the user's and device's names at runtime; the user can override both in Settings. */
object Identity {
    fun detectedUser(ctx: Context): String? = try {
        (ctx.getSystemService(Context.USER_SERVICE) as UserManager).userName   // needs privileges on most phones → may throw
    } catch (e: Exception) { null }?.let { AgentName.clean(it) }?.takeIf { it.lowercase() !in setOf("owner", "user", "me") }

    fun detectedDevice(ctx: Context): String {
        val named = try { Settings.Global.getString(ctx.contentResolver, "device_name") } catch (e: Exception) { null }
            ?: try { Settings.Secure.getString(ctx.contentResolver, "bluetooth_name") } catch (e: Exception) { null }
        return AgentName.clean(named) ?: AgentName.clean(Build.MODEL) ?: "Android"
    }

    fun user(ctx: Context): String = Prefs(ctx).userName.ifBlank { detectedUser(ctx) ?: "" }
    fun device(ctx: Context): String = Prefs(ctx).deviceName.ifBlank { detectedDevice(ctx) }
    fun agentName(ctx: Context): String = AgentName.compose(user(ctx), device(ctx))
}
