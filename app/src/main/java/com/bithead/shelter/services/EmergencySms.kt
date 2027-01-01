package com.bithead.shelter.services

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telephony.SmsMessage
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import com.bithead.shelter.data.preferences.TrustedContact
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class ContactAlertStatus(val name: String, val number: String, val status: String)

internal data class SmsAttempt(
    val id: String? = null,
    val startedAt: Long = 0L,
    val recipients: List<ContactAlertStatus> = emptyList()
)

object EmergencySms {
    private const val PREFS = "vaani_sms_status"
    // Receipt updates belong to the same attempt. Even identical SMS-only attempts
    // must be distinguishable when a screen resumes after the phone was locked.
    private val attempt = MutableStateFlow(SmsAttempt())
    internal val latest = attempt.asStateFlow()
    private const val TIMEOUT_MS = 90_000L
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private var timeout: Runnable? = null
    private var startedAt = 0L

    @Synchronized
    fun restore(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val id = prefs.getString("batch_id", null) ?: return
        startedAt = prefs.getLong("started_at", 0L)
        val stored = prefs.getString("entries", "[]")
        val values = runCatching {
            val array = JSONArray(stored)
            List(array.length()) { index ->
                val row = array.getJSONObject(index)
                // Older versions marked any successful delivery callback as delivered.
                val state = if (row.has("outcome")) {
                    SmsOutcome.entries.firstOrNull { it.name == row.getString("outcome") } ?: SmsOutcome.UNKNOWN
                } else when (val legacy = SmsOutcome.fromText(row.getString("status"))) {
                    SmsOutcome.DELIVERED -> SmsOutcome.SENT
                    else -> legacy
                }
                ContactAlertStatus(row.getString("name"), row.getString("number"), state.text)
            }
        }.getOrDefault(emptyList())
        publish(context, id, values)
    }

    // Handler delays pause during deep sleep. Check the original deadline on return.
    @Synchronized
    internal fun resume(context: Context) {
        val id = attempt.value.id ?: return
        if (attempt.value.recipients.any { it.outcome == SmsOutcome.SENDING }) {
            publish(context, id, attempt.value.recipients)
        }
    }

    @Synchronized
    fun send(context: Context, contacts: List<TrustedContact>, location: CachedLocation?, incidentId: String) {
        require(incidentId.matches(Regex("[0-9]{1,20}"))) { "Invalid incident ID" }
        val body = buildString {
            append("VAANI SOS: Please call me. ")
            if (location == null) append("Location unavailable.")
            else {
                append("Last known ")
                append(SimpleDateFormat("dd MMM HH:mm", Locale.US).format(Date(location.timestampMillis)))
                append(": https://maps.google.com/?q=")
                append(String.format(Locale.US, "%.6f,%.6f", location.latitude, location.longitude))
            }
            append("\nIncident: $incidentId")
        }
        dispatch(context, contacts, body)
    }

    private fun defaultSubscription() = runCatching { SubscriptionManager.getDefaultSmsSubscriptionId() }
        .getOrDefault(SubscriptionManager.INVALID_SUBSCRIPTION_ID)

    internal fun hasDefaultSim() = defaultSubscription() >= 0

    private fun dispatch(context: Context, contacts: List<TrustedContact>, body: String) {
        val id = UUID.randomUUID().toString()
        startedAt = System.currentTimeMillis()
        val permission = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        val subscription = defaultSubscription()
        val initial = when {
            !permission -> SmsOutcome.DENIED
            subscription < 0 -> SmsOutcome.NO_SIM
            else -> SmsOutcome.SENDING
        }
        publish(context, id, contacts.map { ContactAlertStatus(it.name, it.number, initial.text) })
        if (contacts.isEmpty() || initial != SmsOutcome.SENDING) return

        val manager = runCatching {
            if (Build.VERSION.SDK_INT >= 31) {
                context.getSystemService(SmsManager::class.java).createForSubscriptionId(subscription)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getSmsManagerForSubscriptionId(subscription)
            }
        }.getOrNull()
        if (manager == null || runCatching { manager.divideMessage(body).size }.getOrNull() != 1) {
            publish(context, id, attempt.value.recipients.map { it.copy(status = SmsOutcome.FAILED.text) })
            return
        }

        contacts.forEachIndexed { index, contact ->
            try {
                val sent = callback(context, id, index, false)
                val delivered = callback(context, id, index, true)
                manager.sendTextMessage(contact.number, null, body, sent, delivered)
            } catch (_: SecurityException) {
                update(context, index, SmsOutcome.DENIED, id)
            } catch (_: Exception) {
                update(context, index, SmsOutcome.FAILED, id)
            }
        }
    }

