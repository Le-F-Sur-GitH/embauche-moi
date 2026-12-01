package io.github.lefsurgith.target.core.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Every schema version must migrate without data loss (spec 11.1, no destructive migration). */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        TargetDatabase::class.java,
    )

    @Test
    fun migrate1To2KeepsExclusions() {
        helper.createDatabase(DB, 1).use { db ->
            db.execSQL(
                "INSERT INTO exclusion (type, value, reason, permanent, note, created_at) " +
                    "VALUES ('COMPANY', '552100554', 'OPT_OUT', 1, NULL, 1000)",
            )
        }

        helper.runMigrationsAndValidate(DB, 2, true).use { db ->
            db.query("SELECT value, reason, permanent FROM exclusion").use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.getString(0)).isEqualTo("552100554")
                assertThat(cursor.getString(1)).isEqualTo("OPT_OUT")
                assertThat(cursor.getInt(2)).isEqualTo(1)
            }
            db.query("SELECT COUNT(*) FROM cv_document").use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.getInt(0)).isEqualTo(0)
            }
        }
    }

    @Test
    fun migrate2To3AddsCampaigns() {
        helper.createDatabase(DB, 2).use { db ->
            db.execSQL(
                "INSERT INTO cv_document (display_name, stored_file_name, size_bytes, imported_at, is_default, " +
                    "extracted_text, parse_state) VALUES ('CV', 'a.pdf', 10, 1, 1, NULL, 'IMPORTED')",
            )
        }
        helper.runMigrationsAndValidate(DB, 3, true).use { db ->
            db.query("SELECT COUNT(*) FROM cv_document").use {
                assertThat(it.moveToFirst() && it.getInt(0) == 1).isTrue()
            }
            db.query("SELECT COUNT(*) FROM campaign").use { assertThat(it.moveToFirst() && it.getInt(0) == 0).isTrue() }
        }
    }

    @Test
    fun migrate3To4AddsCompanyTables() {
        helper.createDatabase(DB, 3).close()
        helper.runMigrationsAndValidate(DB, 4, true).use { db ->
            db.query("SELECT COUNT(*) FROM application_history").use {
                assertThat(it.moveToFirst() && it.getInt(0) == 0).isTrue()
            }
        }
    }

    private companion object {
        const val DB = "migration-test.db"
    }
}
