package io.github.lefsurgith.target.core.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Every schema version must migrate without data loss. */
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

    @Test
    fun migrate4To5KeepsCompaniesAndAddsSiteColumns() {
        helper.createDatabase(DB, 4).use { db ->
            db.execSQL(
                "INSERT INTO company (siren, legal_name, display_name, naf, size_band, legal_form, " +
                    "is_association, is_public, active, creation_date, head_office_address, " +
                    "commercial_opt_out, collective_procedure_date, bodacc_checked_at, validated_site, " +
                    "updated_at) VALUES ('552100554', 'EXEMPLE', 'EXEMPLE', '62.01Z', '12', '5710', " +
                    "0, 0, 1, NULL, NULL, 0, NULL, NULL, NULL, 1)",
            )
        }
        helper.runMigrationsAndValidate(DB, 5, true).use { db ->
            db.query("SELECT legal_name, site_status FROM company").use {
                assertThat(it.moveToFirst()).isTrue()
                assertThat(it.getString(0)).isEqualTo("EXEMPLE")
                assertThat(it.isNull(1)).isTrue()
            }
        }
    }

    @Test
    fun migrate5To6AddsScoringAndDefaults() {
        helper.createDatabase(DB, 5).use { db ->
            db.execSQL(
                "INSERT INTO campaign (name, status, criteria_json, weights_json, threshold, tones_json, cv_id, " +
                    "reapply_after_months, created_at, updated_at) VALUES ('C', 'DRAFT', '{}', '{}', 70, '[]', NULL, 6, 1, 1)",
            )
        }
        helper.runMigrationsAndValidate(DB, 6, true).use { db ->
            db.query("SELECT ai_budget_usd FROM campaign").use {
                assertThat(it.moveToFirst()).isTrue()
                assertThat(it.getDouble(0)).isEqualTo(5.0)
            }
        }
    }

    @Test
    fun migrate6To7AddsLetters() {
        helper.createDatabase(DB, 6).close()
        helper.runMigrationsAndValidate(DB, 7, true).use { db ->
            db.query("SELECT COUNT(*) FROM letter").use { assertThat(it.moveToFirst() && it.getInt(0) == 0).isTrue() }
        }
    }

    @Test
    fun migrate7To8AddsContacts() {
        helper.createDatabase(DB, 7).close()
        helper.runMigrationsAndValidate(DB, 8, true).use { db ->
            db.query("SELECT COUNT(*) FROM contact").use { assertThat(it.moveToFirst() && it.getInt(0) == 0).isTrue() }
        }
    }

    @Test
    fun migrate8To9AddsMailTables() {
        helper.createDatabase(DB, 8).close()
        helper.runMigrationsAndValidate(DB, 9, true).use { db ->
            db.query("SELECT COUNT(*) FROM application").use {
                assertThat(it.moveToFirst() && it.getInt(0) == 0).isTrue()
            }
        }
    }

    @Test
    fun migrate9To10AddsRepliesAndPhones() {
        helper.createDatabase(DB, 9).close()
        helper.runMigrationsAndValidate(DB, 10, true).use { db ->
            db.query("SELECT COUNT(*) FROM reply").use { assertThat(it.moveToFirst() && it.getInt(0) == 0).isTrue() }
        }
    }

    @Test
    fun migrate10To11AddsHiringSignals() {
        helper.createDatabase(DB, 10).close()
        helper.runMigrationsAndValidate(DB, 11, true).use { db ->
            db.query("SELECT COUNT(*) FROM hiring_signal").use {
                assertThat(it.moveToFirst() && it.getInt(0) == 0).isTrue()
            }
        }
    }

    @Test
    fun migrate11To12AddsPriority() {
        helper.createDatabase(DB, 11).close()
        helper.runMigrationsAndValidate(DB, 12, true).close()
    }

    @Test
    fun migrate12To13AddsLogoCheck() {
        helper.createDatabase(DB, 12).close()
        helper.runMigrationsAndValidate(DB, 13, true).close()
    }

    private companion object {
        const val DB = "migration-test.db"
    }
}
