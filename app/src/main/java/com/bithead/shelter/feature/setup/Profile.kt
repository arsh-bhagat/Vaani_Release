package com.bithead.shelter.feature.setup

import android.app.Activity
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.net.ssl.HttpsURLConnection
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.bithead.shelter.R
import com.bithead.shelter.ui.localization.uiText
import com.google.android.libraries.identity.googleid.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Import a friendly name only. This is never used for vault authentication. */
@Composable
internal fun Profile(activity: Activity, name: String, update: (String) -> Unit, next: () -> Unit) {
    val scope = rememberCoroutineScope()
    var imported by remember { mutableStateOf(false) }
    var picture by remember { mutableStateOf<Uri?>(null) }
    var preview by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<Int?>(null) }
    OutlinedTextField(name, { update(it.take(48)) }, Modifier.fillMaxWidth(),
        label = { Text(uiText("Preferred name (optional)")) }, singleLine = true)
    Text(uiText("Use Google to fill in your name, or continue as a guest. Your name stays on this phone."),
        style = MaterialTheme.typography.bodyMedium)
    OutlinedButton(onClick = {
        busy = true
        failure = null
        scope.launch {
            try {
                val client = activity.getString(R.string.google_web_client_id)
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(GetSignInWithGoogleOption.Builder(client).build()).build()
                val result = CredentialManager.create(activity).getCredential(activity, request).credential
                val profile = if (result is CustomCredential &&
                    result.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
                    GoogleIdTokenCredential.createFrom(result.data) else null
                val display = profile?.displayName?.trim().orEmpty()
                if (display.isBlank()) failure = R.string.account_invalid
                else {
                    update(display.take(48))
                    imported = true
                    preview = false
                    picture = profile?.profilePictureUri?.takeIf {
                        it.scheme == "https" && it.host?.endsWith(".googleusercontent.com") == true
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: GetCredentialCancellationException) {
                failure = R.string.account_cancelled
            } catch (_: NoCredentialException) {
                failure = R.string.account_unavailable
            } catch (_: Exception) {
                failure = R.string.account_failed
            } finally { busy = false }
        }
    }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text(stringResource(if (busy) R.string.account_busy else R.string.account_sign_in))
    }
    picture?.let { uri ->
        if (!preview) TextButton(onClick = { preview = true }) { Text(uiText("Preview Google photo")) }
        else {
            val image by produceState<android.graphics.Bitmap?>(null, uri) {
                value = withContext(Dispatchers.IO) {
                    runCatching {
                        val connection = java.net.URL(uri.toString()).openConnection() as HttpsURLConnection
                        try {
                            connection.instanceFollowRedirects = false
                            connection.useCaches = false
                            connection.connectTimeout = 4000
                            connection.readTimeout = 4000
                            check(connection.responseCode == 200)
                            connection.inputStream.use { stream ->
                                val bytes = java.io.ByteArrayOutputStream()
                                val buffer = ByteArray(8192)
                                while (true) {
                                    val count = stream.read(buffer)
                                    if (count < 0) break
                                    check(bytes.size() + count <= 524288)
                                    bytes.write(buffer, 0, count)
                                }
                                val data = bytes.toByteArray()
                                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
                                check(bounds.outWidth in 1..1024 && bounds.outHeight in 1..1024)
                                BitmapFactory.decodeByteArray(data, 0, data.size)
                            }
                        } finally { connection.disconnect() }
                    }.getOrNull()
                }
            }
            image?.let { Image(it.asImageBitmap(), null, Modifier.size(56.dp).clip(CircleShape)) }
        }
    }
    failure?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
    Button(onClick = next, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text(if (imported) uiText("Continue") else stringResource(R.string.account_skip))
    }
}
