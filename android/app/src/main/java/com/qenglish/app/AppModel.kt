package com.qenglish.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Who the app is, in one place.
 *
 * Screens used to work this out for themselves from a boolean that starts false, so every screen
 * that read it before the session was restored decided the learner had no account and rendered
 * signed-out copy - "no account needed" on Today, the packaged copy on Learn. Restoring is a
 * state of its own, and while the app is in it no screen may say anything about the account.
 */
enum class Session { Restoring, SignedIn, SignedOut }

data class AppState(
    val ready: Boolean = false,
    val signedIn: Boolean = false,
    val busy: Boolean = false,
    val error: String = "",
    val note: String = "",
    val arabic: Boolean = false,
    val theme: String = "system",
) {
    /** The single answer every screen should read instead of guessing from [signedIn]. */
    val session: Session
        get() =
            when {
                !ready -> Session.Restoring
                signedIn -> Session.SignedIn
                else -> Session.SignedOut
            }
}

@HiltViewModel
class AppModel @Inject constructor(val repo: Repository) : ViewModel() {
    private val mutable = MutableStateFlow(AppState())
    val state = mutable.asStateFlow()

    init {
        viewModelScope.launch {
            val ok = repo.restore()
            mutable.value =
                AppState(
                    ready = true,
                    signedIn = ok,
                    arabic = repo.setting("language") == "ar",
                    theme = repo.setting("theme", "system"),
                )
        }
    }

    fun launch(block: suspend () -> Unit) {
        if (mutable.value.busy) return
        mutable.value = mutable.value.copy(busy = true, error = "", note = "")
        viewModelScope.launch {
            try {
                block()
            } catch (e: SignedOut) {
                // No account on this phone is a normal state, not an error to show him.
            } catch (e: SessionExpired) {
                sessionEnded()
            } catch (e: Exception) {
                mutable.value =
                    mutable.value.copy(
                        error =
                            if (e is java.io.IOException)
                                "Cannot connect. Check your internet and retry. Free hosting may take a minute to wake up."
                            else e.message ?: "Something went wrong. Retry."
                    )
            } finally {
                mutable.value = mutable.value.copy(busy = false)
            }
        }
    }

    // Independent read-only panels must not be dropped while their parent loads.
    // User commands still use launch(), preserving the existing busy guard.
    fun read(block: suspend () -> Unit) {
        viewModelScope.launch {
            try { block() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: SignedOut) { /* the screen has its own local fallback */ }
            catch (e: SessionExpired) { sessionEnded() }
            catch (e: Exception) {
                mutable.value = mutable.value.copy(error =
                    if (e is java.io.IOException) "Cannot connect. Check your internet and retry. Free hosting may take a minute to wake up."
                    else e.message ?: "Something went wrong. Retry.")
            }
        }
    }

    fun note(text: String) {
        mutable.value = mutable.value.copy(note = text)
    }

    /**
     * The session ended on the server's side. Say it once, in his language, and let the screens
     * carry on with what is on this phone: the stored session is already gone, so the next read
     * comes from the local copy instead of failing on every screen with the server's own words.
     */
    private fun sessionEnded() {
        val now = mutable.value
        mutable.value =
            now.copy(
                signedIn = false,
                error = "",
                note =
                    if (now.arabic) "جلستك انتهت. ادخل تاني للمزامنة."
                    else "Your session ended. Sign in again to sync.",
            )
    }

    fun login(email: String, password: String) = launch {
        // The token is the sign-in. A profile fetch that fails afterwards is a slow server, not a
        // failed login: treating it as one left a learner signed in on the server and signed out
        // on his own phone, looking at "no account needed".
        repo.login(email, password)
        mutable.value = mutable.value.copy(signedIn = true)
        runCatching { repo.get("me/profile") }
    }

    fun logout() = launch {
        repo.logout()
        // Signing out is not a reset: the phone's own work, language and theme stay.
        val now = mutable.value
        mutable.value = AppState(ready = true, signedIn = false, arabic = now.arabic, theme = now.theme)
    }

    fun language(ar: Boolean) = launch {
        repo.saveSetting("language", if (ar) "ar" else "en")
        mutable.value = mutable.value.copy(arabic = ar)
    }

    fun theme(t: String) = launch {
        repo.saveSetting("theme", t)
        mutable.value = mutable.value.copy(theme = t)
    }

    fun sync() = launch {
        if (!repo.signedIn) {
            note("Sign in from Settings to sync with your account.")
            return@launch
        }
        val n = repo.sync()
        note("Synced $n saved answers.")
    }
}
