package com.qenglish.app

import android.app.Application
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import dagger.hilt.android.HiltAndroidApp
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.HeaderMap
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Url

@HiltAndroidApp
class QEnglishApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // So a crash on his phone leaves something we can read, instead of the app just closing.
        CrashLog.install(this)
    }
}

val Context.store by preferencesDataStore("qenglish")

fun obj(vararg pairs: Pair<String, Any?>) =
    JSONObject().apply { pairs.forEach { put(it.first, it.second ?: JSONObject.NULL) } }

fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

fun JSONArray.strings(): List<String> = (0 until length()).map { optString(it) }

fun JSONObject.s(key: String) = optString(key, "").takeUnless { it == "null" } ?: ""

fun JSONObject.o(key: String) = optJSONObject(key) ?: JSONObject()

fun JSONObject.a(key: String) = optJSONArray(key) ?: JSONArray()

fun String.human() = replace('_', ' ').replaceFirstChar { it.uppercase() }

class ApiFailure(val code: Int, message: String, val body: String = "") : Exception(message)

/**
 * The device has no account signed in. Everything on the phone keeps working; the account-only
 * calls say so plainly instead of pretending the server is down.
 */
class SignedOut : Exception("Sign in from Settings to sync with your account.")

/**
 * The saved session cannot be used any more: the server refused the refresh token because it was
 * revoked, already used, or unknown. That is not a network failure and not the learner's mistake,
 * so it ends the session cleanly instead of showing the server's own sentence on every screen.
 */
/** The server refused this session. Carries the status that refused it, so a caller can tell a
 *  401 apart from a 403 without guessing; the message the learner sees is unchanged. */
class SessionExpired(val code: Int = 401) : Exception("Your session ended. Sign in again to sync.")

interface Wire {
    @retrofit2.http.DELETE
    suspend fun delete(@Url path:String,@HeaderMap headers:Map<String,String>):retrofit2.Response<ResponseBody>
    @GET
    suspend fun get(
        @Url path: String,
        @HeaderMap headers: Map<String, String>,
    ): retrofit2.Response<ResponseBody>

    @POST
    suspend fun post(
        @Url path: String,
        @HeaderMap headers: Map<String, String>,
        @Body body: RequestBody,
    ): retrofit2.Response<ResponseBody>

    @PUT
    suspend fun put(
        @Url path: String,
        @HeaderMap headers: Map<String, String>,
        @Body body: RequestBody,
    ): retrofit2.Response<ResponseBody>
}

@Entity(tableName = "cache", primaryKeys = ["owner", "path"])
data class Cached(
    val owner: String,
    val path: String,
    val body: String,
    val saved: Long = System.currentTimeMillis(),
)

@Entity(tableName = "pending")
data class Pending(
    @PrimaryKey val id: String,
    val owner: String,
    val path: String,
    val body: String,
)

@Dao
interface LocalDao {
    @Query("SELECT * FROM cache WHERE owner=:owner AND path=:path LIMIT 1")
    suspend fun cached(owner: String, path: String): Cached?

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun save(c: Cached)

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun enqueue(p: Pending)

    @Query("SELECT * FROM pending WHERE owner=:owner ORDER BY rowid")
    suspend fun pending(owner: String): List<Pending>

    @Query("DELETE FROM pending WHERE id=:id") suspend fun remove(id: String)

    @Query("SELECT * FROM cache WHERE owner=:owner")
    suspend fun all(owner: String): List<Cached>

    @Query("DELETE FROM cache") suspend fun clearCache()

    @Query("DELETE FROM pending") suspend fun clearPending()
}

@Database(entities = [Cached::class, Pending::class], version = 1, exportSchema = false)
abstract class LocalDb : RoomDatabase() {
    abstract fun dao(): LocalDao
}

