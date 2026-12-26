package com.thangkieu.purrpet.data

import android.accounts.Account
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Asks Google Play services for Drive access. */
class DriveAccess(private val context: Context) : Access {
    override suspend fun authorize(email: String?, pick: Boolean): DriveAuth = try {
        val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(DriveApi.SCOPE)))
        // Always the account you connected, so your pets never go to another one.
        if (pick) request.setPrompt(AuthorizationRequest.Prompt.SELECT_ACCOUNT) else if (email != null) request.setAccount(Account(email, "com.google"))
        val result: AuthorizationResult = Identity.getAuthorizationClient(context).authorize(request.build()).await()
        val ask = result.pendingIntent
        if (result.hasResolution() && ask != null) DriveAuth.NeedsYou(ask) else token(result)
    } catch (e: CancellationException) {
        throw e
    } catch (e: ApiException) {
        DriveAuth.Failed(explain(e))
    } catch (e: Exception) {
        DriveAuth.Failed("Purr Pet couldn't reach Google. Check your connection and try again.")
    }

    override suspend fun forget(token: String) {
        runCatching { Identity.getAuthorizationClient(context).clearToken(ClearTokenRequest.builder().setToken(token).build()).await() }
    }

    /** Reads the answer from Google's permission screen. */
    fun answer(data: Intent?): DriveAuth = try {
        if (data == null) DriveAuth.Failed(NOT_CONNECTED) else token(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data))
    } catch (e: ApiException) {
        DriveAuth.Failed(explain(e))
    }

    private fun token(result: AuthorizationResult): DriveAuth =
        result.accessToken?.let { DriveAuth.Token(it) } ?: DriveAuth.Failed("Google didn't give Purr Pet access to Drive. Try again.")

    private fun explain(e: ApiException): String = when (e.statusCode) {
        CommonStatusCodes.DEVELOPER_ERROR -> "Google Drive isn't set up for Purr Pet yet (Google's code 10)."
        CommonStatusCodes.CANCELED, 12501 -> NOT_CONNECTED
        CommonStatusCodes.NETWORK_ERROR -> "Purr Pet couldn't reach Google. Check your connection and try again."
        else -> "Purr Pet couldn't connect to Google Drive (Google's code ${e.statusCode})."
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
        addOnSuccessListener { c.resume(it) }
        addOnFailureListener { c.resumeWithException(it) }
        addOnCanceledListener { c.cancel() }
    }

    private companion object {
        const val NOT_CONNECTED = "Google said no, or its screen was closed. Nothing has changed."
    }
}
