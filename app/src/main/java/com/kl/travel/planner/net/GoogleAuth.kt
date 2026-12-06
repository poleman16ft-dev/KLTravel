package com.kl.travel.planner.net

import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope

/** Scopes the app needs to read/write your trip sheets directly: spreadsheets to read/append rows,
 *  drive to copy the KL Travel template and share the copy. v1.7.37 dropped script.projects/
 *  script.deployments -- those existed only to deploy the old Apps Script bridge (net/SheetClient.kt now
 *  calls the Sheets/Drive APIs directly, no separate script project involved at all). */
object GoogleScopes {
    const val SPREADSHEETS = "https://www.googleapis.com/auth/spreadsheets"
    const val DRIVE = "https://www.googleapis.com/auth/drive"
    val ALL = listOf(SPREADSHEETS, DRIVE)

    /** Only requested separately, on top of ALL, the first time someone taps "Auto-create Places key" --
     *  deliberately NOT folded into ALL/the base "Connect Google Account" flow. It's a much broader grant
     *  (project/billing/API-key management, not just this app's own script+sheet+drive access), so asking
     *  for it up front would mean every single person who connects Google -- including anyone who never
     *  touches the Places automation -- has to consent to it. Incremental auth (see
     *  GoogleAuth.placesSignInIntent/placesAccessToken) asks for it only from someone who actually uses
     *  that feature, at the moment they use it. */
    const val CLOUD_PLATFORM = "https://www.googleapis.com/auth/cloud-platform"

}

class GoogleSignInFailedException(message: String) : Exception(message)

/** Wraps Google Sign-In for the one-tap "Connect Google Account" setup in Settings. Uses the classic
 *  (but still fully supported) GoogleSignInClient/GoogleAuthUtil pair because, unlike the newer Credential
 *  Manager APIs, it can request incremental API scopes (not just identity) and mint a plain OAuth access
 *  token for calling sheets.googleapis.com/www.googleapis.com/drive directly with HttpURLConnection -- no
 *  extra HTTP client needed. */
class GoogleAuth(private val context: Context) {
    private fun client(): GoogleSignInClient {
        val builder = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).requestEmail()
        GoogleScopes.ALL.forEach { builder.requestScopes(Scope(it)) }
        return GoogleSignIn.getClient(context, builder.build())
    }

    fun signInIntent(): Intent = client().signInIntent

    /** Same account, same base scopes, plus GoogleScopes.CLOUD_PLATFORM -- used only when someone taps
     *  "Auto-create Places key". Google Sign-In shows this as an incremental consent screen (already-
     *  granted scopes aren't re-asked), and it's handled by the same result launcher/callback as the
     *  regular sign-in -- AppViewModel tells the two apart with a pending-request flag, since both paths
     *  return a GoogleSignInAccount the same way. */
    private fun placesClient(): GoogleSignInClient {
        val builder = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).requestEmail()
        (GoogleScopes.ALL + GoogleScopes.CLOUD_PLATFORM).forEach { builder.requestScopes(Scope(it)) }
        return GoogleSignIn.getClient(context, builder.build())
    }

    fun placesSignInIntent(): Intent = placesClient().signInIntent

    /** Local, no-network check of whether this already-signed-in account has previously granted
     *  CLOUD_PLATFORM -- lets autoCreatePlacesKey() tell "never asked for this scope yet" apart from
     *  "already has it from a past session" without needing to mint a token (and handle its failure)
     *  just to find out. */
    fun hasCloudPlatformScope(account: GoogleSignInAccount): Boolean =
        GoogleSignIn.hasPermissions(account, Scope(GoogleScopes.CLOUD_PLATFORM))

    /** Call this with the data Intent handed back by the sign-in activity result. Returns null if the
     *  user cancelled, or throws with a readable reason for anything else that went wrong. */
    fun handleSignInResult(data: Intent?): GoogleSignInAccount? {
        if (data == null) return null
        val task = GoogleSignIn.getSignedInAccountFromIntent(data)
        return try {
            task.getResult(ApiException::class.java)
        } catch (e: ApiException) {
            if (e.statusCode == 12501) null // SIGN_IN_CANCELLED
            else throw GoogleSignInFailedException(signInErrorMessage(e.statusCode))
        }
    }

    /** Blocking network call -- must run off the main thread (the app's task{} helper already does this).
     *  Mints a fresh OAuth access token covering every scope above. */
    fun accessToken(account: GoogleSignInAccount): String {
        val androidAccount = account.account
            ?: throw GoogleSignInFailedException("Google did not return an account to use")
        val scopeString = "oauth2:" + GoogleScopes.ALL.joinToString(" ")
        return try {
            GoogleAuthUtil.getToken(context, androidAccount, scopeString)
        } catch (e: Exception) {
            throw GoogleSignInFailedException("Could not get a Google access token: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** Mints an access token covering ALL + CLOUD_PLATFORM, for GoogleCloudClient. Only ever called after
     *  placesSignInIntent()'s result has come back (or on an account that already granted it in a past
     *  session), so this doesn't itself trigger a consent prompt. */
    fun placesAccessToken(account: GoogleSignInAccount): String {
        val androidAccount = account.account
            ?: throw GoogleSignInFailedException("Google did not return an account to use")
        val scopeString = "oauth2:" + (GoogleScopes.ALL + GoogleScopes.CLOUD_PLATFORM).joinToString(" ")
        return try {
            GoogleAuthUtil.getToken(context, androidAccount, scopeString)
        } catch (e: Exception) {
            throw GoogleSignInFailedException("Could not get a Google Cloud access token: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    fun lastAccount(): GoogleSignInAccount? = try { GoogleSignIn.getLastSignedInAccount(context) } catch (e: Exception) { null }

    fun disconnect() { client().signOut() }

    private fun signInErrorMessage(statusCode: Int): String = when (statusCode) {
        7 -> "No internet connection"
        8 -> "Google sign-in is temporarily unavailable, try again in a moment"
        else -> "Google sign-in failed (code $statusCode)"
    }
}