/** Encrypts the saved session with the device keystore. Open so a test can stand in for it. */
open class SessionCipher {
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("qenglish-session", null) as? SecretKey)?.let {
            return it
        }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply {
                init(
                    KeyGenParameterSpec.Builder(
                            "qenglish-session",
                            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                        )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build()
                )
            }
            .generateKey()
    }

    open fun encrypt(text: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(c.iv + c.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    open fun decrypt(text: String): String {
        val b = Base64.decode(text, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b.copyOfRange(0, 12)))
        return String(c.doFinal(b.copyOfRange(12, b.size)))
    }
}

@Singleton
class Repository
@Inject
constructor(@dagger.hilt.android.qualifiers.ApplicationContext private val context: Context) {
    companion object {
        // Set at build time: -PapiBase overrides it, and the default is the production service.
        val API = BuildConfig.API_BASE
        const val AUTH = "https://xduwtuqoavzthltcodmw.supabase.co/"
        const val PUBLIC_KEY = "sb_publishable_U8bUrvqpg6t4_8DvR1P7FA_9tuW81K8"
    }

    private val client =
        OkHttpClient.Builder()
            .connectTimeout(35, TimeUnit.SECONDS)
            .readTimeout(150, TimeUnit.SECONDS)
            .callTimeout(170, TimeUnit.SECONDS)
            .build()
    private val wire =
        Retrofit.Builder().baseUrl(API).client(client).build().create(Wire::class.java)
    private val auth =
        Retrofit.Builder().baseUrl(AUTH).client(client).build().create(Wire::class.java)
    private val packagedCourse = PackagedCourse(context)
    private val db = Room.databaseBuilder(context, LocalDb::class.java, "learning.db").build()
    private val dao = db.dao()
    private val cipher = SessionCipher()
    private val mutex = Mutex()
    private var session: JSONObject? = null
    var owner = ""
        private set

    /** True when a QEnglish account is signed in. The app works without one. */
    var signedIn = false

    /**
     * True once the server refused this device's session (401/403). While it is set the packaged
     * course is not offered in place of an answer: a refused session has to surface as "sign in
     * again", not as content that looks fresh. The learner's own saved copy is still served, so an
     * expired session never costs him what is already on his phone.
     */
    @Volatile var sessionRefused = false
        private set

    /**
     * The profile this device uses when nobody is signed in. Every draft, cache row and saved
     * answer is keyed by an owner id, so a local owner id gives signed-out use the same storage
     * the account had, without a server.
     */
    suspend fun localOwner(): String {
        val existing = setting("local_owner")
        if (existing.isNotEmpty()) return existing
        val id = "local-" + UUID.randomUUID()
        saveSetting("local_owner", id)
        return id
    }

    /** Copy one profile's saved rows into another where the second has nothing for that path. */
    private suspend fun copyMissing(from: String, to: String) {
        if (from.isEmpty() || to.isEmpty() || from == to) return
        dao.all(from).forEach { row -> if (dao.cached(to, row.path) == null) dao.save(Cached(to, row.path, row.body, row.saved)) }
    }

    /**
     * Where a setting is read and written. The device's own preferences store by default; tests
     * replace it to describe a device whose store answers at once, because the store is created
     * per application instance and a second one on the same file waits for the first one's lock.
     */
    internal var settingsRead: suspend (key: String, default: String) -> String = { key, default ->
        context.store.data.first()[stringPreferencesKey(key)] ?: default
    }

    internal var settingsWrite: suspend (key: String, value: String) -> Unit = { key, value ->
        context.store.edit { it[stringPreferencesKey(key)] = value }
    }

    suspend fun setting(key: String, default: String = ""): String = settingsRead(key, default)

    suspend fun saveSetting(key: String, value: String) {
        settingsWrite(key, value)
    }

    private suspend fun storeSession(s: JSONObject) {
        s.put("expires_local", System.currentTimeMillis() + s.optLong("expires_in", 3600) * 1000)
        session = s
        owner = s.o("user").s("id")
        saveSetting("session", cipher.encrypt(s.toString()))
    }

    /**
     * Opens the app. A saved session is restored when there is one, and this device's own profile
     * is used when there is not, so first use is never blocked by an account step. An existing
     * signed-in install keeps its owner id, so every draft and cached row it already has still
     * resolves, and the same rows are copied into the local profile so nothing is orphaned if the
     * session later expires or the account is signed out.
     */
    suspend fun restore(): Boolean {
        val local = localOwner()
        owner = local
        signedIn = false
        try {
            val raw = setting("session")
            if (raw.isNotEmpty()) {
                val saved = JSONObject(cipher.decrypt(raw))
                val account = saved.o("user").s("id")
                if (account.isNotEmpty()) {
                    session = saved
                    owner = account
                    signedIn = true; sessionRefused = false
                }
            }
        } catch (e: Exception) {
            session = null
            owner = local
            signedIn = false
            saveSetting("session", "")
        }
        if (signedIn) copyMissing(owner, local)
        return signedIn
    }

    private fun decode(r: retrofit2.Response<ResponseBody>): String {
        val text = (if (r.isSuccessful) r.body() else r.errorBody())?.string() ?: "{}"
        if (!r.isSuccessful) {
            val j = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
            throw ApiFailure(
                r.code(),
                j.s("detail")
                    .ifEmpty { j.s("msg") }
                    .ifEmpty { j.s("error_description") }
                    // An HTTP status is our vocabulary, not the learner's.
                    .ifEmpty { "Something went wrong. Please try again." },
                // The body carries the reason a caller can act on (`code`), which is not the same
                // thing as the sentence meant for a person.
                text,
            )
        }
        return text
    }

    suspend fun login(email: String, password: String) {
        val body = obj("email" to email.trim(), "password" to password)
        val s =
            JSONObject(
                decode(
                    auth.post(
                        "auth/v1/token?grant_type=password",
                        mapOf("apikey" to PUBLIC_KEY),
                        body.toString().toRequestBody("application/json".toMediaType()),
                    )
                )
            )
        storeSession(s)
        signedIn = true; sessionRefused = false
        // Work done on this phone before signing in belongs to him too.
        setting("local_owner").takeIf { it.isNotEmpty() }?.let { copyMissing(it, owner) }
    }

    private suspend fun token(): String =
        mutex.withLock {
            val s = session ?: throw SignedOut()
            if (System.currentTimeMillis() > s.optLong("expires_local") - 60000) {
                val refreshed =
                    try {
                        JSONObject(
                            decode(
                                auth.post(
                                    "auth/v1/token?grant_type=refresh_token",
                                    mapOf("apikey" to PUBLIC_KEY),
                                    obj("refresh_token" to s.s("refresh_token"))
                                        .toString()
                                        .toRequestBody("application/json".toMediaType()),
                                )
                            )
                        )
                    } catch (e: ApiFailure) {
                        // A 400 or 401 here is the server saying this session is finished, not a
                        // request he can retry. Keeping the dead token meant the same server
                        // sentence appeared on every screen and nothing ever offered a way out.
                        if (e.code == 400 || e.code == 401) {
                            endSession()
                            sessionRefused = true; throw SessionExpired(e.code)
                        }
                        throw e
                    }
                storeSession(refreshed)
            }
            session!!.s("access_token")
        }

    /**
     * Ends the session and keeps everything he did on this phone. The local profile already holds
     * a copy of every draft and cached row, so the app carries on signed out.
     */
    private suspend fun endSession() {
        val local = localOwner()
        copyMissing(owner, local)
        session = null
        signedIn = false
        owner = local
        saveSetting("session", "")
    }

    /**
     * Signing out stops the sync. It does not delete what he did on this phone: the local profile
     * already holds a copy of every draft and cached row, so the app carries on signed out.
     */
    suspend fun logout() {
        DailyReminder.disable(context)
        endSession()
    }

    /** A 401 on any signed call means the session is over, not that this one request was wrong. */
    private suspend fun <T> signedCall(block: suspend () -> T): T =
        try {
            block()
        } catch (e: ApiFailure) {
            if (e.code == 401) {
                endSession()
                sessionRefused = true; throw SessionExpired(e.code)
            }
            throw e
        }

    suspend fun get(path: String): String =
        signedCall { decode(wire.get(path, mapOf("Authorization" to "Bearer ${token()}"))) }

    suspend fun post(path: String, body: JSONObject = JSONObject()): String =
        signedCall {
            decode(
                wire.post(
                    path,
                    mapOf("Authorization" to "Bearer ${token()}"),
                    body.toString().toRequestBody("application/json".toMediaType()),
                )
            )
        }

    suspend fun delete(path: String): String =
        signedCall { decode(wire.delete(path, mapOf("Authorization" to "Bearer ${token()}"))) }

    suspend fun put(path: String, body: JSONObject): String =
        signedCall {
            decode(
                wire.put(
                    path,
                    mapOf("Authorization" to "Bearer ${token()}"),
                    body.toString().toRequestBody("application/json".toMediaType()),
                )
            )
        }

    /**
     * The course that ships inside the app, read straight from the bundle: no network, no session.
     * Today uses it so a learner always has one thing waiting, even before he has an account.
     */
    suspend fun bundled(path: String): String? = withContext(Dispatchers.IO) { packagedCourse.read(path) }

    /**
     * Why a read came back with a body, so a screen can tell an answer from a fallback.
     *
     * A read that returns the copy on this phone, or the copy inside the app, is not one
     * situation, and a single boolean made it look like one. Three of them shared that boolean:
     * signed out before the session is restored, a signed-in fetch that failed, and a signed-in
     * fetch that fell back to the packaged course. Only the failures are worth telling a learner
     * about; the first is the ordinary state of a screen drawn before the account is known. Folding
     * it in printed "your progress could not be loaded" over a library that had not failed,
     * whenever the account's answer was slower than the first frame.
     */
    enum class ReadSource {
        /** The account answered. */
        SERVER,
        /** Signed in, the fetch was attempted and failed; this phone's saved copy is shown. */
        SAVED_COPY,
        /** Signed in, the fetch was attempted and failed; the copy inside the app is shown. */
        BUNDLED_COPY,
        /** No session yet: nothing was asked, so nothing failed. */
        SIGNED_OUT;

        /** True only when a fetch was attempted while signed in and it did not come back. */
        val failed: Boolean
            get() = this == SAVED_COPY || this == BUNDLED_COPY
    }

    /**
     * A read's body and where it came from. [cacheGet] keeps the older shape for the screens that
     * only need "is this the fresh copy"; a screen that reports a failure has to ask this instead,
     * because "not fresh" is not the same as "failed".
     */
    suspend fun cacheRead(path: String): Pair<String, ReadSource> {
        if (!signedIn) {
            dao.cached(owner, path)?.let { return it.body to ReadSource.SIGNED_OUT }
            if (!sessionRefused) withContext(Dispatchers.IO) { packagedCourse.read(path) }?.let { return it to ReadSource.SIGNED_OUT }
            throw SignedOut()
        }
        try {
            val s = get(path)
            dao.save(Cached(owner, path, s))
            return s to ReadSource.SERVER
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (e is ApiFailure && e.code in 400..499) throw e
            // The session is over: the app has to hear it once so it can say so and carry on
            // with what is on this phone, instead of quietly pretending to be signed in.
            if (e is SessionExpired) throw e
            val old = dao.cached(owner, path)
            if(old!=null) return old.body to ReadSource.SAVED_COPY
            val bundled=withContext(Dispatchers.IO) {packagedCourse.read(path)}
            if(bundled!=null) return bundled to ReadSource.BUNDLED_COPY
            throw e
        }
    }

    /** The body, and whether it is not the fresh copy. Prefer [cacheRead] when the reason matters. */
    suspend fun cacheGet(path: String): Pair<String, Boolean> {
        val (body, source) = cacheRead(path)
        return body to (source != ReadSource.SERVER)
    }

    /**
     * How long the app keeps trying a server that may be booting. A free Render instance
     * needs about 30 s to answer after it has slept, so the saved copy stays on screen
     * while the app keeps retrying for this long before it gives up.
     */
    var coldStartBudgetMs = 40_000L

    /** How long one cold-start attempt may take before the next one starts. */
    var coldStartAttemptMs = 8_000L

    /** Clock behind the cold-start loop. Tests replace it to simulate a slow boot. */
    internal var coldStartClock: () -> Long = { System.currentTimeMillis() }

    /** Pause between cold-start attempts. Tests replace it so a simulated boot costs no real time. */
    internal var coldStartPause: suspend (Long) -> Unit = { delay(it) }

    /**
     * Whether the device itself has a network right now.
     *
     * The app has two different failures that used to read the same on screen: the learner is
     * offline, or the learner is online and the server did not answer (a cold start on the free
     * tier, a 5xx, a timeout). Both fall back to the copy built into the app, but only one of
     * them is the learner's connection, so the screen asks this before it says "offline".
     * Tests replace it to describe the device they are simulating.
     */
    var networkAvailable: () -> Boolean = { deviceHasNetwork() }

    private fun deviceHasNetwork(): Boolean =
        runCatching {
            val cm =
                context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE)
                    as? android.net.ConnectivityManager
                    ?: return@runCatching true
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return@runCatching false
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(true)

    private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * One refresh in flight per path, and everyone who asked for it while it runs.
     *
     * A learner can tap Refresh while the app is already fetching that path. Dropping that call -
     * returning without attaching it to anything - made the tap look ignored, and a screen that
     * had just reset its flags for the new ask never heard how the work it asked for ended. Joining
     * the running job gives the second caller the same outcome, with no second request for the
     * same path.
     */
    private class RefreshRun {
        var job: Job? = null
        val fresh = mutableListOf<(String) -> Unit>()
        val failed = mutableListOf<() -> Unit>()
    }
    private val refreshing = HashMap<String, RefreshRun>()
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    /** Screen state belongs on the main thread; the retry loop runs on a worker. */
    private fun onMain(block: () -> Unit) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) block()
        else mainHandler.post(block)
    }
    private val wakingNote = "\u0628\u0635\u062d\u0651\u064a \u0627\u0644\u0633\u064a\u0631\u0641\u0631\u2026"

    private suspend fun savedCopy(path: String): String? =
        dao.cached(owner, path)?.body
            ?: withContext(Dispatchers.IO) { packagedCourse.read(path) }

    /**
     * Attempts inside the cold-start budget. Returns the fresh body and clears the waking
     * note, or throws the last failure once the budget is spent. A 4xx answer is final.
     */
    private suspend fun fetchWithinBudget(path: String, onWake: (String) -> Unit): String {
        val start = coldStartClock()
        var attempts = 0
        var failure: Exception? = null
        while (true) {
            val left = coldStartBudgetMs - (coldStartClock() - start)
            if (left <= 0) break
            val window = minOf(coldStartAttemptMs, left)
            try {
                val body = withTimeoutOrNull(window) { get(path) }
                if (body != null) {
                    dao.save(Cached(owner, path, body))
                    onWake("")
                    return body
                }
                failure = java.io.IOException("No answer in ${window}ms")
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiFailure) {
                if (e.code in 400..499) {
                    onWake("")
                    throw e
                }
                failure = e
            } catch (e: Exception) {
                failure = e
            }
            attempts++
            if (attempts == 1) onWake(wakingNote)
            if (coldStartClock() - start >= coldStartBudgetMs) break
            coldStartPause(if (attempts <= 2) 1_500L else 3_000L)
        }
        onWake("")
        throw failure ?: java.io.IOException("No connection")
    }

    /**
     * Keeps trying behind the painted saved copy and hands the fresh copy over when it lands.
     * [onFailed] is told only when the trying is over and it really failed: the same split
     * [ReadSource.failed] makes for a plain read. A 4xx answer and an ended session are answers,
     * not a connection that never came back, so neither is reported as a failure here.
     */
    private fun refreshInBackground(
        path: String,
        onWake: (String) -> Unit,
        onFresh: (String) -> Unit,
        onFailed: () -> Unit = {},
    ) {
        synchronized(refreshing) {
            val running = refreshing[path]
            if (running?.job?.isActive == true) {
                // This path is already being fetched: join that work instead of starting a second
                // request for it, and hear its outcome like the caller that started it.
                running.fresh.add(onFresh)
                running.failed.add(onFailed)
                return
            }
            val run = RefreshRun()
            refreshing[path] = run
            run.job =
                refreshScope.launch {
                    try {
                        val body = fetchWithinBudget(path) { note -> onMain { onWake(note) } }
                        val joined = synchronized(refreshing) { run.fresh.toList() }
                        onMain {
                            onFresh(body)
                            joined.forEach { it(body) }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // The saved copy stays on screen. Until this moment the refresh was still
                        // running, which is not a failure and must not be described as one.
                        if (e !is SessionExpired && !(e is ApiFailure && e.code in 400..499)) {
                            val joined = synchronized(refreshing) { run.failed.toList() }
                            onMain {
                                onFailed()
                                joined.forEach { it() }
                            }
                        }
                    } finally {
                        // Only this run's entry: a newer run for the same path may have replaced it
                        // while this one was finishing, and removing that would lose its callers.
                        synchronized(refreshing) {
                            if (refreshing[path] === run) refreshing.remove(path)
                        }
                    }
                }
        }
    }

    /**
     * Cold-open read for screens that must open while the free server is asleep.
     * A saved copy is painted at once; the app keeps trying in the background for
     * [coldStartBudgetMs] and hands over the fresh copy when it lands. Only a path
     * with no saved copy at all can fail, and only after that budget is spent.
     */
    suspend fun cacheGetWaking(
        path: String,
        onWake: (String) -> Unit,
        onFresh: (String) -> Unit = {},
    ): Pair<String, Boolean> = cacheGetWaking(path, onWake, onFresh) {}

    /**
     * As above, for a screen that reports a failure. The second value says only "this is the
     * saved copy and a refresh is running"; it is true on the healthy path of every open while
     * the server wakes, so it cannot carry the offline sentence. [onFailed] is the failure
     * signal: it fires once, after the cold-start budget is spent without an answer, and never
     * while the refresh is still trying. Signed out nothing is attempted, so it never fires.
     */
    suspend fun cacheGetWaking(
        path: String,
        onWake: (String) -> Unit,
        onFresh: (String) -> Unit,
        onFailed: () -> Unit,
    ): Pair<String, Boolean> {
        // Signed out there is nothing to wake: waiting on a call that cannot succeed would leave
        // the first-run screen saying "reading" for the whole cold-start budget.
        if (!signedIn) {
            dao.cached(owner, path)?.let { return it.body to true }
            if (!sessionRefused) withContext(Dispatchers.IO) { packagedCourse.read(path) }?.let { return it to true }
            throw SignedOut()
        }
        val saved = savedCopy(path)
        if (saved != null) {
            refreshInBackground(path, onWake, onFresh, onFailed)
            return saved to true
        }
        return fetchWithinBudget(path, onWake) to false
    }

    suspend fun draft(key: String) = dao.cached(owner, "draft:$key")?.body ?: ""

    suspend fun draft(key: String, text: String) {
        dao.save(Cached(owner, "draft:$key", text))
    }

    suspend fun lessonAnswer(path: String, option: Int): String {
        val id = UUID.randomUUID().toString()
        val b = obj("option" to option, "client_id" to id).toString()
        dao.enqueue(Pending(id, owner, path, b))
        try {
            val s = post(path, JSONObject(b))
            dao.remove(id)
            return s
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (e is ApiFailure && e.code in 400..499) {
                dao.remove(id)
                throw e
            }
            return obj("queued" to true).toString()
        }
    }

    /** The UUID/payload remain unchanged until server acknowledgement. No AI. */
    suspend fun practiceAttempt(body: JSONObject): String {
        val id = body.getString("client_id")
        val path = "practice/attempts"
        dao.enqueue(Pending(id, owner, path, body.toString()))
        try {
            val result = post(path, body)
            dao.remove(id)
            return result
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (e is ApiFailure && e.code in 400..499) {
                dao.remove(id)
                throw e
            }
            return obj("queued" to true).toString()
        }
    }

    suspend fun sync(): Int {
        if (!signedIn) return 0
        return drainQueue(dao, owner) { p -> post(p.path, JSONObject(p.body)) }
    }

    suspend fun queued() = dao.pending(owner).size

    /**
     * Finishing on the phone, with no account and no server.
     *
     * The lesson is marked complete in the copy stored on this phone, with the moment it was
     * finished, and the completion is queued under a fixed id so finishing twice cannot queue two
     * sends. The completion state is stored exactly as the caller passes it: a lesson closed as
     * needs-review stays needs-review on this phone, never rewritten as a plain completion, so
     * the retry queue and the library keep telling the truth about it. The queue drains on
     * sign-in. The server's `lessons/{id}/complete` sets a state rather
     * than adding a row, so a send repeated after the app was killed mid-queue cannot count twice
     * either.
     */
    suspend fun completeLessonLocally(id: String, completionState: String = "complete"): JSONObject =
        withContext(Dispatchers.IO) {
            val path = "lessons/$id"
            val current = dao.cached(owner, path)?.body ?: packagedCourse.read(path) ?: "{}"
            val j = runCatching { JSONObject(current) }.getOrDefault(JSONObject())
            j.put("completed", true)
            j.put("completion_state", completionState)
            j.put("completed_local_at", System.currentTimeMillis())
            dao.save(Cached(owner, path, j.toString()))
            dao.enqueue(Pending("complete:$id", owner, "$path/complete", "{}"))
            j
        }

    /**
     * What he finished on this phone, in the shape the screens already read: a streak and one entry
     * per day, the same two figures the server sends.
     *
     * Every completion made on this phone stays in here, drained or not. The screens merge these
     * days with the account's days as a set of dates, so a day that is in both is still one day -
     * and a day the server has not caught up with yet cannot disappear from the count in the
     * meantime. Removing drained days here is what would make the number drop to zero for a moment
     * after signing in, which reads as his work vanishing.
     */
    suspend fun localProgress(): JSONObject = withContext(Dispatchers.IO) {
        // Signed in, a lesson the account already records as completed is the account's to count.
        // The queued completion is timestamped when the queue drains, not when he finished, so a
        // lesson finished at 23:00 and sent the next morning is two different dates on the two
        // sides; keeping the phone's copy of a lesson the account already has would count that one
        // lesson on two days. It is dropped only once the account's own figures show activity, so
        // the count cannot dip while the account's answer is still the empty one.
        val accountCounts =
            signedIn && runCatching {
                JSONObject(dao.cached(owner, "analytics")?.body ?: "{}").a("activity").objects()
                    .any { it.optInt("actions") > 0 }
            }.getOrDefault(false)
        val confirmed =
            if (accountCounts) runCatching {
                JSONArray(dao.cached(owner, "lessons")?.body ?: "[]").objects()
                    .filter { it.optBoolean("completed") }
                    .map { it.s("id") }
                    .toSet()
            }.getOrDefault(emptySet()) else emptySet()
        val days = HashMap<String, Int>()
        for (row in dao.all(owner)) {
            if (!row.path.startsWith("lessons/")) continue
            if (row.path.removePrefix("lessons/") in confirmed) continue
            val j = runCatching { JSONObject(row.body) }.getOrNull() ?: continue
            if (!j.optBoolean("completed")) continue
            val at = j.optLong("completed_local_at", 0L)
            if (at <= 0L) continue
            val day =
                java.time.Instant.ofEpochMilli(at)
                    .atZone(java.time.ZoneId.systemDefault())
                    .toLocalDate()
                    .toString()
            days[day] = (days[day] ?: 0) + 1
        }
        val activity = org.json.JSONArray()
        days.toSortedMap().forEach { (day, n) ->
            activity.put(JSONObject().put("date", day).put("actions", n))
        }
        JSONObject().put("streak", localStreak(days.keys)).put("activity", activity)
    }

    /**
     * Test seam: write a cache row directly, so a test can describe what is on the phone without a
     * server. The same seam style as [networkAvailable] and [coldStartClock].
     */
    internal suspend fun saveCachedForTest(path: String, body: String) {
        dao.save(Cached(owner, path, body))
    }

    /** Consecutive days ending today (or yesterday, so a morning open still shows yesterday's run). */
    private fun localStreak(days: Set<String>): Int {
        if (days.isEmpty()) return 0
        var day = java.time.LocalDate.now()
        if (!days.contains(day.toString())) day = day.minusDays(1)
        var n = 0
        while (days.contains(day.toString())) {
            n++
            day = day.minusDays(1)
        }
        return n
    }

    suspend fun audio(path: String, file: java.io.File): JSONObject =
        JSONObject(
            decode(
                wire.post(
                    path,
                    mapOf("Authorization" to "Bearer ${token()}"),
                    file.readBytes().toRequestBody("audio/mp4".toMediaType()),
                )
            )
        )

    suspend fun synthesize(text: String, voice: String = "troy"): ByteArray {
        val r =
            wire.post(
                "speech/synthesize",
                mapOf("Authorization" to "Bearer ${token()}"),
                obj("text" to text, "voice" to voice)
                    .toString()
                    .toRequestBody("application/json".toMediaType()),
            )
        if (!r.isSuccessful) {
            r.errorBody()?.close()
            throw ApiFailure(r.code(), "Server voice unavailable")
        }
        return r.body()?.bytes() ?: throw java.io.IOException("Empty audio")
    }
}

/** Keep the original request ID and payload until server acknowledgement. */
suspend fun drainQueue(dao: LocalDao, owner: String, send: suspend (Pending) -> Unit): Int {
    var sent = 0
    for (p in dao.pending(owner)) {
        try {
            send(p)
            dao.remove(p.id)
            sent++
        } catch (e: ApiFailure) {
            val completion = p.path.startsWith("lessons/") && p.path.endsWith("/complete")
            // A refusal that will not change by trying again (4xx, other than a dead session) leaves
            // the queue so it cannot spin forever. It does not leave his count: the completion stays
            // in the lesson's copy on this phone, still counted, because he did the work. A network
            // failure or a 5xx is not a refusal - it stays queued and is sent again later.
            if (!completion || e.code !in 400..499 || e.code == 401 || e.code == 403) throw e
            val lessonPath = p.path.removeSuffix("/complete")
            val current = dao.cached(owner, lessonPath)?.body
            if (current != null) {
                val j = runCatching { JSONObject(current) }.getOrNull()
                if (j != null) {
                    j.put("completion_refused", e.code)
                    dao.save(Cached(owner, lessonPath, j.toString()))
                }
            }
            dao.remove(p.id)
        }
    }
    return sent
}
