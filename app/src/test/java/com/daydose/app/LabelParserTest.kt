package com.daydose.app

import com.daydose.app.data.Frequency
import com.daydose.app.data.Medication
import com.daydose.app.data.PillShape
import com.daydose.app.data.Schedule
import com.daydose.app.scan.LabelParser
import com.daydose.app.scan.ProductForm
import com.daydose.app.scan.Read
import com.daydose.app.scan.ScheduleKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek

class LabelParserTest {
    private fun parse(vararg lines: String) = LabelParser.parse(lines.toList(), DayOfWeek.THURSDAY)

    @Test fun typicalTwiceDailyLabel() {
        val d = parse(
            "CVS pharmacy",
            "RX# 4471289  DATE 12/01/26",
            "JANE DOE",
            "TAKE 1 TABLET BY MOUTH TWICE",
            "DAILY WITH FOOD",
            "METFORMIN HCL 500MG TAB",
            "QTY: 60   REFILLS: 3",
            "DR. ROBERT SMITH",
        )
        assertEquals("Metformin", d.name.value)
        assertEquals(Read.OK, d.name.read)
        assertEquals("500 mg", d.strength.value)
        assertEquals("1 tablet", d.dose.value)
        assertEquals("Take 1 tablet by mouth twice daily with food", d.directions.value)
        assertEquals(ScheduleKind.DAILY, d.schedule.kind)
        assertEquals(listOf(480, 1200), d.schedule.times)
        assertTrue(d.schedule.schedulable)
        assertEquals("With food", d.instructions)
        assertEquals(60, d.quantity)
        assertEquals("3", d.refills)
        assertEquals("4471289", d.rxNumber)
        assertEquals(PillShape.ROUND, d.shape)
        assertFalse(d.needsAttention)
    }

    @Test fun onceDailyAtBedtime() {
        val d = parse("ATORVASTATIN 40 MG TABLET", "Take one tablet by mouth at bedtime")
        assertEquals("Atorvastatin", d.name.value)
        assertEquals("40 mg", d.strength.value)
        assertEquals(ScheduleKind.DAILY, d.schedule.kind)
        assertEquals(listOf(1260), d.schedule.times)
    }

    @Test fun asNeededIsNeverScheduled() {
        val d = parse("IBUPROFEN 800MG TAB", "TAKE 1 TABLET BY MOUTH EVERY 8 HOURS AS NEEDED FOR PAIN")
        assertEquals(ScheduleKind.AS_NEEDED, d.schedule.kind)
        assertFalse(d.schedule.schedulable)
        assertEquals(Frequency.AS_NEEDED, d.schedule.frequency)
    }

    @Test fun taperAndAsDirectedAreUnclear() {
        val taper = parse("PREDNISONE 10 MG TAB", "TAKE 4 TABLETS DAILY FOR 3 DAYS THEN 2 TABLETS DAILY")
        assertEquals(ScheduleKind.UNCLEAR, taper.schedule.kind)
        assertFalse(taper.schedule.schedulable)
        assertEquals(Read.CHECK, taper.directions.read)

        val directed = parse("INSULIN GLARGINE 100 UNITS/ML", "INJECT 20 UNITS UNDER THE SKIN AS DIRECTED")
        assertEquals(ScheduleKind.UNCLEAR, directed.schedule.kind)
    }

    @Test fun everyFourHoursIsUnclear() {
        val d = parse("ALBUTEROL 2 MG TAB", "TAKE 1 TABLET BY MOUTH EVERY 4 HOURS")
        assertEquals(ScheduleKind.UNCLEAR, d.schedule.kind)
    }

    @Test fun hoursAndAbbreviations() {
        assertEquals(3, parse("AMOXICILLIN 500MG CAP", "TAKE 1 CAPSULE BY MOUTH EVERY 8 HOURS FOR 10 DAYS").schedule.times.size)
        assertEquals(4, parse("CEPHALEXIN 500MG CAP", "TAKE 1 CAPSULE BY MOUTH 4 TIMES A DAY").schedule.times.size)
        val amox = parse("AMOXICILLIN 500MG CAP", "TAKE 1 CAPSULE BY MOUTH EVERY 8 HOURS FOR 10 DAYS")
        assertTrue(amox.schedule.note.contains("10 days"))
        assertEquals(PillShape.CAPSULE, amox.shape)
        assertEquals("1 capsule", amox.dose.value)
    }

    @Test fun weeklyWithNamedDay() {
        val d = parse("ALENDRONATE 70 MG TAB", "TAKE 1 TABLET BY MOUTH ONCE A WEEK ON SUNDAY")
        assertEquals(ScheduleKind.SPECIFIC_DAYS, d.schedule.kind)
        assertEquals(Schedule.dayBit(DayOfWeek.SUNDAY), d.schedule.daysMask)
        assertEquals(Read.OK, d.schedule.read)
    }

