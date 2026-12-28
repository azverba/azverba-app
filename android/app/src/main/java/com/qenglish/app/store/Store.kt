package com.qenglish.app.store

import org.json.JSONArray
import org.json.JSONObject

/**
 * The one store.
 *
 * Every document the app keeps on the phone goes through here: one envelope, one schema version,
 * one place where a migration happens, and one place where a document that will not parse is
 * recorded instead of being quietly thrown away. The nine feature stores keep their own field
 * mapping (that is their job) but they no longer write or read JSON envelopes by hand.
 *
 * A document on disk looks like `{"schema":2,"data":{...}}`. Anything without that envelope was
 * written by 0.30, 0.31 or 0.32, so it is handed to the codec's [Codec.migrate] and rewritten in
 * the new shape the first time it loads. That is the upgrade path that keeps his history.
 */

/** A parse that failed, kept so the app can show it instead of pretending there was no data. */
data class StoreProblem(val path: String, val version: Int, val reason: String)

/** What a load produced. [upgraded] says the document was older and should be written back. */
sealed class Load<out T> {
    data class Ok<T>(val value: T, val upgraded: Boolean = false) : Load<T>()

    /** Nothing stored yet: not a problem. */
    data class Empty<T>(val path: String) : Load<T>()

    /** Stored, but unreadable. The reason is on screen and in [StoreHealth]. */
    data class Broken<T>(val problem: StoreProblem) : Load<T>()
}

/** A typed document: how to read it, how to write it, and how to read the version before it. */
interface Codec<T> {
    val path: String

    /** The schema this codec writes. */
    val version: Int

    fun read(body: JSONObject): T

    fun write(value: T): JSONObject

    /** Reads a document written before the envelope existed (0.30 to 0.32). */
    fun migrate(legacy: JSONObject): T = read(legacy)

    /** A document that was stored as a bare JSON array, which 0.30 to 0.32 did for lists. */
    fun migrateArray(legacy: JSONArray): T = error("this document has no array form")
}

object Store {
    const val VERSION_KEY = "schema"
    const val BODY_KEY = "data"

    /** Wraps a value in the envelope. */
    fun <T> encode(codec: Codec<T>, value: T): String =
        JSONObject()
            .put(VERSION_KEY, codec.version)
            .put(BODY_KEY, codec.write(value))
            .toString()

    /**
     * Reads a document, upgrading a pre-envelope one on the way. A failure never looks like an
     * empty store: it comes back as [Load.Broken] and is recorded in [StoreHealth].
     */
    fun <T> decode(codec: Codec<T>, raw: String?): Load<T> {
        if (raw.isNullOrBlank()) return Load.Empty(codec.path)
        val root =
            runCatching { JSONObject(raw) }.getOrElse { notAnObject ->
                val legacyArray = runCatching { JSONArray(raw) }.getOrNull()
                    ?: return broken(codec, -1, "not JSON: ${notAnObject.message}")
                return runCatching { Load.Ok(codec.migrateArray(legacyArray), upgraded = true) }
                    .getOrElse { broken(codec, 0, "old format would not migrate: ${it.message}") }
            }
        val envelope = root.has(VERSION_KEY) && root.has(BODY_KEY)
        if (!envelope) {
            // Written by 0.30 to 0.32, before there was a version: migrate it.
            return runCatching { Load.Ok(codec.migrate(root), upgraded = true) }
                .getOrElse { broken(codec, 0, "old format would not migrate: ${it.message}") }
        }
        val version = root.optInt(VERSION_KEY, -1)
        if (version > codec.version)
            return broken(codec, version, "saved by a newer version of the app")
        val body = root.optJSONObject(BODY_KEY)
            ?: return broken(codec, version, "envelope has no object body")
        return runCatching { Load.Ok(codec.read(body), upgraded = version < codec.version) }
            .getOrElse { broken(codec, version, "could not be read: ${it.message}") }
    }

    /**
     * Reads through the caller's own storage, and writes the document back in the current shape
     * when it was saved by an older version, so the upgrade happens once and the old data is kept.
     */
    suspend fun <T> load(codec: Codec<T>, read: suspend () -> String, write: suspend (String) -> Unit): T? {
        val loaded = decode(codec, read())
        if (loaded is Load.Ok && loaded.upgraded) runCatching { write(encode(codec, loaded.value)) }
        return (loaded as? Load.Ok)?.value
    }

    private fun <T> broken(codec: Codec<T>, version: Int, reason: String): Load<T> {
        val problem = StoreProblem(codec.path, version, reason)
        StoreHealth.note(problem)
        return Load.Broken(problem)
    }
}

/**
 * Wraps a document's own field mapping in the versioned envelope. The mapping stays the codec's
 * job; the envelope, the version, the migration and the visible failure are this layer's job, so
 * every store in the app behaves the same way.
 */
object Legacy {
    /** The key a list document sits under inside the envelope. */
    const val ITEMS = "items"

    fun <T> codec(
        path: String,
        version: Int,
        parse: (String) -> T,
        encode: (T) -> String,
    ): Codec<T> =
        object : Codec<T> {
            override val path: String = path

            override val version: Int = version

            override fun read(body: JSONObject): T =
                parse(if (body.has(ITEMS)) body.getJSONArray(ITEMS).toString() else body.toString())

            override fun write(value: T): JSONObject {
                val text = encode(value).trim()
                // A document that is a list is wrapped so every envelope body is an object.
                return if (text.startsWith("[")) JSONObject().put(ITEMS, JSONArray(text)) else JSONObject(text)
            }

            override fun migrate(legacy: JSONObject): T = parse(legacy.toString())

            override fun migrateArray(legacy: JSONArray): T = parse(legacy.toString())
        }

    /** A codec's value, or the empty value when the document is missing or unreadable. */
    fun <T> valueOf(loaded: Load<T>, empty: T): T = when (loaded) {
        is Load.Ok -> loaded.value
        else -> empty
    }
}

/**
 * The list of documents that would not parse. A screen shows it, so a bad document is visible
 * instead of looking like an empty history.
 */
object StoreHealth {
    private val problems = java.util.concurrent.CopyOnWriteArrayList<StoreProblem>()

    val all: List<StoreProblem> get() = problems.toList()

    fun note(problem: StoreProblem) {
        problems.removeAll { it.path == problem.path }
        problems.add(problem)
    }

    fun clear() = problems.clear()

    /** One line for the status area, empty when everything parsed. */
    fun message(): String =
        problems.joinToString("; ") { "${it.path} (v${it.version}): ${it.reason}" }
}
