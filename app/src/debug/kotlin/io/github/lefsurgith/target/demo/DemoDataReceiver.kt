@file:Suppress("ktlint:standard:max-line-length")

package io.github.lefsurgith.target.demo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.dao.CvDao
import io.github.lefsurgith.target.core.database.dao.MailDao
import io.github.lefsurgith.target.core.database.dao.ProfileDao
import io.github.lefsurgith.target.core.database.entity.ApplicationEntity
import io.github.lefsurgith.target.core.database.entity.BriefingEntity
import io.github.lefsurgith.target.core.database.entity.CampaignCompanyEntity
import io.github.lefsurgith.target.core.database.entity.CompanyScoreEntity
import io.github.lefsurgith.target.core.database.entity.ContactEntity
import io.github.lefsurgith.target.core.database.entity.CvDocumentEntity
import io.github.lefsurgith.target.core.database.entity.CvParsedEntity
import io.github.lefsurgith.target.core.database.entity.LetterEntity
import io.github.lefsurgith.target.core.database.entity.MailAccountEntity
import io.github.lefsurgith.target.core.database.entity.ReplyEntity
import io.github.lefsurgith.target.core.database.entity.SearchRunEntity
import io.github.lefsurgith.target.core.database.entity.asEntity
import io.github.lefsurgith.target.core.model.campaign.ContractType
import io.github.lefsurgith.target.core.model.campaign.EmployeeBand
import io.github.lefsurgith.target.core.model.campaign.RomeRef
import io.github.lefsurgith.target.core.model.campaign.Zone
import io.github.lefsurgith.target.core.model.company.CandidateStatus
import io.github.lefsurgith.target.core.model.company.CompanyLogos
import io.github.lefsurgith.target.core.model.cv.CvParseState
import io.github.lefsurgith.target.core.model.profile.Profile
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Development builds only: fills the app with a fictional, complete data set so every screen can
 * be seen without keys or accounts. `adb shell am broadcast -a io.github.lefsurgith.target.DEMO_DATA
 * -n io.github.lefsurgith.target.debug/io.github.lefsurgith.target.demo.DemoDataReceiver`
 * All names, numbers and addresses are invented.
 */
class DemoDataReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun profiles(): ProfileDao

        fun cvs(): CvDao

        fun companies(): CompanyDao

        fun mail(): MailDao

        fun campaigns(): CampaignRepository

        fun crawler(): io.github.lefsurgith.target.core.network.crawl.SiteCrawler

        fun logos(): io.github.lefsurgith.target.core.data.search.LogoStore

        fun search(): io.github.lefsurgith.target.core.data.repository.SearchRepository
    }

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val deps = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (intent.action == SEARCH_PROBE_ACTION) {
                    probeSearch(deps)
                    return@launch
                }
                if (intent.action == PROBE_ACTION) {
                    probeLogos(intent.getStringExtra("urls").orEmpty().split(','), deps)
                    return@launch
                }
                seed(
                    context.applicationContext,
                    Db(deps.profiles(), deps.cvs(), deps.companies(), deps.mail()),
                    deps.campaigns(),
                )
            } finally {
                pending.finish()
            }
        }
    }

    private data class Demo(
        val siren: String,
        val name: String,
        val naf: String,
        val band: String,
        val city: String,
        val km: Double,
        val score: Int,
        val color: Int?,
        val reasons: List<String>,
    )

    private val demo = listOf(
        Demo(
            "900100015", "HÉLIOS LOGISTIQUE", "52.10B", "32", "Vitrolles", 14.0, 94, Color.rgb(242, 153, 0),
            listOf(
                "Plateforme de 4 entrepôts reliés par un réseau privé, équipe informatique interne de 6 personnes.",
                "Offre en cours pour un technicien réseau en alternance sur France Travail.",
                "Projet de déploiement du Wi-Fi industriel annoncé dans les actualités du site.",
            ),
        ),
        Demo(
            "900200014", "CLINIQUE DU PARC SAINTE-VICTOIRE", "86.10Z", "41", "Aix-en-Provence", 3.2, 91,
            Color.rgb(
                0,
                150,
                136,
            ),
            listOf(
                "Établissement de santé de 650 salariés : réseau critique, service informatique cité sur le site.",
                "Page carrières mentionnant l'accueil d'alternants dans les fonctions support.",
                "Dossier patient informatisé et télémédecine mis en avant.",
            ),
        ),
        Demo(
            "900300013", "AXIAL TRANSPORTS", "49.41A", "22", "Rousset", 18.5, 88, Color.rgb(198, 40, 40),
            listOf(
                "Flotte connectée et 3 agences : infrastructure réseau multi-sites décrite sur le site.",
                "Recrutements réguliers d'alternants signalés par La Bonne Boîte.",
                "Centre d'exploitation ouvert 24 h sur 24.",
            ),
        ),
        Demo(
            "900400012", "ORBITE INGÉNIERIE", "71.12B", "21", "Meyreuil", 9.8, 86, Color.rgb(63, 81, 181),
            listOf(
                "Bureau d'études de 80 salariés, postes de calcul et serveurs gérés en interne.",
                "Migration de la messagerie et des serveurs annoncée sur la page actualités.",
                "Équipe informatique de 3 personnes citée sur la page « Qui sommes-nous ».",
            ),
        ),
        Demo(
            "900500011", "MÉDITERRANÉE AGRO", "10.89Z", "31", "Gardanne", 12.1, 83, null,
            listOf(
                "Usine de production avec supervision industrielle en réseau (actualité de mars 2026).",
                "Deux sites reliés, 230 salariés.",
                "Page carrières ouverte aux alternants techniques.",
            ),
        ),
        Demo(
            "900600010", "PHARMASUD DISTRIBUTION", "46.46Z", "32", "Les Milles", 6.4, 81, Color.rgb(229, 57, 53),
            listOf(
                "Grossiste-répartiteur de 300 salariés, systèmes de préparation automatisés.",
                "Offre en cours pour un administrateur systèmes et réseaux.",
                "Agrément pharmaceutique imposant une informatique sécurisée.",
            ),
        ),
        Demo(
            "900700019", "NAVAL SYSTÈMES SUD", "30.11Z", "41", "La Ciotat", 29.0, 78, Color.rgb(21, 101, 192),
            listOf(
                "Chantier naval avec réseau industriel et cybersécurité mis en avant sur le site.",
                "Plus de 500 salariés sur le site de La Ciotat.",
                "Programme d'apprentissage cité dans le rapport annuel.",
            ),
        ),
        Demo(
            "900800018", "CAP ÉNERGIE", "35.14Z", "22", "Venelles", 7.7, 74, Color.rgb(46, 125, 50),
            listOf(
                "Fournisseur d'énergie local, 120 salariés, services en ligne pour les clients.",
                "Centre d'appel et espace client hébergés en interne.",
                "Actualité sur l'ouverture d'un second bâtiment.",
            ),
        ),
    )

    private class Db(val profiles: ProfileDao, val cvs: CvDao, val companies: CompanyDao, val mail: MailDao) {
        fun profileDao() = profiles

        fun cvDao() = cvs

        fun companyDao() = companies

        fun mailDao() = mail
    }

    private suspend fun seed(context: Context, db: Db, campaigns: CampaignRepository) {
        val now = System.currentTimeMillis()
        val day = 24L * 3600 * 1000
        db.profileDao().upsert(
            Profile(
                firstName = "Camille",
                lastName = "Martin",
                phone = "06 00 00 00 00",
                displayEmail = "camille.martin@example.org",
                city = "Aix-en-Provence",
            ).asEntity(1),
        )
        val cvId = db.cvDao().insertDocument(
            CvDocumentEntity(
                0,
                "CV Camille Martin",
                "demo-cv.pdf",
                120_000,
                now,
                true,
                "CV de démonstration",
                CvParseState.VALIDATED,
            ),
        )
        db.cvDao().upsertParsed(
            CvParsedEntity(
                cvId,
                """{"skills":["Réseaux TCP/IP","Cisco","Linux","Windows Server","Virtualisation"],""" +
                    """"tools":["pfSense","VMware","Wireshark","GLPI"],"languages":["Anglais B2"],""" +
                    """"experiences":[{"title":"Stage technicien support","company":"Collège Jean Moulin","start":"2025-05","end":"2025-06"}],""" +
                    """"education":[{"degree":"BTS SIO option SISR","school":"Lycée de démonstration","year":"2026"}]}""",
                "demo",
                now,
                now,
            ),
        )
        val id = campaigns.create("Alternance administrateur réseau")
        val c = campaigns.get(id)!!
        campaigns.save(
            c.copy(
                cvId = cvId,
                criteria = c.criteria.copy(
                    contracts = setOf(ContractType.ALTERNANCE),
                    alternanceRhythm = "3 semaines en entreprise, 1 semaine à l'école",
                    romeJobs = listOf(RomeRef("M1801", "Administrateur / Administratrice systèmes et réseaux")),
                    allSectors = true,
                    zones = listOf(Zone.Radius("Aix-en-Provence", "13001", "13100", 43.5283, 5.4474, 30)),
                    sizes = setOf(
                        EmployeeBand.B50_99,
                        EmployeeBand.B100_199,
                        EmployeeBand.B200_249,
                        EmployeeBand.B250_499,
                        EmployeeBand.B500_999,
                        EmployeeBand.B1000_1999,
                    ),
                ),
            ),
        )
        campaigns.markReady(id)
        val companies = db.companyDao()
        companies.upsertRun(SearchRunEntity(id, "DONE", "[]", "SCORE", 248, 4, 236, null, now - day, now - day / 2))
        demo.forEachIndexed { i, d ->
            companies.upsertRegisterData(
                d.siren, d.name, d.name, d.naf, d.band, "5710", false, false, true, "2004-03-12",
                "${10 + i} AVENUE DE LA DÉMONSTRATION ${d.city.uppercase()}", false, "", now,
            )
            val ascii = java.text.Normalizer.normalize(d.name.lowercase(), java.text.Normalizer.Form.NFD)
                .replace(Regex("\\p{Mn}+"), "").filter { it in 'a'..'z' }
            val site = "https://${ascii.take(16)}.example/"
            companies.setSite(d.siren, site, "VALIDATED_SIREN", site + "mentions-legales", now)
            val status = when (i) {
                in 0..2 -> CandidateStatus.SELECTED
                else -> CandidateStatus.PROPOSED
            }
            companies.insertCandidate(
                CampaignCompanyEntity(
                    id, d.siren, d.siren + "00011", "${10 + i} avenue de la Démonstration", "13100", d.city, "13",
                    43.5, 5.4, true, true, d.km, status, "", now - day,
                    priority = 100 - i * 6,
                ),
            )
            companies.upsertScore(
                CompanyScoreEntity(
                    id, d.siren, d.score, "KEEP",
                    d.reasons.joinToString(",", "[", "]") { """{"text":"$it","sourceUrl":"$site"}""" },
                    if (d.siren ==
                        "900500011"
                    ) {
                        "[\"Annonce de réorganisation des sites en 2026 : à vérifier avant d'écrire.\"]"
                    } else {
                        "[]"
                    },
                    "Direction des systèmes d'information", true, "[]", "GEMINI/gemini-flash", "GEMINI/gemini-flash", now,
                ),
            )
            companies.replaceContacts(
                d.siren,
                listOf(
                    ContactEntity(
                        0, d.siren, "recrutement@" + site.removePrefix("https://").trimEnd('/'), null, null, null,
                        site + "carrieres", "A", "HR_EMAIL", null, now,
                    ),
                ),
            )
            d.color?.let { saveLogo(context, d.siren, it) }
        }
        // Scored but not proposed: below the threshold, and one whose scoring failed (no AI credit).
        listOf(
            Triple("900900017", "TRANSPORTS DU LITTORAL", 62),
            Triple("901000013", "BOULANGERIES DU SOLEIL", 48),
            Triple("901100012", "GARAGE MODERNE DE PROVENCE", 0),
        ).forEach { (siren, name, score) ->
            companies.upsertRegisterData(siren, name, name, "49.41A", "21", "5710", false, false, true, null, null, false, "", now)
            companies.insertCandidate(
                CampaignCompanyEntity(
                    id, siren, siren + "00019", "1 rue de l'Exemple", "13100", "Aix-en-Provence", "13", 43.5, 5.4,
                    true, true, 8.0, CandidateStatus.SCORED, "", now - day,
                ),
            )
            val failed = score == 0
            companies.upsertScore(
                CompanyScoreEntity(
                    id, siren, score, if (failed) "REJECT" else "KEEP",
                    if (failed) "[]" else """[{"text":"Activité de transport avec 2 dépôts, informatique sous-traitée.","sourceUrl":"https://exemple.example/"}]""",
                    "[]", "Ressources humaines", false,
                    if (failed) "[\"Notation impossible : Gemini refuse : plus de crédit, ou facturation non activée.\"]" else "[]",
                    "GEMINI/gemini-flash", null, now,
                ),
            )
        }
        // Three companies already have their letter; one is sent and answered, one is planned.
        demo.take(3).forEachIndexed { i, d ->
            companies.upsertLetter(
                LetterEntity(
                    id, d.siren, "PRO_SOBRE", "Candidature spontanée - Alternance administrateur réseau - Camille Martin",
                    "Madame, Monsieur,",
                    "Actuellement en BTS SIO option SISR, je souhaite rejoindre ${d.name} en alternance pour " +
                        "contribuer à l'administration de votre infrastructure réseau.\n\nJe vous remercie de l'attention " +
                        "portée à ma candidature.",
                    "Veuillez trouver ci-joint ma candidature spontanée pour une alternance en administration réseau.",
                    "[]", "READY", "[]", 1, now - day,
                ),
            )
            companies.upsertBriefing(
                BriefingEntity(id, d.siren, "# ${d.name}\n\n**En 1 phrase** : entreprise de démonstration.", now),
            )
            if (i < 2) {
                val appId = db.mailDao().insertApplication(
                    ApplicationEntity(
                        campaignId = id, siren = d.siren, tone = "PRO_SOBRE", accountId = 1,
                        toEmail = "recrutement@example.org", contactLevel = "A",
                        subject = "Candidature spontanée - Alternance administrateur réseau - Camille Martin",
                        status = if (i == 0) "REPLIED_INTERVIEW" else "SENT", scheduledAt = now - 9 * day,
                        sentAt = now - 9 * day, messageId = "<demo$i@example.org>", attempts = 0, error = null,
                        createdAt = now - 9 * day,
                    ),
                )
                if (i == 0) {
                    db.mailDao().insertReply(
                        ReplyEntity(
                            applicationId = appId, messageKey = "<reply$i@example.org>", messageId = "<reply$i@example.org>",
                            receivedAt = now - 2 * day, fromAddress = "recrutement@example.org", subject = "RE: Candidature",
                            excerpt = "Bonjour, votre profil nous intéresse. Seriez-vous disponible mardi à 14 h ?",
                            classification = "INTERVIEW", summary = "Entretien proposé mardi à 14 h dans leurs locaux.",
                            interviewAt = now + 3 * day, interviewPlace = "Vitrolles", interviewLink = null, interviewContact = null,
                            draftReply = "Bonjour, je vous remercie pour votre retour. Je serai disponible mardi à 14 h.",
                        ),
                    )
                }
            }
        }
        db.mailDao().upsertAccount(
            MailAccountEntity(
                1, "YAHOO", "camille.martin@example.org", "Camille Martin", "smtp.mail.yahoo.com", 465, "SSL",
                "imap.mail.yahoo.com", 993, 30, true, now,
            ),
        )
    }

    /** A fictional logo: a white tile with a geometric emblem, so the demo shows logos, not initials. */
    private fun saveLogo(context: Context, siren: String, color: Int) {
        val size = 192
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        val c = size / 2f
        when (Math.floorMod(siren.hashCode(), 4)) {
            0 -> {
                canvas.drawCircle(c, c, 38f, paint)
                paint.strokeWidth = 12f
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val cos = Math.cos(a).toFloat()
                    val sin = Math.sin(a).toFloat()
                    canvas.drawLine(c + 55 * cos, c + 55 * sin, c + 80 * cos, c + 80 * sin, paint)
                }
            }

            1 -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 14f
                canvas.drawOval(RectF(24f, 62f, 168f, 130f), paint)
                paint.style = Paint.Style.FILL
                canvas.drawCircle(c, c, 30f, paint)
            }

            2 -> {
                val path = Path().apply {
                    moveTo(16f, 160f)
                    lineTo(76f, 50f)
                    lineTo(112f, 110f)
                    lineTo(134f, 80f)
                    lineTo(176f, 160f)
                    close()
                }
                canvas.drawPath(path, paint)
            }

            else -> {
                canvas.drawRoundRect(RectF(30f, 30f, 162f, 162f), 30f, 30f, paint)
                paint.color = Color.WHITE
                canvas.drawRect(RectF(c - 10f, 56f, c + 10f, 136f), paint)
                canvas.drawRect(RectF(c - 40f, 86f, c + 40f, 106f), paint)
            }
        }
        val dir = File(context.filesDir, CompanyLogos.DIR).apply { mkdirs() }
        File(dir, CompanyLogos.fileName(siren)).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Development only: tries the logo lookup on given sites and logs what each step finds. */
    private suspend fun probeLogos(urls: List<String>, deps: Deps) {
        var ok = 0
        urls.filter { it.isNotBlank() }.forEachIndexed { i, url ->
            val home = runCatching { deps.crawler().home(url.trim()) }.getOrNull()
            val bytes = home?.let { h ->
                runCatching { deps.crawler().logo(h) { deps.logos().save("probe$i", it) } }.getOrNull()
            }
            val saved = bytes != null
            if (saved) ok++
            android.util.Log.d("TargetLogo", "${url.trim()} home=${home != null} bytes=${bytes?.size} saved=$saved")
        }
        android.util.Log.d("TargetLogo", "RESULT $ok / ${urls.count { it.isNotBlank() }}")
    }

    /** Development only: a real search on public data (no AI), logging where companies are dropped. */
    private suspend fun probeSearch(deps: Deps) {
        val log = { m: String -> android.util.Log.d("TargetSearch", m) }
        val campaigns = deps.campaigns()
        val cvId = deps.cvs().observeDocuments().first().firstOrNull()?.id
        val id = campaigns.create("Sonde recherche")
        val c = campaigns.get(id)!!
        campaigns.save(
            c.copy(
                cvId = cvId,
                criteria = c.criteria.copy(
                    contracts = setOf(ContractType.ALTERNANCE),
                    romeJobs = listOf(RomeRef("M1801", "Administrateur / Administratrice systèmes et réseaux")),
                    allSectors = true,
                    zones = listOf(Zone.Radius("Hyères", "83069", "83400", 43.1204, 6.1286, 30)),
                    sizes = EmployeeBand.entries.filter { it.code >= "21" && it.code != "NN" }.toSet(),
                ),
            ),
        )
        log("ready=${campaigns.markReady(id)}")
        val t0 = System.currentTimeMillis()
        deps.search().start(id)
        var last = ""
        while (true) {
            kotlinx.coroutines.delay(5_000)
            val run = deps.search().run(id).first() ?: continue
            val line = "${(System.currentTimeMillis() - t0) / 1000}s ${run.state} ${run.phase} collected=${run.collected} kept=${run.kept} rejected=${run.rejected}"
            if (line.substringAfter(' ') != last) log(line)
            last = line.substringAfter(' ')
            if (run.state.name != "RUNNING") break
        }
        deps.search().rejectionCounts(id).first().forEach { (reason, count) ->
            log("REJECT $count ${reason.name} ${reason.label}")
        }
        log("DONE")
    }

    private companion object {
        const val SEARCH_PROBE_ACTION = "io.github.lefsurgith.target.SEARCH_PROBE"
        const val PROBE_ACTION = "io.github.lefsurgith.target.LOGO_PROBE"
    }
}
