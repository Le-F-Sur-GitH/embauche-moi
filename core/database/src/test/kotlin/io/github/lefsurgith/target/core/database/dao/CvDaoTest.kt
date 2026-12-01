package io.github.lefsurgith.target.core.database.dao

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.database.TargetDatabase
import io.github.lefsurgith.target.core.database.entity.CvDocumentEntity
import io.github.lefsurgith.target.core.database.entity.CvParsedEntity
import io.github.lefsurgith.target.core.model.cv.CvParseState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CvDaoTest {

    private lateinit var db: TargetDatabase
    private lateinit var dao: CvDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TargetDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.cvDao()
    }

    @After
    fun tearDown() = db.close()

    private suspend fun insert(name: String, importedAt: Long, isDefault: Boolean) = dao.insertDocument(
        CvDocumentEntity(
            displayName = name,
            storedFileName = "$name.pdf",
            sizeBytes = 10,
            importedAt = importedAt,
            isDefault = isDefault,
            extractedText = null,
            parseState = CvParseState.IMPORTED,
        ),
    )

    @Test
    fun setDefaultKeepsASingleDefault() = runTest {
        val a = insert("a", 1, isDefault = true)
        val b = insert("b", 2, isDefault = false)

        dao.setDefault(b)

        val docs = dao.observeDocuments().first()
        assertThat(docs.filter { it.isDefault }.map { it.id }).containsExactly(b)
        assertThat(docs.first().id).isEqualTo(b)
        assertThat(dao.getDocument(a)!!.isDefault).isFalse()
    }

    @Test
    fun deletingTheDefaultPromotesAnother() = runTest {
        val a = insert("a", 1, isDefault = true)
        val b = insert("b", 2, isDefault = false)

        dao.deleteAndReassignDefault(a)

        assertThat(dao.getDocument(b)!!.isDefault).isTrue()
    }

    @Test
    fun editingInvalidatesValidation() = runTest {
        val id = insert("a", 1, isDefault = true)
        dao.saveParsedDraft(CvParsedEntity(id, "{}", "model", 10, null))
        dao.validateParsed(id, """{"skills":["Kotlin"]}""", at = 20)
        assertThat(dao.getDocument(id)!!.parseState).isEqualTo(CvParseState.VALIDATED)
        assertThat(dao.getParsed(id)!!.validatedAt).isEqualTo(20)

        dao.saveParsedDraft(dao.getParsed(id)!!.copy(json = """{"skills":["Java"]}""", updatedAt = 30))

        assertThat(dao.getParsed(id)!!.validatedAt).isNull()
        assertThat(dao.getDocument(id)!!.parseState).isEqualTo(CvParseState.PARSED)
    }

    @Test
    fun deletingADocumentDeletesItsParsedCv() = runTest {
        val id = insert("a", 1, isDefault = true)
        dao.saveParsedDraft(CvParsedEntity(id, "{}", null, 10, null))
        dao.deleteAndReassignDefault(id)
        assertThat(dao.getParsed(id)).isNull()
    }
}
