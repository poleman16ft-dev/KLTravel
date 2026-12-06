package com.kl.travel.net

import android.annotation.SuppressLint
import android.content.Context
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.kl.travel.data.Group
import com.kl.travel.data.GroupMember
import com.kl.travel.data.SheetRepository
import com.kl.travel.planner.net.GoogleAuth
import com.kl.travel.planner.net.SheetClient
import com.kl.travel.planner.net.UrlTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.time.Instant
import kotlin.coroutines.resume

/** 5.0.0: where the group's rows live. The real one is the trip sheet's Group tab; tests use an in-memory one. */
interface GroupStore {
    /** Everyone in the group (empty when the sheet has no Group tab yet). */
    suspend fun read(sheetId: String): List<GroupMember>
    /** Adds or updates [m]'s own row (by email): name, method, link, location, battery, time -- not the ping columns. */
    suspend fun save(sheetId: String, m: GroupMember)
    /** Writes "Ping from / Ping at" into [target]'s row only. */
    suspend fun ping(sheetId: String, target: GroupMember, from: String, at: Instant)
    /** Lets [email] edit the trip sheet so they can join the group. */
    suspend fun addPerson(sheetId: String, email: String)
    /** 5.8.0: writes only Battery % and Battery at into [email]'s own row. False when they have no row there. */
    suspend fun saveBattery(sheetId: String, email: String, level: Int, at: Instant): Boolean
}

/** The trip sheet's Group tab. Writing needs your Google account (Planner settings) with edit access to the sheet;
 *  reading works signed in (freshest) or not (the public link, like the rest of the trip). */
class SheetsGroupStore(private val ctx: Context) : GroupStore {
    private fun client(): SheetClient? {
        val auth = GoogleAuth(ctx)
        val account = auth.lastAccount() ?: return null
        return SheetClient(UrlTransport) { GoogleAuth(ctx).accessToken(account) }
    }
    private fun needClient() = client() ?: throw GroupException("Connect your Google account first (More > Planner settings).")

    override suspend fun read(sheetId: String): List<GroupMember> = withContext(Dispatchers.IO) {
        val c = client()
        val rows = if (c != null) runCatching { c.groupRows(sheetId) }.getOrElse { SheetRepository(ctx).publicTab(sheetId, Group.TAB) }
            else SheetRepository(ctx).publicTab(sheetId, Group.TAB)
        Group.parse(rows.orEmpty())
    }

    override suspend fun save(sheetId: String, m: GroupMember) = withContext(Dispatchers.IO) {
        val c = needClient()
        wrap {
            c.ensureGroupTab(sheetId)
            val rows = c.groupRows(sheetId).orEmpty()
            val members = Group.parse(rows)
            val rowNum = members.firstOrNull { it.key == m.key }?.row ?: (maxOf(1, members.maxOfOrNull { it.row } ?: 1) + 1)
            val cells = Group.row(m)
            c.writeGroupCells(sheetId, rowNum, 1, cells.take(9))                          // Name .. Updated
            if (m.lowBatteryAt != null) c.writeGroupCells(sheetId, rowNum, 12, listOf(cells[11]))   // Low battery at
            if (m.batteryAt != null) {
                if (rows.firstOrNull()?.getOrNull(Group.COL_BATTERY_AT - 1)?.trim() != "Battery at") headerBatteryAt(c, sheetId)
                c.writeGroupCells(sheetId, rowNum, Group.COL_BATTERY_AT, listOf(cells[12])) }
        }
    }

    override suspend fun saveBattery(sheetId: String, email: String, level: Int, at: Instant): Boolean = withContext(Dispatchers.IO) {
        val c = needClient()
        var ok = false
        wrap {
            val rows = c.groupRows(sheetId) ?: return@wrap
            val me = Group.parse(rows).firstOrNull { it.key == email.trim().lowercase() } ?: return@wrap
            c.writeGroupCells(sheetId, me.row, Group.COL_BATTERY, listOf(level.toString()))
            if (rows.firstOrNull()?.getOrNull(Group.COL_BATTERY_AT - 1)?.trim() != "Battery at") headerBatteryAt(c, sheetId)
            c.writeGroupCells(sheetId, me.row, Group.COL_BATTERY_AT, listOf(at.toString()))
            ok = true
        }
        ok
    }

    /** Older Group tabs have 12 columns: add the "Battery at" heading. */
    private fun headerBatteryAt(c: SheetClient, sheetId: String) =
        c.writeGroupCells(sheetId, 1, Group.COL_BATTERY_AT, listOf(Group.HEADER[Group.COL_BATTERY_AT - 1]))

    override suspend fun ping(sheetId: String, target: GroupMember, from: String, at: Instant) = withContext(Dispatchers.IO) {
        val c = needClient()
        wrap { if (target.row >= 2) c.writeGroupCells(sheetId, target.row, 10, listOf(from, at.toString())) }
    }

    override suspend fun addPerson(sheetId: String, email: String) = withContext(Dispatchers.IO) {
        wrap { needClient().addEditor(sheetId, email) }
    }

    private inline fun wrap(block: () -> Unit) {
        try { block() } catch (e: GroupException) { throw e } catch (e: Exception) {
            val m = e.message.orEmpty()
            throw if (Regex("""\b(403|401)\b|PERMISSION|permission""").containsMatchIn(m)) GroupException(GroupException.NO_EDIT, e)
                else GroupException(m.ifBlank { "Couldn't reach the trip sheet." }, e)
        }
    }
}

class GroupException(msg: String, cause: Throwable? = null) : Exception(msg, cause) {
    companion object { const val NO_EDIT = "NO_EDIT" }
}

/** Your current spot (fresh when possible, else the last known one). */
object MyLocation {
    data class Fix(val lat: Double, val lng: Double, val accuracyM: Int?)

    @SuppressLint("MissingPermission")
    suspend fun current(ctx: Context): Fix? {
        if (!OriginResolver.hasLocationPermission(ctx)) return null
        val client = LocationServices.getFusedLocationProviderClient(ctx)
        val fresh = runCatching {
            suspendCancellableCoroutine<android.location.Location?> { cont ->
                val cts = CancellationTokenSource()
                client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
                    .addOnSuccessListener { cont.resume(it) }.addOnFailureListener { cont.resume(null) }
                cont.invokeOnCancellation { cts.cancel() }
            }
        }.getOrNull()
        val l = fresh ?: runCatching {
            suspendCancellableCoroutine<android.location.Location?> { cont ->
                client.lastLocation.addOnSuccessListener { cont.resume(it) }.addOnFailureListener { cont.resume(null) }
            }
        }.getOrNull() ?: return null
        return Fix(l.latitude, l.longitude, if (l.hasAccuracy()) l.accuracy.toInt() else null)
    }

    /** Battery %, from the system's battery broadcast (what the status bar shows, and what adb's
     *  "dumpsys battery set level" changes for testing), else from BatteryManager. */
    fun battery(ctx: Context): Int? = runCatching {
        ctx.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))?.let { i ->
            val level = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1); val scale = i.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
            if (level >= 0 && scale > 0) level * 100 / scale else null
        } ?: (ctx.getSystemService(Context.BATTERY_SERVICE) as android.os.BatteryManager)
            .getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }
    }.getOrNull()
}
