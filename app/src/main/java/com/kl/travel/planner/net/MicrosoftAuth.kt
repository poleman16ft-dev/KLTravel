package com.kl.travel.planner.net

import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

class MicrosoftAuthException(message: String) : Exception(message)

/** OAuth2 authorization-code-with-PKCE flow against the Microsoft identity platform, so Outlook/Hotmail/
 *  Live accounts can be read the same one-tap way as Gmail (see GmailApiClient) instead of IMAP+app-
 *  password sign-in, which Microsoft has switched off for most personal accounts (v1.7.37's Settings help
 *  text already said as much).
 *
 *  No MSAL SDK: this app already hand-rolls Google's OAuth calls the same way (GoogleAuth/SheetClient), so
 *  this follows that same pattern -- a plain HTTPS POST to the token endpoint via the app's existing
 *  Transport -- instead of pulling in a whole second auth library for one provider.
 *
 *  Requires a free app registration in the Azure/Entra portal (King Louie's own -- Microsoft ties every
 *  OAuth app to one, unlike Google Sign-In which Google Play Services provides for free). The Client ID
 *  from that registration is entered in Settings, like the other API keys in this app. REDIRECT_URI below
 *  must be entered in that registration's "Mobile and desktop applications" platform exactly as written
 *  here -- MainActivity's manifest intent-filter (scheme "com.kl.travel", host "oauth") is what catches
 *  it coming back. */
object MicrosoftAuth {
    /** The one shared app registration "Connect Outlook" uses for every install of this app -- the same
     *  role Google Cloud's own registered OAuth client plays for "Connect Gmail" (matched there by package
     *  name + signing certificate, so nobody using this app ever sees a Google Cloud project or has to
     *  create one). Microsoft has no signing-certificate-based equivalent, so this Client ID is the closest
     *  thing: created once by King Louie in the Azure/Entra portal, baked into the app from then on. No end
     *  user -- King Louie included, past the one time this was set up -- registers their own app or enters
     *  a Client ID; "Connect Outlook" just works, the same one tap as "Connect Gmail".
     *
     *  History of getting a real, working registration (each numbered item was a real error King Louie hit,
     *  in order):
     *  1. "Selected user account does not exist in tenant... needs to be added as an external user" -- the
     *     app's signInAudience was still org-only (AzureADMyOrg), which rejects personal accounts outright.
     *  2. "You can't sign in here with a personal account. Use your work or school account instead." -- hit
     *     after an attempted signInAudience fix that likely never actually saved.
     *  3. Switched to the narrower signInAudience "PersonalMicrosoftAccount" + the /consumers endpoint, then
     *     hit "unauthorized_client: The client does not exist or is not enabled for consumers" -- caused by
     *     portal.azure.com's old "Azure AD Graph" manifest editor being retired by Microsoft and failing to
     *     reliably save at all.
     *  4. Every fix attempt above was being applied to CLIENT_ID "74658136-14ec-4630-ad9b-26e160ff0fc6" --
     *     which turned out to be Microsoft's OWN "ADIbizaUX" Azure Portal application, not an app King Louie
     *     had ever registered himself. Nothing in the portal could ever fix it because it was never his app.
     *  5. Every attempt to reach portal.azure.com/entra.microsoft.com directly with a personal account was
     *     also hitting AADSTS50058 "interaction required" on an unrelated, separate problem: a personal
     *     Microsoft account navigating straight to the portal can land in Microsoft's generic, directory-less
     *     "Microsoft Services" tenant, which throws that error regardless of account, browser, or device.
     *     Fixed by going through https://azure.microsoft.com/en-us/free/'s official signup flow first, which
     *     provisions a real dedicated tenant/directory and Global Administrator role -- only after that did
     *     the portal load cleanly and let King Louie actually reach App Registrations and register a real app.
     *  6. (v1.7.55) Real app registered for the first time this whole saga -- "KL Planner", Application
     *     (client) ID "ae242d70-fbba-4ca7-a008-2a20e9f0cc94", Supported account types "Any Entra ID Tenant +
     *     Personal Microsoft accounts" (signInAudience AzureADandPersonalMicrosoftAccount, same pairing as the
     *     /common endpoint below -- the combination virtually every Microsoft OAuth tutorial and MSAL sample
     *     uses, and the one Microsoft's own supported-accounts-validation docs list for that value), Redirect
     *     URI "com.kl.travel://oauth" as a "Public client/native (mobile & desktop)" platform entry.
     *
     *  Known open item: this app registration shows Microsoft's "End users cannot grant consent to newly
     *  registered multitenant apps without verified publishers" banner, because it wasn't registered under a
     *  verified Microsoft Partner Network (MPN) publisher (not realistic to obtain for a personal app). In
     *  practice this can only ever affect a work/school (Azure AD organizational) account whose own IT admin
     *  has turned OFF "users can consent to apps from unverified publishers" for that organization -- it never
     *  affects personal Microsoft/Hotmail/Outlook accounts, which have no admin-consent concept at all. King
     *  Louie's own real account (luis_o_98@hotmail.com, a personal account) is unaffected by this. If a
     *  work/school user ever reports being blocked at sign-in with a "need admin approval" message, that is
     *  their own organization's consent policy, fixable only by their own IT department (or by King Louie
     *  completing real MPN publisher verification) -- not something this app or this Client ID can work
     *  around.
     *
     *  This can NOT be automated from inside the app via a Graph API call -- that would need Microsoft's
     *  Application.ReadWrite.All permission, which only works for a signed-in directory admin and would show
     *  every installer of this app (not just King Louie) a "manage all applications in your organization"
     *  admin-consent screen just to make it available to the one person who could ever use it successfully.
     *  If sign-in ever breaks again, check the pairing above (signInAudience vs. authority endpoint) first. */
    const val CLIENT_ID = "ae242d70-fbba-4ca7-a008-2a20e9f0cc94"

