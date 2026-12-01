package io.github.lefsurgith.target.core.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.database.TargetDatabase
import io.github.lefsurgith.target.core.database.entity.CvDocumentEntity
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.CampaignStatus
import io.github.lefsurgith.target.core.model.campaign.ContractType
import io.github.lefsurgith.target.core.model.campaign.NafLevel
import io.github.lefsurgith.target.core.model.campaign.NafRef
import io.github.lefsurgith.target.core.model.campaign.RomeRef
import io.github.lefsurgith.target.core.model.campaign.Zone
import io.github.lefsurgith.target.core.model.cv.CvParseState
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CampaignRepositoryTest {

    private lateinit var db: TargetDatabase
    private lateinit var repo: CampaignRepository
    private var now = 1_000L

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TargetDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = CampaignRepository(db.campaignDao(), db.cvDao()).also { it.clock = { now } }
    }

    @After
    fun tearDown() = db.close()

    private suspend fun addCv(state: CvParseState) = db.cvDao().insertDocument(
        CvDocumentEntity(
            displayName = "CV",
            storedFileName = "cv.pdf",
            sizeBytes = 1,
            importedAt = 1,
            isDefault = true,
            extractedText = "x",
            parseState = state,
        ),
    )

    private suspend fun completeCampaign(): Long {
        val id = repo.create("  Alternance Android  ")
        val c = repo.get(id)!!
        repo.save(
            c.copy(
                criteria = c.criteria.copy(
                    contracts = setOf(ContractType.ALTERNANCE),
                    romeJobs = listOf(RomeRef("M1805", "Développeur / Développeuse informatique")),
                    sectors = listOf(NafRef("62", "Programmation", NafLevel.DIVISION)),
                    zones = listOf(Zone.Department("13", "Bouches-du-Rhône")),
                ),
            ),
        )
        return id
    }

    @Test
    fun `creates a trimmed draft with spec defaults`() = runTest {
        val c = repo.get(repo.create("  Ma campagne "))!!
        assertThat(c.name).isEqualTo("Ma campagne")
        assertThat(c.status).isEqualTo(CampaignStatus.DRAFT)
        assertThat(c.threshold).isEqualTo(Campaign.DEFAULT_THRESHOLD)
        assertThat(c.weights.total).isEqualTo(100)
        assertThat(c.reapplyAfterMonths).isEqualTo(6)
    }

    @Test
    fun `cannot be ready without a validated CV`() = runTest {
        val id = completeCampaign()
        addCv(CvParseState.PARSED)

        val result = repo.markReady(id)

        assertThat(result).isInstanceOf(ReadyResult.Incomplete::class.java)
        assertThat((result as ReadyResult.Incomplete).problems.single()).contains("Validez un CV")
        assertThat(repo.get(id)!!.status).isEqualTo(CampaignStatus.DRAFT)
    }

    @Test
    fun `ready campaign goes back to draft when edited`() = runTest {
        val id = completeCampaign()
        addCv(CvParseState.VALIDATED)
        assertThat(repo.markReady(id)).isEqualTo(ReadyResult.Ready)
        assertThat(repo.get(id)!!.status).isEqualTo(CampaignStatus.READY)

        // Saving unchanged data keeps the status.
        repo.save(repo.get(id)!!)
        assertThat(repo.get(id)!!.status).isEqualTo(CampaignStatus.READY)

        now = 2_000L
        val c = repo.get(id)!!
        repo.save(c.copy(threshold = 80))
        val edited = repo.get(id)!!
        assertThat(edited.status).isEqualTo(CampaignStatus.DRAFT)
        assertThat(edited.threshold).isEqualTo(80)
        assertThat(edited.updatedAtEpochMillis).isEqualTo(2_000L)
    }

    @Test
    fun `archived campaigns leave the list`() = runTest {
        val id = repo.create("A")
        repo.archive(id)
        assertThat(repo.get(id)!!.status).isEqualTo(CampaignStatus.ARCHIVED)
        assertThat(db.campaignDao().get(id)).isNotNull()
    }
}
