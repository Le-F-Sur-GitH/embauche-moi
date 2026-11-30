package io.github.lefsurgith.target.core.database

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper

/**
 * Defers creating the real (encrypted) open helper until the database is first opened.
 *
 * Room calls [SupportSQLiteOpenHelper.Factory.create] while building the database, which can
 * happen on the main thread during injection. Resolving the passphrase touches the Keystore and
 * disk, so it is postponed to the first query, which Room runs on its background executor.
 */
internal class LazyOpenHelperFactory(private val delegateFactory: () -> SupportSQLiteOpenHelper.Factory) :
    SupportSQLiteOpenHelper.Factory {
    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper =
        LazyOpenHelper(configuration, delegateFactory)
}

private class LazyOpenHelper(
    private val configuration: SupportSQLiteOpenHelper.Configuration,
    private val delegateFactory: () -> SupportSQLiteOpenHelper.Factory,
) : SupportSQLiteOpenHelper {

    private val lock = Any()
    private var delegate: SupportSQLiteOpenHelper? = null
    private var writeAheadLogging: Boolean? = null

    private fun delegate(): SupportSQLiteOpenHelper = synchronized(lock) {
        delegate ?: delegateFactory().create(configuration).also { helper ->
            writeAheadLogging?.let(helper::setWriteAheadLoggingEnabled)
            delegate = helper
        }
    }

    override val databaseName: String?
        get() = configuration.name

    override fun setWriteAheadLoggingEnabled(enabled: Boolean) {
        synchronized(lock) {
            writeAheadLogging = enabled
            delegate?.setWriteAheadLoggingEnabled(enabled)
        }
    }

    override val writableDatabase: SupportSQLiteDatabase
        get() = delegate().writableDatabase

    override val readableDatabase: SupportSQLiteDatabase
        get() = delegate().readableDatabase

    override fun close() {
        synchronized(lock) { delegate?.close() }
    }
}