    const val REDIRECT_URI = "com.kl.travel://oauth"
    const val SCOPES = "openid offline_access email https://graph.microsoft.com/Mail.Read"
    private const val AUTHORIZE_URL = "https://login.microsoftonline.com/common/oauth2/v2.0/authorize"
    private const val TOKEN_URL = "https://login.microsoftonline.com/common/oauth2/v2.0/token"

    data class PkceChallenge(val verifier: String, val challenge: String)
    data class TokenResult(val accessToken: String, val refreshToken: String, val email: String)

    fun newPkce(): PkceChallenge {
        val bytes = ByteArray(64)
        SecureRandom().nextBytes(bytes)
        val verifier = b64Url(bytes)
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return PkceChallenge(verifier, b64Url(digest))
    }

    fun newState(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return b64Url(bytes)
    }

    private fun b64Url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    /** v1.7.55 hotfix: prompt was "select_account" (just an account picker) -- after adding the Mail.Read
     *  permission to the app registration, King Louie's device kept getting the same 403 on the very next
     *  Graph call even with the new permission confirmed saved on Microsoft's side. "select_account" leaves
     *  Microsoft free to silently reuse whatever consent decision already exists for this app/user pair
     *  instead of showing a fresh consent screen for the newly-added permission. "consent" forces Microsoft
     *  to show the actual permissions-requested screen every single time, so there's no ambiguity about
     *  whether Mail.Read was ever actually granted -- worth the one extra tap on every sign-in for a
     *  provably-correct result instead of a flow that might be silently skipping consent. */
    fun authorizeUrl(clientId: String, pkce: PkceChallenge, state: String): String {
        return "$AUTHORIZE_URL?client_id=${enc(clientId)}&response_type=code&redirect_uri=${enc(REDIRECT_URI)}" +
            "&response_mode=query&scope=${enc(SCOPES)}&code_challenge=${pkce.challenge}&code_challenge_method=S256" +
            "&state=${enc(state)}&prompt=consent"
    }

    /** Exchanges the authorization code (handed back on the oauth redirect) for an access + refresh token,
     *  reading the signed-in address straight out of the ID token's own claims -- no separate Graph call
     *  needed just to learn who signed in. */
    fun exchangeCode(transport: Transport, clientId: String, code: String, verifier: String): TokenResult {
        val json = postToken(transport, form(
            "client_id" to clientId, "grant_type" to "authorization_code", "code" to code,
            "redirect_uri" to REDIRECT_URI, "code_verifier" to verifier, "scope" to SCOPES
        ))
        val access = json.optString("access_token")
        val refresh = json.optString("refresh_token")
        if (access.isBlank() || refresh.isBlank()) throw MicrosoftAuthException("Microsoft did not return a usable token")
        return TokenResult(access, refresh, emailFromIdToken(json.optString("id_token")))
    }

    /** Mints a fresh access token from a stored refresh token -- called every time OutlookApiClient needs
     *  one, the same lambda-per-call pattern as GoogleAuth.accessToken(). Microsoft may rotate the refresh
     *  token on any call; callers save the (possibly new) one back so long-term access keeps working. */
    fun refreshAccessToken(transport: Transport, clientId: String, refreshToken: String): TokenResult {
        val json = postToken(transport, form(
            "client_id" to clientId, "grant_type" to "refresh_token", "refresh_token" to refreshToken, "scope" to SCOPES
        ))
        val access = json.optString("access_token")
        val refresh = json.optString("refresh_token").ifBlank { refreshToken }
        if (access.isBlank()) throw MicrosoftAuthException("Microsoft did not return a usable token")
        return TokenResult(access, refresh, emailFromIdToken(json.optString("id_token")))
    }

    private fun postToken(transport: Transport, body: String): JSONObject {
        val res = transport.send("POST", TOKEN_URL, mapOf("Content-Type" to "application/x-www-form-urlencoded"), body)
        val json = try { JSONObject(res.body) } catch (e: Exception) { JSONObject() }
        if (res.code !in 200..299) {
            val msg = json.optString("error_description").ifBlank { json.optString("error") }
                .ifBlank { "Microsoft sign-in failed (HTTP ${res.code})" }
            DebugLog.log("microsoft token exchange -> HTTP ${res.code}, error: ${msg.take(160)}")
            throw MicrosoftAuthException(msg.substringBefore("\r\n"))
        }
        return json
    }

    /** Pulls "email" (falling back to "preferred_username") out of the ID token's JWT payload without a
     *  JWT library -- it's just base64url-encoded JSON in the middle segment. */
    private fun emailFromIdToken(idToken: String): String {
        if (idToken.isBlank()) return ""
        return try {
            val payload = idToken.split(".").getOrNull(1) ?: return ""
            val padded = payload.padEnd(payload.length + (4 - payload.length % 4) % 4, '=')
            val decoded = String(Base64.getUrlDecoder().decode(padded), Charsets.UTF_8)
            val json = JSONObject(decoded)
            json.optString("email").ifBlank { json.optString("preferred_username") }
        } catch (e: Exception) {
            ""
        }
    }

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")
    private fun form(vararg pairs: Pair<String, String>): String =
        pairs.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }
}