    private fun callback(context: Context, id: String, index: Int, report: Boolean): PendingIntent {
        val kind = if (report) "delivered" else "sent"
        val intent = Intent(context, SmsStatusReceiver::class.java)
            .setAction(if (report) SmsStatusReceiver.ACTION_DELIVERED else SmsStatusReceiver.ACTION_SENT)
            .setData(Uri.parse("vaani-sms://$id/$index/$kind"))
        // Telephony must attach the report PDU. Keep destination, action and identity
        // explicit and never take a phone number or batch identifier from fill-in extras.
        val flags = when {
            !report -> PendingIntent.FLAG_IMMUTABLE
            Build.VERSION.SDK_INT >= 31 -> PendingIntent.FLAG_MUTABLE
            else -> 0
        }
        return PendingIntent.getBroadcast(context, index, intent, flags)
    }

    @Synchronized
    internal fun update(context: Context, index: Int, event: SmsOutcome, id: String) {
        if (attempt.value.id == null) restore(context)
        if (attempt.value.id != id) return
        val current = attempt.value.recipients
        val contact = current.getOrNull(index) ?: return
        val next = contact.outcome.advance(event)
        if (next == contact.outcome) return
        val updated = current.toMutableList()
        updated[index] = contact.copy(status = next.text)
        publish(context, id, updated)
    }

    // One preference edit keeps the attempt ID, its original deadline and its rows together.
    private fun publish(context: Context, id: String, values: List<ContactAlertStatus>) {
        timeout?.let { handler.removeCallbacks(it) }
        timeout = null
        val age = System.currentTimeMillis() - startedAt
        val pending = values.any { it.outcome == SmsOutcome.SENDING }
        val rows = if (pending && age !in 0L until TIMEOUT_MS) expire(values) else values
        val array = JSONArray()
        rows.forEach {
            array.put(JSONObject().put("name", it.name).put("number", it.number).put("outcome", it.outcome.name))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("batch_id", id).putLong("started_at", startedAt).putString("entries", array.toString()).apply()
        attempt.value = SmsAttempt(id, startedAt, rows)
        if (pending && age in 0L until TIMEOUT_MS) {
            val app = context.applicationContext
            val task = Runnable {
                synchronized(this) {
                    if (attempt.value.id == id) publish(app, id, expire(attempt.value.recipients))
                }
            }
            timeout = task
            handler.postDelayed(task, TIMEOUT_MS - age)
        }
    }

    private fun expire(rows: List<ContactAlertStatus>) = rows.map {
        if (it.outcome == SmsOutcome.SENDING) it.copy(status = SmsOutcome.UNKNOWN.text) else it
    }
}

class SmsStatusReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_SENT = "com.bithead.shelter.SMS_SENT"
        const val ACTION_DELIVERED = "com.bithead.shelter.SMS_DELIVERED"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val uri = intent.data ?: return
        if (uri.scheme != "vaani-sms" || uri.pathSegments.size != 2) return
        val id = uri.host ?: return
        val index = uri.pathSegments[0].toIntOrNull() ?: return
        val event = when (intent.action) {
            ACTION_SENT -> when (resultCode) {
                Activity.RESULT_OK -> SmsOutcome.SENT
                SmsManager.RESULT_ERROR_RADIO_OFF -> SmsOutcome.RADIO_OFF
                SmsManager.RESULT_ERROR_NO_SERVICE -> SmsOutcome.NO_SERVICE
                else -> SmsOutcome.FAILED
            }
            ACTION_DELIVERED -> deliveryReport(intent) ?: return
            else -> return
        }
        EmergencySms.update(context, index, event, id)
    }

    private fun deliveryReport(intent: Intent): SmsOutcome? {
        if (resultCode != Activity.RESULT_OK || intent.getStringExtra("format") != "3gpp") return null
        val bytes = intent.getByteArrayExtra("pdu") ?: return null
        val report = runCatching { SmsMessage.createFromPdu(bytes, "3gpp") }.getOrNull() ?: return null
        if (!report.isStatusReportMessage) return null
        return SmsOutcome.fromReport(report.status)
    }
}
