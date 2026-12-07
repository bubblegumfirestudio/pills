package com.daydose.app.scan

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Finds a reference photo of the exact product a person has, using DailyMed, the U.S. National
 * Library of Medicine's free database of FDA drug labels. DailyMed is a U.S. government service
 * whose label images come from the official labeling that makers file with the FDA.
 *
 * Only the product code, the medicine name and the pill's markings are sent, and only when the
 * person taps "Find reference photo". Photos never leave the phone. Plain Kotlin and java.net, so
 * the matching can be unit tested.
 */

/** One product described in a DailyMed label. */
data class RefProduct(
    val setId: String,
    val title: String,
    val name: String,
    val labeler: String,
    /** Product codes without the package part, such as "0378-8767". */
    val productNdcs: List<String>,
    /** Full package codes, such as "0378-8767-93". */
    val packageNdcs: List<String>,
    /** As the label states it, such as "TABLET, FILM COATED" or "FILM". */
    val form: String,
    /** Printed markings, with each side separated by ";", such as "M;N8". */
    val imprint: String,
    val color: String,
    val shape: String,
    val sizeMm: String,
    /** File name of the photo of the tablet or capsule, if the label has one. */
    val pillImage: String?,
    /** File names of the package label pictures (the carton or wrapper). */
    val packageImages: List<String>,
) {
    /** What the person can check by eye, such as "White, round, marked M / N8". */
    val looks: String
        get() = listOfNotNull(
            color.takeIf { it.isNotBlank() }?.lowercase()?.replaceFirstChar(Char::uppercase),
            shape.takeIf { it.isNotBlank() }?.lowercase(),
            sizeMm.takeIf { it.isNotBlank() }?.let { "$it mm" },
            imprint.takeIf { it.isNotBlank() }?.let { "marked " + it.split(';').joinToString(" / ") { s -> s.trim() } },
        ).joinToString(", ")
}

enum class ImageKind { PILL, PACKAGE }
enum class MatchedBy { NDC, IMPRINT }

/** A picture to show next to the person's own photo. */
data class RefImage(val url: String, val kind: ImageKind, val fileName: String)

data class RefCandidate(
    val product: RefProduct,
    val images: List<RefImage>,
    val matchedBy: MatchedBy,
    /** The product code or every marking matched, so this is the exact product. */
    val exact: Boolean,
) {
    /** One line shown under the picture and saved with it. */
    val description: String
        get() = buildList {
            add(product.name.ifBlank { product.title })
            if (product.labeler.isNotBlank()) add(product.labeler)
            product.packageNdcs.firstOrNull()?.let { add("NDC $it") } ?: product.productNdcs.firstOrNull()?.let { add("NDC $it") }
            if (product.looks.isNotBlank()) add(product.looks)
        }.joinToString(" · ")
}

sealed interface LookupResult {
    data class Found(val candidates: List<RefCandidate>) : LookupResult {
        /** Exactly one product matched, so it can be offered as "this is yours". */
        val specific: RefCandidate? get() = candidates.singleOrNull { it.exact } ?: candidates.firstOrNull { it.exact }
    }
    data class NotFound(val reason: String) : LookupResult
    data class Failed(val reason: String) : LookupResult
}

/** National Drug Codes come in three 10-digit layouts, and pharmacies often print an 11-digit form. */
object Ndc {
    private val HYPHENATED = Regex("""^(\d{4,5})-(\d{3,4})-(\d{1,2})$""")

    /** Every 10-digit, hyphenated way the printed code could be written, most likely first. */
    fun candidates(raw: String): List<String> {
        val cleaned = raw.trim().replace(Regex("""\s+"""), "").replace(Regex("""[–—]"""), "-")
        val out = mutableListOf<String>()
        HYPHENATED.find(cleaned)?.let { m ->
            val (a, b, c) = m.destructured
            val total = a.length + b.length + c.length
            if (total == 10) out += "$a-$b-$c"
            if (total == 11 && a.length == 5 && b.length == 4 && c.length == 2) out += from11(a + b + c)
            return out.distinct()
        }
        val digits = cleaned.filter { it.isDigit() }
        when (digits.length) {
            11 -> out += from11(digits)
            10 -> {
                out += "${digits.substring(0, 4)}-${digits.substring(4, 8)}-${digits.substring(8)}"
                out += "${digits.substring(0, 5)}-${digits.substring(5, 8)}-${digits.substring(8)}"
                out += "${digits.substring(0, 5)}-${digits.substring(5, 9)}-${digits.substring(9)}"
            }
        }
        return out.distinct()
    }