    @Test fun weeklyWithoutDayAsksForOne() {
        val d = parse("METHOTREXATE 2.5 MG TAB", "TAKE 4 TABLETS BY MOUTH ONCE WEEKLY")
        assertEquals(ScheduleKind.SPECIFIC_DAYS, d.schedule.kind)
        assertEquals(Read.CHECK, d.schedule.read)
        assertEquals(Schedule.dayBit(DayOfWeek.THURSDAY), d.schedule.daysMask)
        assertEquals("4 tablets", d.dose.value)
        assertEquals("2.5 mg", d.strength.value)
    }

    @Test fun everyOtherDay() {
        val d = parse("FUROSEMIDE 20 MG TAB", "TAKE 1 TABLET BY MOUTH EVERY OTHER DAY")
        assertEquals(ScheduleKind.EVERY_N_DAYS, d.schedule.kind)
        assertEquals(2, d.schedule.intervalDays)
    }

    @Test fun ocrSlipsAreRepaired() {
        val d = parse("LISINOPRL 10MG TAB", "TAKE l TABLET BY MOUTH ONCE DAILY")
        assertEquals("Lisinopril", d.name.value)
        assertEquals(Read.CHECK, d.name.read)
        assertEquals("1 tablet", d.dose.value)
        assertTrue(d.needsAttention)
    }

    @Test fun unknownNameNeedsChecking() {
        val d = parse("ZORBATRIX 25 MG TABLET", "TAKE 1 TABLET BY MOUTH DAILY")
        assertEquals("Zorbatrix", d.name.value)
        assertEquals(Read.CHECK, d.name.read)
    }

    @Test fun nothingReadable() {
        val d = parse("blurry", "##", "ok")
        assertTrue(d.unreadable)
        assertEquals(Read.MISSING, d.directions.read)
        assertFalse(d.schedule.schedulable)
    }

    @Test fun missingDirectionsAreFlagged() {
        val d = parse("LOSARTAN POTASSIUM 50 MG TAB", "QTY 90")
        assertEquals("Losartan", d.name.value)
        assertEquals(Read.MISSING, d.directions.read)
        assertFalse(d.unreadable)
        assertTrue(d.needsAttention)
    }

    // A two-column pharmacy label for a film, as the text reader returns it: the patient's name,
    // Rx number, dates and a faded warning sticker sit around the directions. Names are made up.
    private val filmLabel = arrayOf(
        "30 pouches", "each containing", "1 sublingual film", "Rx only",
        "NDC 0378-8767-93",
        "Buprenorphine and",
        "JANE Q SAMPLE", "DATE 10/16/26",
        "100 MAIN ST APT 1 SPRINGFIELD FL 337000000",
        "BUPRENORPHINE/NALOX 8-2MG SL FILM",
        "MFG MYLAN",
        "PLACE 2.5 FILM UNDER",
        "THE TONGUE DAILY",
        "Children who accidentally take buprenorphine and naloxone",
        "RX 2220000-0", "EXPIRATION DATE 10/16/27",
        "QTY 75",
        "NO REFILLS - DR. A", "JOHN EXAMPLE, MD",
        "Walgreens",
        "(555) 555-0100",
    )

    @Test fun filmLabelKeepsOnlyTheDirections() {
        val d = parse(*filmLabel)
        assertEquals("Place 2.5 film under the tongue daily", d.directions.value)
        assertEquals("2.5 films", d.dose.value)
        assertEquals(Read.OK, d.dose.read)
        assertEquals(ScheduleKind.DAILY, d.schedule.kind)
        assertEquals(Frequency.DAILY, d.schedule.frequency)
        assertEquals(1, d.schedule.times.size)
        assertEquals("8-2 mg", d.strength.value)
        assertEquals("Buprenorphine/Naloxone", d.name.value)
        assertEquals("0378-8767-93", d.ndc)
        assertEquals("Mylan", d.manufacturer)
        assertEquals(ProductForm.FILM, d.form)
        assertEquals("2220000-0", d.rxNumber)
        assertEquals(75, d.quantity)
    }

    @Test fun exactExampleSentence() {
        val d = parse("PLACE 2.5 FILMS UNDER THE TONGUE DAILY")
        assertEquals("Place 2.5 films under the tongue daily", d.directions.value)
        assertEquals("2.5 films", d.dose.value)
        assertEquals(ScheduleKind.DAILY, d.schedule.kind)
    }

