package com.bithead.shelter.feature.emergency

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.bithead.shelter.domain.usecases.ActivateEmergency
import com.bithead.shelter.services.ContactAlertStatus

internal class EmergencyViewModel : ViewModel() {
    private var attemptCompleted by mutableStateOf<Boolean?>(null)

    fun activate(canRecord: Boolean, send: (Long) -> Unit, record: (Long) -> Unit) {
        // Callbacks belong to the current activity. Never retain them across recreation.
        attemptCompleted = ActivateEmergency(send, record)(canRecord)
    }

    fun message(statuses: List<ContactAlertStatus>): String? = when (attemptCompleted) {
        null -> null
        false -> AlertSummary.FAILED.message
        true -> summarizeAlerts(statuses).message
    }
}
