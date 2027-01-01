package com.bithead.shelter.feature.emergency

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.bithead.shelter.domain.usecases.ActivateEmergency
import com.bithead.shelter.services.EmergencySms

internal class EmergencyViewModel : ViewModel() {
    private data class Failure(val previousBatch: String?)
    private var failure by mutableStateOf<Failure?>(null)

    fun activate(canRecord: Boolean, send: (Long) -> Unit, record: (Long) -> Unit) {
        // Callbacks belong to the current activity. Never retain them across recreation.
        val previous = EmergencySms.latest.value.id
        failure = if (ActivateEmergency(send, record)(canRecord)) null else Failure(previous)
    }

    // A later screen-off attempt must supersede a foreground dispatch exception.
    fun message(batch: String?): String? =
        if (failure == Failure(batch)) AlertSummary.FAILED.message else null
}
