package com.daydose.app

import com.daydose.app.scan.DailyMedClient
import com.daydose.app.scan.ImageKind
import com.daydose.app.scan.Imprint
import com.daydose.app.scan.LookupResult
import com.daydose.app.scan.MatchedBy
import com.daydose.app.scan.Ndc
import com.daydose.app.scan.ProductForm
import com.daydose.app.scan.SplParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class ReferenceLookupTest {
    private val setId = "11111111-2222-3333-4444-555555555555"

    /** Shaped like a real DailyMed SPL document, trimmed to the parts the app reads. */
    private val spl = """<?xml version="1.0" encoding="UTF-8"?>
<document xmlns="urn:hl7-org:v3" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
  <title>EXAMPLOPRIL TABLETS</title>
  <author><assignedEntity><representedOrganization><name>Example Pharma Inc.</name></representedOrganization></assignedEntity></author>
  <component><structuredBody>
    <component><section>
      <code code="48780-1" codeSystem="2.16.840.1.113883.6.1" displayName="SPL PRODUCT DATA ELEMENTS SECTION"/>
      <subject><manufacturedProduct>
        <manufacturedProduct>
          <code code="12345-678" codeSystem="2.16.840.1.113883.6.69"/>
          <name>Examplopril</name>
          <formCode code="C42998" displayName="TABLET"/>
          <asContent><quantity/><containerPackagedProduct><code code="12345-678-90" codeSystem="2.16.840.1.113883.6.69"/></containerPackagedProduct></asContent>
        </manufacturedProduct>
        <subjectOf><characteristic><code code="SPLCOLOR"/><value xsi:type="CE" code="C48325" displayName="WHITE"/></characteristic></subjectOf>
        <subjectOf><characteristic><code code="SPLSHAPE"/><value xsi:type="CE" code="C48348" displayName="ROUND"/></characteristic></subjectOf>
        <subjectOf><characteristic><code code="SPLSIZE"/><value xsi:type="PQ" value="8" unit="mm"/></characteristic></subjectOf>
        <subjectOf><characteristic><code code="SPLIMPRINT"/><value xsi:type="ST">EX;10</value></characteristic></subjectOf>
        <subjectOf><characteristic><code code="SPLIMAGE"/><value xsi:type="ED" mediaType="image/jpeg"><reference value="examplopril-10.jpg"/></value></characteristic></subjectOf>
      </manufacturedProduct></subject>
      <subject><manufacturedProduct>
        <manufacturedProduct>
          <code code="12345-679" codeSystem="2.16.840.1.113883.6.69"/>
          <name>Examplopril</name>
          <formCode code="C42998" displayName="TABLET"/>
          <asContent><quantity/><containerPackagedProduct><code code="12345-679-30" codeSystem="2.16.840.1.113883.6.69"/></containerPackagedProduct></asContent>
        </manufacturedProduct>
        <subjectOf><characteristic><code code="SPLIMPRINT"/><value xsi:type="ST">EX;20</value></characteristic></subjectOf>
        <subjectOf><characteristic><code code="SPLIMAGE"/><value xsi:type="ED" mediaType="image/jpeg"><reference value="examplopril-20.jpg"/></value></characteristic></subjectOf>
      </manufacturedProduct></subject>
    </section></component>
    <component><section>
      <code code="51945-4" codeSystem="2.16.840.1.113883.6.1" displayName="PACKAGE LABEL.PRINCIPAL DISPLAY PANEL"/>
      <component><observationMedia><value xsi:type="ED" mediaType="image/jpeg"><reference value="carton.jpg"/></value></observationMedia></component>
    </section></component>
  </structuredBody></component>
</document>"""

    @Test fun ndcLayouts() {
        assertEquals(listOf("0378-8767-93"), Ndc.candidates("0378-8767-93"))
        // 11-digit pharmacy form 00378-8767-93 is the 4-4-2 code 0378-8767-93.
        assertEquals(listOf("0378-8767-93"), Ndc.candidates("00378-8767-93"))
        assertEquals(listOf("0378-8767-93"), Ndc.candidates("00378876793"))
        assertEquals(3, Ndc.candidates("1234567890").size)
        assertTrue(Ndc.candidates("12-34").isEmpty())
        assertTrue(Ndc.same("00378-8767-93", "0378-8767-93"))
        assertFalse(Ndc.same("0378-8767-93", "0378-8767-94"))
    }

    @Test fun imprintMatching() {
        assertTrue(Imprint.matches("EX 10", "EX;10"))
        assertTrue(Imprint.matches("10 ex", "EX;10"))
        assertTrue(Imprint.matches("EX10", "EX;10"))
        assertFalse(Imprint.matches("EX", "EX;10"))
        assertTrue(Imprint.partly("EX", "EX;10"))
        assertFalse(Imprint.matches("EX 20", "EX;10"))
    }

    @Test fun parsesProductsAndPictures() {
        val products = SplParser.parse(spl, setId)
        assertEquals(2, products.size)
        val p = products[0]
        assertEquals("Examplopril", p.name)
        assertEquals("Example Pharma Inc.", p.labeler)
        assertEquals(listOf("12345-678"), p.productNdcs)
        assertEquals(listOf("12345-678-90"), p.packageNdcs)
        assertEquals("TABLET", p.form)
        assertEquals("EX;10", p.imprint)
        assertEquals("WHITE", p.color)
        assertEquals("ROUND", p.shape)
        assertEquals("8", p.sizeMm)
        assertEquals("examplopril-10.jpg", p.pillImage)
        assertEquals(listOf("carton.jpg"), p.packageImages)
        assertEquals("White, round, 8 mm, marked EX / 10", p.looks)
    }

    private fun fakeClient(): DailyMedClient = DailyMedClient(
        fetchText = { url ->
            when {
                url.contains("spls.json?ndc=12345-678-90") ->
                    """{"data":[{"spl_version":3,"published_date":"Jan 01, 2026","title":"EXAMPLOPRIL TABLETS [EXAMPLE PHARMA INC.]","setid":"$setId"}],"metadata":{"total_elements":1}}"""
                url.contains("spls.json?ndc=") -> """{"data":[],"metadata":{"total_elements":0}}"""
                url.contains("spls.json?drug_name=") ->
                    """{"data":[{"title":"EXAMPLOPRIL TABLET [EXAMPLE PHARMA INC.]","setid":"$setId"}],"metadata":{}}"""
                url.endsWith("$setId.xml") -> spl
                else -> null
            }
        },
        fetchBytes = { null },
    )

    @Test fun ndcFindsTheExactProduct() {
        val r = fakeClient().byNdc("12345-0678-90", preferPackage = false)
        assertTrue(r.toString(), r is LookupResult.Found)
        val c = (r as LookupResult.Found).specific
        assertNotNull(c)
        assertEquals(MatchedBy.NDC, c!!.matchedBy)
        assertEquals("EX;10", c.product.imprint)
        assertEquals(ImageKind.PILL, c.images.first().kind)
        assertTrue(c.images.first().url.contains("name=examplopril-10.jpg"))
        assertTrue(c.images.first().url.contains("setid=$setId"))
    }

    @Test fun filmsPreferThePackagePicture() {
        val r = fakeClient().byNdc("12345-678-90", preferPackage = true) as LookupResult.Found
        assertEquals(ImageKind.PACKAGE, r.candidates.first().images.first().kind)
    }

    @Test fun unknownNdcIsNotFound() {
        assertTrue(fakeClient().byNdc("99999-999-99", preferPackage = false) is LookupResult.NotFound)
    }

    @Test fun imprintSearch() {
        val exact = fakeClient().byImprint("Examplopril", "ex 20", "", ProductForm.TABLET) as LookupResult.Found
        assertEquals("EX;20", exact.specific?.product?.imprint)
        val partial = fakeClient().byImprint("Examplopril", "EX", "", ProductForm.TABLET) as LookupResult.Found
        assertEquals(null, partial.specific)
        assertEquals(2, partial.candidates.size)
        assertTrue(fakeClient().byImprint("Examplopril", "ZZ 99", "", ProductForm.TABLET) is LookupResult.NotFound)
    }

    @Test fun offlineIsReported() {
        val c = DailyMedClient(fetchText = { null }, fetchBytes = { null })
        assertTrue(c.byNdc("12345-678-90", false) is LookupResult.Failed)
    }

    /**
     * Talks to the real DailyMed service. Skipped when the network is unreachable (so an outage
     * never breaks the build), but fails if DailyMed answers and the app can't read the answer.
     */
    @Test fun liveDailyMedLookup() {
        val probe = com.daydose.app.scan.Http.text("${DailyMedClient.BASE}/spls.json?drug_name=lisinopril&pagesize=1")
        assumeTrue("DailyMed not reachable from this machine", probe != null)
        assertTrue("DailyMed answer had no set IDs: ${probe!!.take(300)}", DailyMedClient.parseSpls(probe).isNotEmpty())

        val client = DailyMedClient()
        // A buprenorphine/naloxone tablet listed on DailyMed (NDC 0904-7009-06).
        val tablet = client.byNdc("0904-7009-06", preferPackage = false)
        println("LIVE tablet by NDC: $tablet")
        assertTrue("Tablet NDC lookup: $tablet", tablet is LookupResult.Found || tablet is LookupResult.NotFound)
        if (tablet is LookupResult.Found) {
            val c = tablet.specific!!
            val bytes = client.download(c.images.first().url)
            assertTrue("Reference image should download: ${c.images.first().url}", bytes != null && bytes.size > 1000)
        }
        // The film from the beta tester's label (NDC 0378-8767-93): a package picture is wanted.
        val film = client.byNdc("0378-8767-93", preferPackage = true)
        println("LIVE film by NDC: $film")
        assertTrue("Film NDC lookup should find the product: $film", film is LookupResult.Found)
        assertEquals(ImageKind.PACKAGE, (film as LookupResult.Found).candidates.first().images.first().kind)
        // Imprint search: the tablet above is listed with markings 54 / 122.
        val byMarks = client.byImprint("Buprenorphine/Naloxone", "122 54", "Major", ProductForm.TABLET)
        println("LIVE tablet by imprint: $byMarks")
        assertTrue("Imprint search should find the tablet: $byMarks", (byMarks as? LookupResult.Found)?.specific != null)
    }
}