    /** The 11-digit 5-4-2 form pads one part with a leading zero. Undo whichever it could be. */
    private fun from11(d: String): List<String> {
        val a = d.substring(0, 5); val b = d.substring(5, 9); val c = d.substring(9, 11)
        return buildList {
            if (a.startsWith("0")) add("${a.substring(1)}-$b-$c")
            if (b.startsWith("0")) add("$a-${b.substring(1)}-$c")
            if (c.startsWith("0")) add("$a-$b-${c.substring(1)}")
        }
    }

    fun productPart(packageNdc: String): String = packageNdc.split('-').take(2).joinToString("-")

    /** Same code, ignoring hyphen placement and the 11-digit padding. */
    fun same(a: String, b: String): Boolean {
        if (a.isBlank() || b.isBlank()) return false
        val ca = candidates(a).ifEmpty { listOf(a) }
        val cb = candidates(b).ifEmpty { listOf(b) }
        return ca.any { it in cb }
    }
}

/** Compares pill markings typed by a person with the markings a label lists. */
object Imprint {
    private fun tokens(s: String) = s.uppercase().split(Regex("""[^A-Z0-9]+""")).filter { it.isNotBlank() }

    /** Every marking matches, in any order and with any spacing. */
    fun matches(typed: String, label: String): Boolean {
        val t = tokens(typed); val l = tokens(label)
        if (t.isEmpty() || l.isEmpty()) return false
        if (t.sorted() == l.sorted()) return true
        return t.sorted().joinToString("") == l.sorted().joinToString("") || t.joinToString("") == l.joinToString("")
    }

    /** Some of the markings match, such as one side of the pill. Never treated as the exact product. */
    fun partly(typed: String, label: String): Boolean {
        val t = tokens(typed); val l = tokens(label)
        return t.isNotEmpty() && l.isNotEmpty() && t.all { it in l }
    }
}

/** Reads the parts of a DailyMed label (SPL XML) that describe products and their pictures. */
object SplParser {
    private const val PRODUCT_DATA = "48780-1"
    private const val PACKAGE_LABEL = "51945-4"

    fun parse(xml: String, setId: String): List<RefProduct> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            // Labels come from the internet: never load outside files or entities.
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            isExpandEntityReferences = false
        }
        val doc = factory.newDocumentBuilder().parse(xml.byteInputStream())
        val root = doc.documentElement
        val title = child(root, "title")?.textContent?.clean().orEmpty()
        val labeler = path(root, "author", "assignedEntity", "representedOrganization", "name")?.textContent?.clean().orEmpty()

        val sections = descendants(root, "section")
        val packageImages = sections
            .filter { s -> child(s, "code")?.getAttribute("code") == PACKAGE_LABEL }
            .flatMap { s -> descendants(s, "observationMedia") }
            .mapNotNull { m -> descendants(m, "reference").firstOrNull()?.getAttribute("value")?.takeIf { it.isNotBlank() } }
            .filter { it.isImage() }
            .distinct()

        val products = mutableListOf<RefProduct>()
        sections.filter { s -> child(s, "code")?.getAttribute("code") == PRODUCT_DATA }.forEach { section ->
            children(section, "subject").forEach { subject ->
                val role = child(subject, "manufacturedProduct") ?: return@forEach
                val entity = child(role, "manufacturedProduct") ?: return@forEach
                val code = child(entity, "code")?.getAttribute("code").orEmpty()
                val packages = descendants(entity, "containerPackagedProduct")
                    .mapNotNull { child(it, "code")?.getAttribute("code")?.takeIf { c -> c.isNotBlank() } }
                    .distinct()
                val traits = children(role, "subjectOf").mapNotNull { child(it, "characteristic") }
                fun trait(name: String): Element? = traits.firstOrNull { child(it, "code")?.getAttribute("code") == name }?.let { child(it, "value") }
                val imprint = trait("SPLIMPRINT")?.textContent?.clean().orEmpty()
                val color = trait("SPLCOLOR")?.let { it.getAttribute("displayName").ifBlank { it.textContent } }?.clean().orEmpty()
                val shape = trait("SPLSHAPE")?.let { it.getAttribute("displayName").ifBlank { it.textContent } }?.clean().orEmpty()
                val size = trait("SPLSIZE")?.getAttribute("value")?.clean().orEmpty()
                val image = trait("SPLIMAGE")?.let { descendants(it, "reference").firstOrNull()?.getAttribute("value") }?.takeIf { it.isNotBlank() }
                products += RefProduct(
                    setId = setId,
                    title = title,
                    name = child(entity, "name")?.textContent?.clean().orEmpty(),
                    labeler = labeler,
                    productNdcs = listOfNotNull(code.takeIf { it.isNotBlank() }) + packages.map(Ndc::productPart).filter { it != code }.distinct(),
                    packageNdcs = packages,
                    form = child(entity, "formCode")?.getAttribute("displayName")?.clean().orEmpty(),
                    imprint = imprint,
                    color = color,
                    shape = shape,
                    sizeMm = size,
                    pillImage = image,
                    packageImages = packageImages,
                )
            }
        }
        return products
    }

    private fun String.clean() = replace(Regex("""\s+"""), " ").trim()
    private fun String.isImage() = lowercase().let { it.endsWith(".jpg") || it.endsWith(".jpeg") || it.endsWith(".png") || it.endsWith(".gif") }

    private fun children(e: Element, name: String): List<Element> {
        val out = mutableListOf<Element>()
        var n: Node? = e.firstChild
        while (n != null) {
            if (n is Element && (n.localName ?: n.nodeName) == name) out += n
            n = n.nextSibling
        }
        return out
    }

    private fun child(e: Element, name: String): Element? = children(e, name).firstOrNull()

    private fun path(e: Element, vararg names: String): Element? {
        var cur: Element = e
        for (n in names) cur = child(cur, n) ?: return null
        return cur
    }

    private fun descendants(e: Element, name: String): List<Element> {
        val list = e.getElementsByTagNameNS("*", name)
        return (0 until list.length).mapNotNull { list.item(it) as? Element }
    }
}

