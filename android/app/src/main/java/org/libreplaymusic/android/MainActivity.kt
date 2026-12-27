package org.libreplaymusic.android

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.setPadding
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var connectButton: Button

    private val authorizationLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK || result.data == null) {
                showError("Google Drive access was not granted.")
                return@registerForActivityResult
            }
            try {
                val authorization = Identity.getAuthorizationClient(this)
                    .getAuthorizationResultFromIntent(result.data)
                finishAuthorization(authorization.accessToken)
            } catch (error: Exception) {
                showError(error.message ?: "Google Drive authorization failed.")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createPhoneUi()
        status.text = if (DriveSession.accessToken == null) {
            "Connect Drive here before browsing music in Android Auto."
        } else {
            "Drive is connected. Open Libre Play Music in Android Auto."
        }
    }

    private fun createPhoneUi() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(32)
        }
        val heading = TextView(this).apply {
            text = "Libre Play Music"
            textSize = 28f
        }
        status = TextView(this).apply {
            textSize = 16f
            setPadding(0, 20, 0, 20)
        }
        connectButton = Button(this).apply {
            text = "Connect Google Drive"
            setOnClickListener { requestDriveAccess() }
        }
        layout.addView(
            heading,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        layout.addView(
            status,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        layout.addView(
            connectButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        setContentView(layout)
    }

    private fun requestDriveAccess() {
        connectButton.isEnabled = false
        status.text = "Requesting Google Drive access…"
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_SCOPE)))
            .build()

        Identity.getAuthorizationClient(this)
            .authorize(request)
            .addOnSuccessListener { authorization ->
                if (authorization.hasResolution()) {
                    val pendingIntent = authorization.pendingIntent
                    if (pendingIntent == null) {
                        showError("Google did not provide an authorization prompt.")
                    } else {
                        authorizationLauncher.launch(
                            IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                        )
                    }
                } else {
                    finishAuthorization(authorization.accessToken)
                }
            }
            .addOnFailureListener { error ->
                showError(error.message ?: "Could not authorize Google Drive.")
            }
    }

    private fun finishAuthorization(accessToken: String?) {
        if (accessToken.isNullOrBlank()) {
            showError("Google did not return a Drive access token.")
            return
        }
        status.text = "Loading your music folder…"
        lifecycleScope.launch {
            try {
                val tracks = withContext(Dispatchers.IO) {
                    DriveRepository.listTracks(accessToken)
                }
                DriveSession.connect(accessToken, tracks)
                startService(Intent(this@MainActivity, PlaybackService::class.java))
                status.text = "Drive connected. ${tracks.size} tracks ready for Android Auto."
                connectButton.isEnabled = true
            } catch (error: Exception) {
                showError(error.message ?: "Could not load music from Google Drive.")
            }
        }
    }

    private fun showError(message: String) {
        status.text = message
        connectButton.isEnabled = true
    }

    private companion object {
        const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.file"
    }
}
