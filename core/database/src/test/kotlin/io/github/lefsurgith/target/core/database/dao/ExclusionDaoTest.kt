package io.github.lefsurgith.target.core.database.dao

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.database.TargetDatabase
import io.github.lefsurgith.target.core.database.entity.ExclusionEntity
import io.github.lefsurgith.target.core.model.ExclusionReason
import io.github.lefsurgith.target.core.model.ExclusionType
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Schema and DAO behaviour, on a plain in-memory database (SQLCipher needs a device). */
@RunWith(AndroidJUnit4::class)
class ExclusionDaoTest {

    private lateinit var db: TargetDatabase
    private lateinit var dao: ExclusionDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TargetDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.exclusionDao()
    }

    @After
    fun tearDown() = db.close()

    private fun exclusion(
        value: String = "552100554",
        reason: ExclusionReason = ExclusionReason.USER,
        permanent: Boolean = false,
    ) = ExclusionEntity(
        type = ExclusionType.COMPANY,
        value = value,
        reason = reason,
        permanent = permanent,
        note = null,
        createdAt = 1_000L,
    )

    @Test
    fun insertAndExists() = runTest {
        assertThat(dao.exists(ExclusionType.COMPANY, "552100554")).isFalse()
        dao.insert(exclusion())
        assertThat(dao.exists(ExclusionType.COMPANY, "552100554")).isTrue()
        assertThat(dao.exists(ExclusionType.NAF, "552100554")).isFalse()
    }

    @Test
    fun duplicateInsertKeepsTheOriginalOptOut() = runTest {
        dao.insert(exclusion(reason = ExclusionReason.OPT_OUT, permanent = true))
        val secondId = dao.insert(exclusion(reason = ExclusionReason.USER, permanent = false))

        assertThat(secondId).isEqualTo(-1L)
        dao.observeAll().test {
            val rows = awaitItem()
            assertThat(rows).hasSize(1)
            assertThat(rows.single().reason).isEqualTo(ExclusionReason.OPT_OUT)
            assertThat(rows.single().permanent).isTrue()
        }
    }

    @Test
    fun permanentExclusionsCannotBeDeleted() = runTest {
        val permanentId = dao.insert(exclusion(value = "552100554", permanent = true))
        val removableId = dao.insert(exclusion(value = "542051180", permanent = false))

        assertThat(dao.deleteRemovable(permanentId)).isEqualTo(0)
        assertThat(dao.deleteRemovable(removableId)).isEqualTo(1)
        assertThat(dao.exists(ExclusionType.COMPANY, "552100554")).isTrue()
        assertThat(dao.exists(ExclusionType.COMPANY, "542051180")).isFalse()
    }
}
