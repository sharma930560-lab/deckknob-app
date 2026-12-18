package com.deckknob.app.network

import com.deckknob.app.data.session.SessionManager
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthInterceptor @Inject constructor(
    private val sessionManager: SessionManager
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()
        
        // Skip auth for login/register/check-username
        val path = originalRequest.url.encodedPath
        if (path.contains("api/token/") || path.contains("api/users/register/") || path.contains("api/auth/check-username/")) {
            return chain.proceed(originalRequest)
        }

        // Blocking call to get token from DataStore flow
        val session = runBlocking { sessionManager.activeSession.firstOrNull() }
        val token = session?.accessToken

        val builder = originalRequest.newBuilder()
        if (!token.isNullOrEmpty()) {
            builder.header("Authorization", "Bearer $token")
        } else {
            val fbToken = try {
                val user = FirebaseAuth.getInstance().currentUser
                if (user != null) {
                    Tasks.await(user.getIdToken(false), 3, TimeUnit.SECONDS)?.token
                } else null
            } catch (_: Exception) {
                null
            }
            if (!fbToken.isNullOrEmpty()) {
                builder.header("X-Firebase-Auth", fbToken)
            }
        }

        return chain.proceed(builder.build())
    }
}
