package io.github.lefsurgith.target.core.network.crawl

import io.github.lefsurgith.target.core.model.company.ExcerptCategory
import java.text.Normalizer
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/** A fetched home page; the parsed document stays inside the network module. */
class HomePage internal constructor(val page: FetchedPage, internal val doc: Document) {
    val finalUrl: HttpUrl get() = page.finalUrl
}

/** Text of one crawled page. */
data class PageText(val url: String, val category: ExcerptCategory, val title: String, val text: String)

/**
 * Reads the useful pages of a company site (spec 3.2, step 4): home, about, services, careers,
 * news, legal notice, contact. Same site only, at most [MAX_PAGES] pages.
 */
@Singleton
class SiteCrawler @Inject constructor(private val fetcher: PoliteFetcher) {

    /** Home page, or null when the site does not answer. */
    suspend fun home(url: String): HomePage? {
        val page = fetcher.fetch(url) ?: return null
        return HomePage(page, Jsoup.parse(page.html, page.finalUrl.toString()))
    }

    /** Legal notice pages: links found on the home page first, then the usual paths. */
    suspend fun legalPages(home: HomePage): List<PageText> {
        val linked = linksByCategory(home.doc, home.finalUrl)[ExcerptCategory.LEGAL].orEmpty()
        val guessed = LEGAL_PATHS.mapNotNull { home.finalUrl.resolve(it) }
        return (linked + guessed).distinct().take(MAX_LEGAL_TRIES).mapNotNull { url ->
            fetcher.fetch(url)?.let { toText(it, ExcerptCategory.LEGAL) }
        }.distinctBy { it.text.hashCode() }
    }

    /** Every other useful page of a validated site, one or two per category. */
    suspend fun crawl(home: HomePage): List<PageText> {
        val pages = mutableListOf(toText(home.page, home.doc.clone(), ExcerptCategory.HOME))
        val links = linksByCategory(home.doc, home.finalUrl)
        for (category in CRAWLED) {
            links[category].orEmpty().take(PER_CATEGORY).forEach { url ->
                if (pages.size >= MAX_PAGES || pages.any { it.url == url.toString() }) return@forEach
                fetcher.fetch(url)?.let { pages += toText(it, category) }
            }
        }
        return pages.filter { it.text.isNotBlank() }
    }

    /** Whole text of the home page, footer included (legal mentions often live there). */
    fun homeText(home: HomePage): PageText = toText(home.page, home.doc.clone(), ExcerptCategory.LEGAL)

    internal fun linksByCategory(doc: Document, base: HttpUrl): Map<ExcerptCategory, List<HttpUrl>> {
        val result = mutableMapOf<ExcerptCategory, MutableList<HttpUrl>>()
        doc.select("a[href]").forEach { a ->
            val url = a.absUrl("href").toHttpUrlOrNull() ?: return@forEach
            if (!sameSite(url, base) || url.encodedPath == base.encodedPath) return@forEach
            val clean = url.newBuilder().fragment(null).build()
            val haystack = normalize(a.text() + " " + clean.encodedPath)
            KEYWORDS.entries.firstOrNull { (_, words) -> words.any { it in haystack } }?.let { (category, _) ->
                result.getOrPut(category) { mutableListOf() }.let { if (clean !in it) it += clean }
            }
        }
        return result
    }

    private fun toText(page: FetchedPage, category: ExcerptCategory): PageText =
        toText(page, Jsoup.parse(page.html, page.finalUrl.toString()), category)

    private fun toText(page: FetchedPage, doc: Document, category: ExcerptCategory): PageText {
        doc.select(
            "script, style, noscript, svg, iframe, form, nav, header nav, footer nav, [aria-hidden=true]",
        ).remove()
        val main = doc.selectFirst("main, article, [role=main]") ?: doc.body()
        val text = main?.wholeText().orEmpty()
            .lines().map { it.trim() }.filter { it.isNotEmpty() }
            .joinToString("\n")
            .take(MAX_TEXT)
        // Legal notices often sit in the footer: keep the whole body for them.
        val full = if (category == ExcerptCategory.LEGAL || category == ExcerptCategory.CONTACT) {
            doc.body()?.text().orEmpty().take(MAX_TEXT)
        } else {
            text
        }
        return PageText(page.finalUrl.toString(), category, doc.title().take(200), full)
    }

    private fun sameSite(a: HttpUrl, b: HttpUrl) = a.host.removePrefix("www.") == b.host.removePrefix("www.")

    private fun normalize(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").lowercase()

    companion object {
        const val MAX_PAGES = 10
        const val PER_CATEGORY = 2
        const val MAX_TEXT = 6_000
        private const val MAX_LEGAL_TRIES = 4

        private val CRAWLED = listOf(
            ExcerptCategory.ABOUT,
            ExcerptCategory.SERVICES,
            ExcerptCategory.CAREERS,
            ExcerptCategory.NEWS,
            ExcerptCategory.CONTACT,
            ExcerptCategory.LEGAL,
        )

        val LEGAL_PATHS = listOf("/mentions-legales", "/mentions-legales/", "/legal", "/informations-legales")

        private val KEYWORDS: Map<ExcerptCategory, List<String>> = linkedMapOf(
            ExcerptCategory.LEGAL to
                listOf("mentions legales", "mentions-legales", "informations legales", "legal notice", "/legal"),
            ExcerptCategory.CAREERS to
                listOf("carriere", "recrut", "rejoindre", "rejoignez", "emploi", "jobs", "careers", "offres d"),
            ExcerptCategory.ABOUT to
                listOf("a propos", "qui sommes", "about", "l'entreprise", "notre histoire", "societe", "equipe"),
            ExcerptCategory.SERVICES to
                listOf("services", "solutions", "produits", "expertise", "savoir-faire", "metiers", "offre"),
            ExcerptCategory.NEWS to listOf("actualite", "actus", "news", "blog", "presse", "evenement"),
            ExcerptCategory.CONTACT to listOf("contact", "nous joindre", "nous trouver"),
        )
    }
}
