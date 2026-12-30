package com.aadil.novaupdater.community

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.aadil.novaupdater.BuildConfig
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import java.security.MessageDigest
import java.security.SecureRandom

/** Which ways to sign in are switched on in this build (set in gradle.properties, see docs/COMMUNITIES_SETUP.md). */
object SignInOptions {
    val google: Boolean get() = !BuildConfig.DEBUG_SANDBOX && BuildConfig.COMMUNITY_GOOGLE_CLIENT_ID.isNotBlank()
    val apple: Boolean get() = !BuildConfig.DEBUG_SANDBOX && BuildConfig.COMMUNITY_APPLE
    val phone: Boolean get() = BuildConfig.COMMUNITY_PHONE
    val email: Boolean get() = BuildConfig.COMMUNITY_EMAIL
    val usernameOnly: Boolean get() = BuildConfig.COMMUNITY_ANONYMOUS

    /** Where the browser comes back to after Apple sign-in, for example com.aadil.turboenhancer://auth */
    val redirect: String get() = "${BuildConfig.APPLICATION_ID}://auth"
}

object GoogleSignIn {

    /** Shows Google's own account picker and signs in to Communities with the account you pick. */
    suspend fun signIn(activityContext: Context) {
        val raw = ByteArray(24).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val hashed = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }
        val option = GetSignInWithGoogleOption.Builder(BuildConfig.COMMUNITY_GOOGLE_CLIENT_ID)
            .setNonce(hashed)
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val result = try {
            CredentialManager.create(activityContext).getCredential(activityContext, request)
        } catch (e: GetCredentialCancellationException) {
            throw Supa.ApiError(0, "Sign-in cancelled")
        } catch (e: NoCredentialException) {
            throw Supa.ApiError(0, "No Google account on this phone. Add one in Settings, or use another way to sign in.")
        }
        val cred = result.credential
        if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
            CommunityRepo.signInWithGoogleToken(token, raw)
        } else {
            throw Supa.ApiError(0, "Google didn't return a sign-in")
        }
    }
}

object BrowserSignIn {
    /** Opens the provider's sign-in page in the browser; the app gets the result back through [handleRedirect]. */
    fun start(context: Context, provider: String) {
        val url = CommunityRepo.browserSignInUrl(provider, SignInOptions.redirect)
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Called by MainActivity when the browser sends you back. Returns true if this was a sign-in. */
    suspend fun handleRedirect(data: Uri?): Boolean {
        if (data == null || "${data.scheme}://${data.host}" != SignInOptions.redirect) return false
        val code = data.getQueryParameter("code") ?: run {
            val err = data.getQueryParameter("error_description") ?: "Sign-in was cancelled"
            throw Supa.ApiError(0, err)
        }
        CommunityRepo.finishBrowserSignIn(code)
        return true
    }
}