/**
 * Talks to DailyMed. Every call blocks, so run it off the main thread. The fetch functions can be
 * replaced in tests.
 */
class DailyMedClient(
    private val fetchText: (String) -> String? = Http::text,
    private val fetchBytes: (String) -> ByteArray? = Http::bytes,
) {
    companion object {
        const val BASE = "https://dailymed.nlm.nih.gov/dailymed/services/v2"
        const val SOURCE = "DailyMed, U.S. National Library of Medicine"
        private const val MAX_LABELS_TO_CHECK = 15

        fun imageUrl(setId: String, name: String) =
            "https://dailymed.nlm.nih.gov/dailymed/image.cfm?name=${enc(name)}&setid=${enc(setId)}"

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        private val SETID = Regex(""""setid"\s*:\s*"([0-9a-fA-F-]{36})"""")
        private val TITLE = Regex(""""title"\s*:\s*"((?:[^"\\]|\\.)*)"""")

        /** Pairs each label's set ID with its title from a /spls.json answer. */
        fun parseSpls(json: String): List<Pair<String, String>> {
            val out = mutableListOf<Pair<String, String>>()
            // Each entry is a flat object; read set ID and title from the same braces.
            Regex("""\{[^{}]*\}""").findAll(json).forEach { m ->
                val obj = m.value
                val id = SETID.find(obj)?.groupValues?.get(1) ?: return@forEach
                val title = TITLE.find(obj)?.groupValues?.get(1)?.replace("\\\"", "\"").orEmpty()
                out += id to title
            }
            return out.distinctBy { it.first }
        }
    }

    /** Looks up the exact product by the code printed on the label. */
    fun byNdc(rawNdc: String, preferPackage: Boolean): LookupResult {
        val codes = Ndc.candidates(rawNdc)
        if (codes.isEmpty()) return LookupResult.NotFound("That product code doesn't look complete. Check it against the label.")
        for (code in codes) {
            val json = fetchText("$BASE/spls.json?ndc=${enc(code)}") ?: return offline()
            val labels = parseSpls(json)
            for ((setId, _) in labels.take(3)) {
                val xml = fetchText("$BASE/spls/$setId.xml") ?: return offline()
                val products = runCatching { SplParser.parse(xml, setId) }.getOrNull().orEmpty()
                val product = products.firstOrNull { p -> p.packageNdcs.any { Ndc.same(it, code) } }
                    ?: products.firstOrNull { p -> p.productNdcs.any { it == Ndc.productPart(code) } }
                    ?: continue
                val images = imagesFor(product, preferPackage)
                if (images.isEmpty()) {
                    return LookupResult.NotFound("DailyMed knows this product (${product.name.ifBlank { product.title }}) but has no picture of it. Your own photo is kept.")
                }
                return LookupResult.Found(listOf(RefCandidate(product, images, MatchedBy.NDC, exact = true)))
            }
        }
        return LookupResult.NotFound("No product with that code was found. Check the code on the label, or search by the markings on the pill.")
    }

    /**
     * Looks for a tablet or capsule by its printed markings among the labels for this medicine.
     * Only a full match on every marking counts as the exact product.
     */
    fun byImprint(name: String, imprint: String, manufacturer: String, form: ProductForm, progress: (Int, Int) -> Unit = { _, _ -> }): LookupResult {
        val drug = searchName(name)
        if (drug.isBlank()) return LookupResult.NotFound("Add the medicine's name first.")
        if (imprint.isBlank()) return LookupResult.NotFound("Type the letters and numbers printed on the pill.")
        var labels = emptyList<Pair<String, String>>()
        if (manufacturer.isNotBlank()) {
            labels = parseSpls(fetchText("$BASE/spls.json?drug_name=${enc(drug)}&labeler=${enc(manufacturer)}&pagesize=50") ?: return offline())
        }
        if (labels.isEmpty()) {
            labels = parseSpls(fetchText("$BASE/spls.json?drug_name=${enc(drug)}&pagesize=100") ?: return offline())
        }
        val formWord = when (form) { ProductForm.TABLET -> "TABLET"; ProductForm.CAPSULE -> "CAPSULE"; else -> "" }
        val shortlist = labels
            .filter { (_, title) -> formWord.isBlank() || title.uppercase().contains(formWord) }
            .ifEmpty { labels }
            .take(MAX_LABELS_TO_CHECK)
        if (shortlist.isEmpty()) return LookupResult.NotFound("DailyMed has no labels for \"$name\". Check the spelling.")

        val partial = mutableListOf<RefCandidate>()
        shortlist.forEachIndexed { i, (setId, _) ->
            progress(i + 1, shortlist.size)
            val xml = fetchText("$BASE/spls/$setId.xml") ?: return offline()
            val products = runCatching { SplParser.parse(xml, setId) }.getOrNull().orEmpty()
            // Many labels no longer include a pill photo; the package picture and the written
            // description (color, shape, markings) still identify the exact product.
            fun hasPicture(p: RefProduct) = p.pillImage != null || p.packageImages.isNotEmpty()
            products.filter { hasPicture(it) && Imprint.matches(imprint, it.imprint) }
                .maxByOrNull { if (it.pillImage != null) 1 else 0 }?.let { p ->
                    return LookupResult.Found(listOf(RefCandidate(p, imagesFor(p, preferPackage = false), MatchedBy.IMPRINT, exact = true)))
                }
            products.filter { hasPicture(it) && Imprint.partly(imprint, it.imprint) }.forEach { p ->
                partial += RefCandidate(p, imagesFor(p, preferPackage = false), MatchedBy.IMPRINT, exact = false)
            }
        }
        if (partial.isNotEmpty()) return LookupResult.Found(partial.distinctBy { it.product.imprint + it.product.color }.take(6))
        return LookupResult.NotFound(
            "No pill with those markings was found in the labels we checked. Your own photo is kept. " +
                "If your refill looks different from before, check with your pharmacist."
        )
    }

    fun download(url: String): ByteArray? = fetchBytes(url)

    private fun imagesFor(p: RefProduct, preferPackage: Boolean): List<RefImage> {
        val pill = p.pillImage?.let { RefImage(imageUrl(p.setId, it), ImageKind.PILL, it) }
        val packages = p.packageImages.take(3).map { RefImage(imageUrl(p.setId, it), ImageKind.PACKAGE, it) }
        return if (preferPackage || pill == null) packages + listOfNotNull(pill) else listOf(pill) + packages
    }

    /** "Buprenorphine/Naloxone" is listed as "buprenorphine and naloxone". */
    private fun searchName(name: String) = name.trim().replace(Regex("""\s*/\s*"""), " and ").lowercase()

    private fun offline() = LookupResult.Failed("Couldn't reach DailyMed. Check your internet connection and try again.")
}

/** Small HTTPS helper using only java.net. */
object Http {
    private const val AGENT = "Daydose-Android/1.0"

    fun text(url: String): String? = bytes(url, 8_000_000)?.toString(Charsets.UTF_8)

    fun bytes(url: String): ByteArray? = bytes(url, 6_000_000)

    private fun bytes(url: String, limit: Int): ByteArray? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", AGENT)
        try {
            if (c.responseCode !in 200..299) return@runCatching null
            c.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16_384)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > limit) return@runCatching null
                }
                out.toByteArray()
            }
        } finally {
            c.disconnect()
        }
    }.getOrNull()
}
