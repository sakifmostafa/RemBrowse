package com.rembrowser.rembrowse

import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import com.rembrowser.rembrowse.viewmodel.ScreenLock
import kotlinx.coroutines.launch

private const val TAG = "AndroidScreenLock"

/**
 * Asks for the screen lock with Android's own dialog, over whichever [MainActivity] is on screen:
 * for a finger or a face that is as good as the PIN, or for the PIN itself.
 *
 * Owned by [BrowserSessionHolder] as [ActivityPermissionBridge] is, so that the answer isn't lost
 * when the activity is re-created under the dialog.
 */
class AndroidScreenLock(context: Context) : ScreenLock {
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private var window: ComponentActivity? = null
    private var asking: CancellationSignal? = null

    override val isSet: Boolean get() = keyguard.isDeviceSecure

    fun attach(activity: ComponentActivity) {
        window = activity
    }

    fun detach(activity: ComponentActivity) {
        if (window === activity) window = null
    }

    override fun ask(title: String, detail: String?, onResult: (Boolean) -> Unit) {
        val activity = window ?: return onResult(false)
        asking?.cancel()
        val signal = CancellationSignal().also { asking = it }
        activity.lifecycleScope.launch {
            // Android refuses an app that isn't in front, and coming back from the file picker,
            // RemBrowse isn't yet
            activity.lifecycle.withResumed {
                if (!signal.isCanceled) runCatching { show(activity, title, detail, signal, onResult) }.onFailure {
                    Log.w(TAG, "The screen lock couldn't be asked for", it)
                    onResult(false)
                }
            }
        }
    }

    private fun show(activity: ComponentActivity, title: String, detail: String?, signal: CancellationSignal, onResult: (Boolean) -> Unit) =
        BiometricPrompt.Builder(activity)
            .setTitle(title)
            // Not as the subtitle, which Android 14 cuts to one line: the end of a server's name says whose it is
            .apply { detail?.let(::setDescription) }
            .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
            .build()
            .authenticate(signal, activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onResult(true)

                // The user went back, or used up all tries; a wrong finger alone doesn't end it
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onResult(false)
            })
}
