package com.example.ui.account

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/** Shows Google's own account picker and gives back the proof Firebase needs. */
object GoogleSignIn {
    /** [token] when it worked, else [problem]; both null = the user closed the picker. */
    data class Result(val token: String? = null, val problem: String? = null)

    /** Replaced in tests. */
    internal var picker: suspend (Context, String) -> Result = ::pick

    suspend fun ask(context: Context): Result = picker(context, Account.config.googleClientId)

    private suspend fun pick(context: Context, clientId: String): Result {
        val activity = context.activity() ?: return Result(problem = "Google sign-in can't open here")
        return try {
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(GetSignInWithGoogleOption.Builder(clientId).build())
                .build()
            val c = CredentialManager.create(activity).getCredential(activity, request).credential
            if (c is CustomCredential && c.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                Result(token = GoogleIdTokenCredential.createFrom(c.data).idToken)
            } else Result(problem = "Google sent something unexpected. Try again.")
        } catch (e: GetCredentialCancellationException) {
            Result()
        } catch (e: NoCredentialException) {
            Result(problem = "No Google account was found on this phone. Add one in Settings, or use email.")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("CinedorAccount", "Google sign-in failed: ${e.message}")
            Result(problem = "Google sign-in doesn't work on this phone. Use email.")
        }
    }

    private tailrec fun Context.activity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.activity()
        else -> null
    }
}