    @Test fun directionsWrappedWithFieldsBetweenTheLines() {
        // Columns read interleaved: the Rx number and expiry land between the two direction lines.
        val d = parse(
            "LISINOPRIL 10 MG TABLET",
            "TAKE 1 TABLET BY MOUTH",
            "Rx# 6012345",
            "EVERY MORNING WITH WATER",
            "Exp: 12/07/27",
            "JANE Q SAMPLE",
        )
        assertEquals("Take 1 tablet by mouth every morning with water", d.directions.value)
        assertEquals("6012345", d.rxNumber)
        assertEquals("1 tablet", d.dose.value)
        assertEquals(ScheduleKind.DAILY, d.schedule.kind)
    }

    @Test fun fieldsOnTheSameLineAreCutOff() {
        val d = parse("METFORMIN 500 MG TAB", "TAKE 1 TABLET BY MOUTH TWICE DAILY RX 4471289 EXP 01/02/27")
        assertEquals("Take 1 tablet by mouth twice daily", d.directions.value)
        assertEquals("4471289", d.rxNumber)
    }

    @Test fun threeLineDirections() {
        val d = parse(
            "AMOXICILLIN 500MG CAP",
            "TAKE 1 CAPSULE BY",
            "MOUTH THREE TIMES A DAY",
            "UNTIL ALL GONE",
            "QTY 30",
        )
        assertEquals("Take 1 capsule by mouth three times a day until all gone", d.directions.value)
        assertEquals(3, d.schedule.times.size)
    }

    @Test fun takeTwoDailyLeavesTheFormBlank() {
        val d = parse("ZORBATRIX 25 MG", "TAKE TWO DAILY")
        assertEquals("2", d.dose.value)
        assertEquals(Read.CHECK, d.dose.read)
        assertEquals(ScheduleKind.DAILY, d.schedule.kind)
    }

    @Test fun blurryAmountIsLeftBlankNotGuessed() {
        // The decimal point was lost: "2 5 FILM". The dose must not become "2 films" or "1 tablet".
        val lost = parse("BUPRENORPHINE/NALOX 8-2MG SL FILM", "PLACE 2 5 FILM UNDER", "THE TONGUE DAILY")
        assertEquals("", lost.dose.value)
        assertEquals(Read.MISSING, lost.dose.read)
        assertTrue(lost.needsAttention)
        // The amount is a smudge: no directions can be found, so nothing is filled in.
        val smudge = parse("BUPRENORPHINE/NALOX 8-2MG SL FILM", "PLACE ?.% FILM UNDER", "THE TONGUE DAILY")
        assertEquals(Read.MISSING, smudge.dose.read)
        assertFalse(smudge.schedule.schedulable)
    }

    @Test fun decimalsAndFractionsArePreserved() {
        assertEquals("0.5 mL", parse("TAKE .5 ML BY MOUTH DAILY").dose.value)
        assertEquals("1 1/2 tablets", parse("TAKE 1 1/2 TABLETS BY MOUTH DAILY").dose.value)
        assertEquals("1/2 tablet", parse("TAKE 1/2 TABLET BY MOUTH AT BEDTIME").dose.value)
        assertEquals("2 strips", parse("DISSOLVE 2 STRIPS ON THE TONGUE DAILY").dose.value)
    }

    @Test fun suggestionsFromEditedDirections() {
        val s = LabelParser.suggestFromDirections("Place 2.5 films under the tongue daily")
        assertEquals("2.5 films", s.dose.value)
        assertEquals(ScheduleKind.DAILY, s.schedule.kind)
        assertEquals(ProductForm.FILM, s.form)
        val twice = LabelParser.suggestFromDirections("take 2 tablets twice a day")
        assertEquals("2 tablets", twice.dose.value)
        assertEquals(2, twice.schedule.times.size)
        val prn = LabelParser.suggestFromDirections("take 1 tablet as needed for pain")
        assertEquals(ScheduleKind.AS_NEEDED, prn.schedule.kind)
        assertEquals(Read.MISSING, LabelParser.suggestFromDirections("as your doctor told you").dose.read)
    }

    @Test fun findsExistingMedication() {
        val meds = listOf(
            Medication(id = 1, name = "Lisinopril", strength = "10 mg", startEpochDay = 0),
            Medication(id = 2, name = "Metformin", rxNumber = "999123", startEpochDay = 0),
        )
        assertEquals(1L, LabelParser.findMatch("LISINOPRIL", "", meds)?.id)
        assertEquals(2L, LabelParser.findMatch("Glucophage", "999123", meds)?.id)
        assertNull(LabelParser.findMatch("Amlodipine", "", meds))
    }
}
