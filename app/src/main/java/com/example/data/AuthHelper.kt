package com.example.data

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import java.security.MessageDigest
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthMultiFactorException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val AUTH_TAG = "Auth"

internal fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

/**
 * Completes an in-flight Firebase browser OAuth sign-in if the Activity was
 * recreated while the Custom Tab was open.
 */
fun checkPendingBrowserSignIn(
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    onNoPending: () -> Unit,
    scope: CoroutineScope
) {
    val pendingTask = Firebase.auth.pendingAuthResult
    if (pendingTask == null) {
        onNoPending()
        return
    }
    scope.launch {
        try {
            pendingTask.await()
            if (Firebase.auth.currentUser != null) {
                onAuthSuccess()
            } else {
                onNoPending()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(AUTH_TAG, "Pending browser Google Sign-In failed: ${e.message}", e)
            onAuthError(formatAuthExceptionMessage(e))
        }
    }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
): Job? {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return null
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onUnauthenticated()
        return null
    }
    val activity = context.findActivity()
    if (activity == null) {
        onUnauthenticated()
        return null
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    return scope.launch {
        try {
            val result = withTimeoutOrNull(3_000L) {
                credentialManager.getCredential(activity, request)
            }
            val cred = result?.credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: (String?) -> Unit = {}
) {
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onAuthError("Google Sign-In configuration missing: default_web_client_id not found")
        return
    }
    val activity = context.findActivity()
    if (activity == null) {
        onAuthError("Unable to start sign-in from current context")
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val cred = try {
                credentialManager.getCredential(activity, request).credential
            } catch (noCred: NoCredentialException) {
                Log.w(AUTH_TAG, "GetSignInWithGoogleOption returned NoCredentialException; retrying with GetGoogleIdOption", noCred)
                val fallbackOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(clientId)
                    .build()
                val fallbackRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(fallbackOption)
                    .build()
                credentialManager.getCredential(activity, fallbackRequest).credential
            }

            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential type received. Try 'Sign in with Google in Browser' below.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(AUTH_TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            val detail = e.message?.trim().orEmpty()
            val hint = if (detail.contains("blocked", ignoreCase = true) ||
                detail.contains("28444", ignoreCase = true) ||
                detail.contains("Developer", ignoreCase = true) ||
                detail.contains("reauth", ignoreCase = true)
            ) {
                "Google Play Services cancelled quick sign-in ($detail). Please use 'Sign in with Google in Browser' below."
            } else {
                "Sign-in was cancelled. Select a Google account or use 'Sign in with Google in Browser' below."
            }
            onAuthCancelled(hint)
        } catch (e: NoCredentialException) {
            Log.w(AUTH_TAG, "Google Sign-In no credential available: ${e.message}", e)
            onAuthError(
                "No Google account is configured on this device for quick sign-in. Tap 'Sign in with Google in Browser' below to log in with any Google account."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "Google Sign-In failed", e)
            onAuthError(formatAuthExceptionMessage(e))
        }
    }
}

/**
 * Alternative federated Google Sign-In via Firebase Auth OAuthProvider ("google.com")
 * using Chrome Custom Tabs / system browser. Works even when Play Services Credential
 * Manager is unavailable, no Google account is added in Android Settings, or a custom
 * APK signing certificate is used.
 */
fun onGoogleBrowserSignInClicked(
    context: Context,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val activity = context.findActivity()
    if (activity == null) {
        onAuthError("Unable to open browser sign-in from current context")
        return
    }

    val provider = OAuthProvider.newBuilder("google.com")
        .addCustomParameter("prompt", "select_account")
        .build()

    scope.launch {
        try {
            val pending = Firebase.auth.pendingAuthResult
            if (pending != null) {
                pending.await()
            } else {
                Firebase.auth.startActivityForSignInWithProvider(activity, provider).await()
            }
            if (Firebase.auth.currentUser != null) {
                onAuthSuccess()
            } else {
                onAuthError("Sign-in did not complete. Please try again.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "Browser Google Sign-In failed", e)
            val msg = e.localizedMessage.orEmpty()
            if (msg.contains("canceled by the user", ignoreCase = true) ||
                msg.contains("cancelled by the user", ignoreCase = true)
            ) {
                onAuthCancelled()
            } else {
                onAuthError(formatAuthExceptionMessage(e))
            }
        }
    }
}

private fun formatAuthExceptionMessage(e: Exception): String {
    if (e is FirebaseAuthMultiFactorException) {
        return "Multi-factor verification is enabled on this Firebase account. Disable SMS MFA for this user in Firebase Console or sign in with a standard Google account."
    }
    val raw = e.localizedMessage.orEmpty()
    return when {
        raw.contains("certificate hash", ignoreCase = true) ||
            raw.contains("28444", ignoreCase = true) ||
            raw.contains("Developer console", ignoreCase = true) ||
            raw.contains("10:", ignoreCase = true) ||
            raw.contains("SHA", ignoreCase = true) ->
            "This APK's signing certificate (SHA-1/SHA-256) is not registered in Firebase Console yet. Copy the fingerprints shown below and add them under Firebase Console → Project Settings → Your Apps → Add fingerprint."
        raw.contains("network", ignoreCase = true) ->
            "Network error while signing in. Please check your internet connection and try again."
        else -> raw.ifBlank { "Google Sign-In failed. Try 'Sign in with Google in Browser' below." }
    }
}

data class ApkSigningFingerprints(
    val packageName: String,
    val sha1: String,
    val sha256: String,
    val isDebugBuild: Boolean
)

fun readInstalledApkFingerprints(context: Context): ApkSigningFingerprints? {
    return try {
        val pm = context.packageManager
        val pkgName = context.packageName
        val isDebug = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = info.signingInfo
            val signature = if (signingInfo != null) {
                if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners?.firstOrNull()
                        ?: signingInfo.signingCertificateHistory?.firstOrNull()
                } else {
                    signingInfo.signingCertificateHistory?.firstOrNull()
                        ?: signingInfo.apkContentsSigners?.firstOrNull()
                }
            } else {
                null
            }
            signature?.toByteArray()
        } else {
            @Suppress("DEPRECATION")
            val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            info.signatures?.firstOrNull()?.toByteArray()
        }

        if (certBytes == null) return null

        fun digestColonHex(algorithm: String): String {
            val bytes = MessageDigest.getInstance(algorithm).digest(certBytes)
            return bytes.joinToString(":") { b -> "%02X".format(b.toInt() and 0xFF) }
        }

        ApkSigningFingerprints(
            packageName = pkgName,
            sha1 = digestColonHex("SHA-1"),
            sha256 = digestColonHex("SHA-256"),
            isDebugBuild = isDebug
        )
    } catch (e: Exception) {
        Log.w(AUTH_TAG, "Unable to read APK signing fingerprints", e)
        null
    }
}

fun signOutUser(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(AUTH_TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}
