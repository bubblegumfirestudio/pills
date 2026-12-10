package com.daydose.app.scan

import com.daydose.app.data.Frequency
import com.daydose.app.data.Medication
import com.daydose.app.data.PillShape
import com.daydose.app.data.Schedule
import com.daydose.app.ui.meds.CommonMeds
import java.time.DayOfWeek

/** How sure we are about one part of a scanned label. */
enum class Read { OK, CHECK, MISSING }

data class Scanned(val value: String, val read: Read) {
    companion object {
        val Missing = Scanned("", Read.MISSING)
    }
}

/** What kind of schedule the label's directions describe. */
enum class ScheduleKind { DAILY, SPECIFIC_DAYS, EVERY_N_DAYS, AS_NEEDED, UNCLEAR }

data class ScheduleGuess(
    val kind: ScheduleKind,
    /** Suggested reminder times, minutes after midnight. Empty when nothing should be scheduled. */
    val times: List<Int> = emptyList(),
    val daysMask: Int = 0b1111111,
    val intervalDays: Int = 1,
    val read: Read = Read.OK,
    /** A plain sentence saying what we understood, shown to the person. */
    val summary: String = "",
    /** Something the person should know, such as a course length or a missing weekday. */
    val note: String = "",
) {
    /** Only clear, regular schedules are turned into reminders automatically. */
    val schedulable: Boolean get() = kind != ScheduleKind.AS_NEEDED && kind != ScheduleKind.UNCLEAR && times.isNotEmpty()

    val frequency: Frequency
        get() = when (kind) {
            ScheduleKind.DAILY -> Frequency.DAILY
            ScheduleKind.SPECIFIC_DAYS -> Frequency.SPECIFIC_DAYS
            ScheduleKind.EVERY_N_DAYS -> Frequency.EVERY_N_DAYS
            ScheduleKind.AS_NEEDED, ScheduleKind.UNCLEAR -> Frequency.AS_NEEDED
        }
}

/** The physical kind of product, which decides how a reference photo can be found. */
enum class ProductForm(val label: String) {
    TABLET("tablet"), CAPSULE("capsule"), FILM("film"), LIQUID("liquid"), OTHER("other"), UNKNOWN("");

    /** Tablets and capsules carry printed markings (an imprint) that identify the exact product. */
    val hasImprint: Boolean get() = this == TABLET || this == CAPSULE || this == UNKNOWN

    companion object {
        fun of(label: String) = entries.firstOrNull { it.label.equals(label, true) && label.isNotBlank() } ?: UNKNOWN
    }
}

/** Dose and schedule worked out from a line of directions, offered to the person to confirm. */
data class DirectionsSuggestion(val dose: Scanned, val schedule: ScheduleGuess, val form: ProductForm)

/** An editable first draft of a medication, filled in from the text on a prescription label. */
data class LabelDraft(
    val name: Scanned,
    val strength: Scanned,
    val dose: Scanned,
    /** The directions exactly as printed, kept for comparison. */
    val directions: Scanned,
    val schedule: ScheduleGuess,
    val instructions: String = "",
    val quantity: Int? = null,
    val refills: String = "",
    val rxNumber: String = "",
    val prescriber: String = "",
    val pharmacy: String = "",
    val shape: PillShape? = null,
    val lines: List<String> = emptyList(),
    /** The product code (NDC) printed on the label, as read, or blank. */
    val ndc: String = "",
    /** The maker named on the label, such as "Teva", or blank. */
    val manufacturer: String = "",
    /** The kind of product: tablet, capsule, film and so on. */
    val form: ProductForm = ProductForm.UNKNOWN,
    /**
     * An amount the directions give without saying of what ("Take two daily"), or one the text
     * reader had to repair. It is shown as a hint only: the dose itself is left blank.
     */
    val doseHint: String = "",
) {
    /** True when nothing useful could be read, so the person should retake the photo or type it in. */
    val unreadable: Boolean get() = name.read == Read.MISSING && directions.read == Read.MISSING

    val needsAttention: Boolean
        get() = listOf(name.read, strength.read, dose.read, directions.read, schedule.read).any { it != Read.OK }

    /** Higher is better. Used to pick the best of several photo rotations. */
    val score: Int
        get() = listOf(name, strength, dose, directions).sumOf { weight(it.read) } + weight(schedule.read) + lines.size.coerceAtMost(10) / 5

    private fun weight(r: Read) = when (r) { Read.OK -> 3; Read.CHECK -> 1; Read.MISSING -> 0 }
}

/**
 * Turns the lines read from a US pharmacy label into a draft. Pure Kotlin so it can be unit tested.
 * It never guesses a schedule it isn't sure of: "as needed" and unclear directions are left out
 * of automatic daily reminders.
 */
object LabelParser {
    private val IC = setOf(RegexOption.IGNORE_CASE)

    private const val UNIT = """(?:MG|MCG|µG|UG|G|GM|ML|%|UNITS?|IU|MEQ)"""
    private val STRENGTH = Regex(
        """(\d+(?:[.,]\d+)?(?:\s*[/-]\s*\d+(?:[.,]\d+)?)?)\s*($UNIT)(?:\s*/\s*(\d+(?:\.\d+)?\s*)?(ML|ACT|SPRAY|HR))?(?![A-Z])""", IC,
    )
    private val FORM = Regex("""\b(TABLETS?|FILMS?|TABS?|CAPSULES?|CAPS?|SOLN|SOLUTION|SUSP|SUSPENSION|LIQUID|SYRUP|ELIXIR|DROPS?|OPHTH|INJ|INJECTION|PEN|SYRINGE|INHALER|HFA|CREAM|OINTMENT|PATCH|ER|XR|DR|SR|ODT|CHEW)\b""", IC)
    private val VERBS = """TAKE|GIVE|APPLY|INSTILL|INHALE|USE|PLACE|INSERT|CHEW|DISSOLVE|SPRAY|INJECT|SWALLOW|PUT|RUB"""
    private val DIRECTIONS_START = Regex("""\b($VERBS)\b\s+(\d|\.\d|ONE|TWO|THREE|FOUR|HALF|A|AN|1/2|½|\()""", IC)
    private val FIELD_LINE = Regex(
        """^\s*(QTY|QUANTITY|RX\b|RX#|REFILL|NO REFILL|DR\b|DR\.|PRESCRIBER|PRESCRIBED|DATE|FILLED|FILL DATE|DISCARD|USE BY|USE BEFORE|EXP|MFG|MFR|NDC|ORIG|PHARMACIST|RPH|CAUTION|WARNING|FEDERAL LAW|GENERIC|SUBSTITUTED|PH\b|PHONE|TEL\b|\(\d{3}\)|\d{3}[-. ]\d{3}[-. ]\d{4})""", IC,
    )
    /** How much to take: "2.5", "1 1/2", "1/2", "two", "half a". */
    private const val AMOUNT = """(\d+\s+1/2|\d+(?:\.\d+)?|\.\d+|1/2|½|ONE AND (?:A )?HALF|ONE|TWO|THREE|FOUR|FIVE|SIX|HALF(?:\s+(?:OF\s+)?A)?|A|AN)"""
    private const val DOSE_UNIT = """(TABLETS?|TABS?|CAPLETS?|CAPSULES?|CAPS?|SOFTGELS?|FILMS?|STRIPS?|PUFFS?|DROPS?|SPRAYS?|ML|MLS|TEASPOONS?|TEASPOONFULS?|TSP|TABLESPOONS?|TBSP|UNITS?|PATCH(?:ES)?|PACKETS?|SACHETS?|SUPPOSITOR(?:Y|IES)|PILLS?|LOZENGES?|TROCHES?|WAFERS?|PIECES?|INHALATIONS?|VIALS?|AMPULES?|APPLICATIONS?|APPLICATORFULS?|GRAMS?|G|MG|MCG)"""
    private val DOSE = Regex("""\b(?:$VERBS)\s+$AMOUNT\s+$DOSE_UNIT\b""", IC)
    /** "Take two daily": an amount with no form written next to it. */
    private val DOSE_NO_UNIT = Regex(
        """\b(?:$VERBS)\s+(\d+(?:\.\d+)?|1/2|½|ONE|TWO|THREE|FOUR|FIVE|SIX|HALF)\s+(?=(?:BY|DAILY|ONCE|TWICE|EVERY|AT|IN|WITH|EACH|NIGHTLY|UNDER|INTO|ORALLY|SUBLINGUALLY|THREE TIMES|FOUR TIMES|TIMES)\b)""", IC,
    )
    /** Label text that never belongs in the directions: numbers, dates and other printed fields. */
    private val FIELD_TOKEN = Regex(
        """\bRX\b|\bRX#|#\s*\d|\bQTY\b|\bQUANTITY\b|\bEXP(?:IRES?|IRATION|\.)?\b|\bDATE\b|\bFILLED\b|\bFILL\b|\bREFILLS?\b|\bNDC\b|\bDISCARD\b|\bUSE (?:BY|BEFORE)\b|\bBEST BY\b|\bMFG\b|\bMFR\b|\bMANUFACTURED\b|\bDR\.\s|\bPRESCRIBER\b|\bPRESCRIBED\b|\bPHARMACIST\b|\bRPH\b|\bLOT\b|\bORIG\b|\b\d{1,2}/\d{1,2}/\d{2,4}\b|\b\d{1,2}-\d{1,2}-\d{2,4}\b|\b\d{5,}\b|\(\d{3}\)|\b\d{3}[-. ]\d{3}[-. ]\d{4}\b""",
        IC,
    )
    /** Words that appear in directions. A wrapped line made mostly of these is still the directions. */
    private val DIRECTION_WORDS = (
        "TAKE GIVE APPLY INSTILL INHALE USE PLACE INSERT CHEW DISSOLVE SPRAY INJECT SWALLOW PUT RUB DRINK MIX SHAKE WELL LET " +
            "TABLET TABLETS TAB TABS CAPLET CAPLETS CAPSULE CAPSULES CAP CAPS SOFTGEL SOFTGELS FILM FILMS STRIP STRIPS PUFF PUFFS DROP DROPS " +
            "SPRAYS ML MLS TEASPOON TEASPOONS TEASPOONFUL TSP TABLESPOON TABLESPOONS UNIT UNITS PATCH PATCHES PACKET PACKETS PILL PILLS " +
            "LOZENGE LOZENGES TROCHE TROCHES WAFER WAFERS PIECE PIECES SUPPOSITORY SUPPOSITORIES GRAM GRAMS APPLICATION APPLICATIONS " +
            "INHALATION INHALATIONS VIAL VIALS DOSE DOSES SACHET SACHETS ONE TWO THREE FOUR FIVE SIX HALF A AN " +
            "BY MOUTH ORALLY ORAL UNDER THE TONGUE SUBLINGUALLY SUBLINGUAL BETWEEN CHEEK CHEEKS GUM GUMS INTO EACH EYE EYES EAR EARS " +
            "NOSTRIL NOSTRILS NOSE SKIN AFFECTED AREA AREAS TOPICALLY THINLY THIN LAYER VAGINALLY RECTALLY SUBCUTANEOUSLY THIGH ABDOMEN ARM LUNGS " +
            "AND OR TO OF IN ON AT FOR WITH WITHOUT BEFORE AFTER DURING EVERY PER THEN UNTIL AS IF WHEN UP MORE THAN DAY DAYS DAILY " +
            "ONCE TWICE TIMES TIME HOURS HOUR HRS HR WEEK WEEKS WEEKLY MONTH MONTHLY MORNING MORNINGS EVENING EVENINGS NIGHT NIGHTLY BEDTIME NOON " +
            "MEALS MEAL FOOD BREAKFAST LUNCH DINNER SUPPER WATER GLASS FULL EMPTY STOMACH NEEDED NECESSARY REQUIRED DIRECTED " +
            "PAIN NAUSEA VOMITING SLEEP ANXIETY BLOOD PRESSURE SUGAR CHEST HEADACHE MIGRAINE FEVER ITCHING ITCH ALLERGIES ALLERGY COUGH " +
            "SHORTNESS BREATH WHEEZING CONSTIPATION DIARRHEA HEARTBURN SWELLING INFECTION MUSCLE SPASMS SPASM " +
            "ALL GONE FINISHED COMPLETELY WHOLE CRUSH MINUTES MINUTE OTHER SECOND ALTERNATING " +
            "MONDAY TUESDAY WEDNESDAY THURSDAY FRIDAY SATURDAY SUNDAY MONDAYS TUESDAYS WEDNESDAYS THURSDAYS FRIDAYS SATURDAYS SUNDAYS " +
            "AM PM QD BID TID QID PRN QHS HS PO SL"
        ).split(' ').toSet()
    /** A line ending with one of these is clearly cut off mid-sentence. */
    private val DANGLING = setOf(
        "UNDER", "THE", "A", "AN", "BY", "AND", "OR", "TO", "OF", "IN", "ON", "AT", "FOR", "WITH", "WITHOUT", "EVERY", "EACH",
        "PER", "INTO", "BETWEEN", "BEFORE", "AFTER", "AS", "TAKE", "PLACE", "USE", "APPLY", "TIMES", "ONCE", "TWICE", "THEN", "UNTIL",
    )
    /** Words that can open the next line of a sentence that already says how often. */
    private val CONTINUES = setOf(
        "WITH", "WITHOUT", "FOR", "AS", "AND", "OR", "BEFORE", "AFTER", "AT", "IN", "UNTIL", "IF", "WHEN", "THEN", "ON", "EVERY",
        "BY", "UNDER", "INTO", "TO", "DAILY", "ONCE", "TWICE", "NIGHTLY", "EACH", "DURING", "BETWEEN", "MOUTH", "ORALLY", "TONGUE",
        "SUBLINGUALLY", "DAY", "DAYS", "HOURS", "WEEK", "MORNING", "EVENING", "NIGHT", "BEDTIME", "MEALS", "FOOD", "PRN", "QHS",
    )
    private val FREQUENCY_WORDS = Regex(
        """\bDAILY\b|\bONCE\b|\bTWICE\b|\bTIMES\b|\bEVERY\b|\bNIGHTLY\b|\bWEEKLY\b|\bBEDTIME\b|AS NEEDED|\bPRN\b|\bQHS\b|\bBID\b|\bTID\b|\bQID\b|\bQD\b|A DAY\b|AT NIGHT|IN THE (?:MORNING|EVENING)""",
        IC,
    )
    private val NDC = Regex(
        """\bNDC\b\s*(?:NO\.?|#|:)?\s*[:#]?\s*(\d{4,5}\s*-\s*\d{3,4}\s*-\s*\d{1,2}|\d{10,11})|\b(\d{5}-\d{4}-\d{2}|\d{4}-\d{4}-\d{2}|\d{5}-\d{3}-\d{2}|\d{5}-\d{4}-\d{1})\b""",
        IC,
    )
    private val MAKER = Regex("""\b(?:MFG|MFR|MANUFACTURER|MANUFACTURED BY|MAKER|MADE BY|GENERIC FOR|MFD BY)\b\s*[:.]?\s*([A-Z][A-Z0-9 &.'-]{1,30})""", IC)
    private val AS_NEEDED = Regex("""AS NEEDED|\bPRN\b|IF NEEDED|WHEN NEEDED|AS REQUIRED|IF REQUIRED|NEEDED FOR|AS NECESSARY""", IC)
    private val UNCLEAR = Regex("""AS DIRECTED|\bTHEN\b|TAPER|DECREASE|INCREASE BY|SLIDING SCALE|PER PACKAGE|SEE PACKAGE|PER INSTRUCTIONS|PER DOCTOR|AS INSTRUCTED|UP TO \d|MAY REPEAT|ALTERNATE""", IC)
    private val EVERY_OTHER_DAY = Regex("""EVERY OTHER DAY|EVERY SECOND DAY|\bQOD\b""", IC)
    private val EVERY_N_DAYS = Regex("""EVERY (\d{1,2}) DAYS""", IC)
    private val WEEKLY = Regex("""ONCE (?:A|PER|EVERY|EACH) WEEK|\bWEEKLY\b|EVERY WEEK|EACH WEEK|1 TIME (?:A|PER) WEEK""", IC)
    private val PER_WEEK = Regex("""(TWO|THREE|2|3) TIMES (?:A|PER|EACH) WEEK""", IC)
    private val HOURS = Regex("""EVERY (\d{1,2}) (?:HOURS|HRS?)|\bQ(\d{1,2})H\b""", IC)
    private val FOUR = Regex("""FOUR TIMES|4 TIMES|\bQID\b""", IC)
    private val THREE = Regex("""THREE TIMES|3 TIMES|\bTID\b""", IC)
    private val TWO = Regex("""TWICE|TWO TIMES|2 TIMES|\bBID\b|MORNING AND (?:EVENING|NIGHT|AT BEDTIME)|AM AND PM""", IC)
    private val ONE = Regex("""\bONCE\b|ONE TIME|1 TIME|\bDAILY\b|EVERY DAY|EACH DAY|A DAY|\bQD\b|EVERY (?:MORNING|EVENING|NIGHT)|AT BEDTIME|AT NIGHT|IN THE (?:MORNING|EVENING)|NIGHTLY|\bQHS\b|BEFORE BED|EACH MORNING|EACH EVENING""", IC)
    private val BEDTIME = Regex("""BEDTIME|AT NIGHT|NIGHTLY|\bQHS\b|BEFORE BED|EVERY NIGHT""", IC)
    private val EVENING = Regex("""EVENING|\bPM\b|WITH SUPPER|WITH DINNER""", IC)
    private val COURSE = Regex("""FOR (\d{1,3}) DAYS|UNTIL (?:ALL )?(?:GONE|FINISHED)""", IC)
    private val QTY = Regex("""\bQ(?:TY|UANTITY)\b\s*[:.#]?\s*(\d{1,4})""", IC)
    private val REFILLS = Regex("""\bREFILLS?\b(?:\s*(?:LEFT|REMAINING))?\s*[:.]?\s*(\d{1,2}|NO|NONE)|\bNO REFILLS\b""", IC)
    private val RX = Regex("""\bRX\s*(?:NO\.?|NUMBER|#)?\s*[:#.]?\s*([0-9][0-9-]{4,12})""", IC)
    private val PRESCRIBER = Regex("""\b(?:DR\.?|PRESCRIBER|PRESCRIBED BY|DOCTOR)\s*[:.]?\s+([A-Z][A-Z .,'-]{2,40})""", IC)
    private val PHARMACY = Regex("""PHARMACY|CVS|WALGREENS|RITE AID|WALMART|KROGER|PUBLIX|COSTCO|TARGET|\bHEB\b|ALBERTSONS|SAFEWAY|MEIJER|WEGMANS|EXPRESS SCRIPTS|OPTUM|AMAZON""", IC)
    private val DAY_NAMES = mapOf(
        DayOfWeek.MONDAY to Regex("""\bMON(?:DAY)?S?\b""", IC),
        DayOfWeek.TUESDAY to Regex("""\bTUE(?:S|SDAY)?S?\b""", IC),
        DayOfWeek.WEDNESDAY to Regex("""\bWED(?:NESDAY)?S?\b""", IC),
        DayOfWeek.THURSDAY to Regex("""\bTHU(?:R|RS|RSDAY)?S?\b""", IC),
        DayOfWeek.FRIDAY to Regex("""\bFRI(?:DAY)?S?\b""", IC),
        DayOfWeek.SATURDAY to Regex("""\bSAT(?:URDAY)?S?\b""", IC),
        DayOfWeek.SUNDAY to Regex("""\bSUN(?:DAY)?S?\b""", IC),
    )
    private val NOT_A_NAME = setOf(
        "TAKE", "QTY", "QUANTITY", "RX", "REFILL", "REFILLS", "DR", "DATE", "FILLED", "NDC", "MFG", "GENERIC", "FOR",
        "BY", "MOUTH", "ORAL", "EACH", "TABLET", "TABLETS", "TAB", "TABS", "CAPSULE", "CAPSULES", "CAP", "CAPS", "THE",
        "AND", "OF", "WITH", "USE", "DAILY", "PHARMACY", "FILM", "FILMS", "SUBLINGUAL", "BUCCAL", "PATIENT", "NAME", "DISCARD", "AFTER", "EXP", "SUBSTITUTED",
    )

    /** Fixes common OCR slips: a lowercase L or capital I read in place of the number 1. */
    private fun clean(line: String): String = line
        .replace(Regex("""(?<![A-Za-z])[lI|](?=\s+(?:TAB|CAP|PUFF|DROP|SPRAY|TIME|PILL|FILM))""", IC), "1")
        .replace(Regex("""\s+"""), " ")
        .trim()

    fun parse(rawLines: List<String>, today: DayOfWeek = DayOfWeek.MONDAY): LabelDraft {
        val lines = rawLines.map(::clean).filter { it.isNotBlank() }
        val directionsResult = findDirections(lines)
        val directions = directionsResult?.first ?: ""
        val directionLines = directionsResult?.second ?: emptySet()
        val others = lines.filterIndexed { i, _ -> i !in directionLines }

        val (name, nameLine) = findName(others)
        val strength = findStrength(nameLine, others)
        val formSource = listOfNotNull(nameLine, directions.takeIf { it.isNotBlank() }).joinToString(" ")
        val shape = shapeFor(formSource)
        val form = formFor(formSource)
        val repaired = directionsWereRepaired(rawLines)
        val dose = findDose(directions, repaired)
        val doseHint = if (dose.read == Read.MISSING) findDoseHint(directions) else ""
        val schedule = if (directions.isBlank()) {
            ScheduleGuess(ScheduleKind.UNCLEAR, read = Read.MISSING, summary = "We couldn't find the directions on this photo.")
        } else scheduleFor(directions, today)

        val all = lines.joinToString("\n")
        val instructions = when {
            Regex("""WITH (?:FOOD|MEALS?|A MEAL|BREAKFAST|SUPPER|DINNER)""", IC).containsMatchIn(directions) -> "Take with food"
            Regex("""EMPTY STOMACH""", IC).containsMatchIn(all) -> "Take on an empty stomach"
            Regex("""PLENTY OF WATER|FULL GLASS OF WATER""", IC).containsMatchIn(all) -> "Take with plenty of water"
            else -> ""
        }

        return LabelDraft(
            name = if (name.read == Read.MISSING) name else name.copy(value = tidyName(name.value)),
            strength = strength,
            dose = dose,
            directions = when {
                directions.isBlank() -> Scanned.Missing
                schedule.read == Read.OK -> Scanned(sentenceCase(directions), Read.OK)
                else -> Scanned(sentenceCase(directions), Read.CHECK)
            },
            schedule = schedule,
            instructions = instructions,
            quantity = QTY.find(all)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..2000 },
            refills = REFILLS.find(all)?.let { m ->
                val v = m.groupValues.getOrNull(1).orEmpty()
                if (v.isBlank() || v.equals("NO", true) || v.equals("NONE", true)) "0" else v
            }.orEmpty(),
            rxNumber = RX.find(all)?.groupValues?.get(1)?.trim('-').orEmpty(),
            prescriber = PRESCRIBER.find(all)?.groupValues?.get(1)?.trim(' ', ',', '.')?.let(::titleCase).orEmpty(),
            pharmacy = lines.firstOrNull { PHARMACY.containsMatchIn(it) }?.let(::titleCase).orEmpty(),
            shape = shape,
            lines = lines,
            ndc = NDC.find(all)?.let { m -> (m.groupValues[1].ifBlank { m.groupValues[2] }).replace(" ", "") }.orEmpty(),
            manufacturer = MAKER.find(all)?.groupValues?.get(1)?.trim(' ', '.', ',', '-')
                ?.split(' ')?.take(3)?.joinToString(" ")?.let(::titleCase).orEmpty(),
            form = form,
            doseHint = doseHint,
        )
    }

    /**
     * Works out the dose and schedule from directions alone, for when someone edits the directions
     * by hand. The person is always asked before the result replaces anything.
     */
    fun suggestFromDirections(directions: String, today: DayOfWeek = DayOfWeek.MONDAY): DirectionsSuggestion {
        val text = clean(directions)
        val schedule = if (text.isBlank()) ScheduleGuess(ScheduleKind.UNCLEAR, read = Read.MISSING) else scheduleFor(text, today)
        return DirectionsSuggestion(findDose(text, repaired = false), schedule, formFor(text))
    }

    /** True when the l-for-1 OCR repair changed the directions, so the dose deserves a second look. */
    private fun directionsWereRepaired(rawLines: List<String>): Boolean =
        rawLines.any { Regex("""\b(?:$VERBS)\s+[lI|]\s+""", IC).containsMatchIn(it) }

    /**
     * The directions start at a verb such as "Take 1" and may wrap onto a few more lines. Only
     * the directions are kept: Rx numbers, dates, quantities and names printed beside or below
     * them are cut off, even when the label's columns are read interleaved with the directions.
     */
    private fun findDirections(lines: List<String>): Pair<String, Set<Int>>? {
        val start = lines.indexOfFirst { DIRECTIONS_START.containsMatchIn(it) }
        if (start < 0) return null
        val first = lines[start]
        val (firstPart, firstCut) = cutAtField(first.substring(DIRECTIONS_START.find(first)!!.range.first))
        val parts = mutableListOf(firstPart)
        val used = mutableSetOf(start)
        var i = start + 1
        var skipped = 0
        while (!firstCut && i < lines.size && used.size < 5 && parts.sumOf { it.length } < 220) {
            val l = lines[i]
            // A line that is only a label field (Rx number, date, quantity) may sit between two
            // wrapped direction lines when the label has two columns. Step over a couple of them.
            if (isFieldLine(l)) {
                if (++skipped > 2) break
                i++
                continue
            }
            if (DIRECTIONS_START.containsMatchIn(l) || STRENGTH.containsMatchIn(l)) break
            val (part, cut) = cutAtField(l)
            if (part.isBlank()) break
            val soFar = parts.joinToString(" ")
            if (!continuesDirections(soFar, part)) break
            parts += part
            used += i
            skipped = 0
            i++
            if (cut) break
        }
        val text = parts.joinToString(" ").replace(Regex("""\s+"""), " ").trim().trimEnd('.', ',', ';', ':', '-')
        return text to used
    }

    /** Cuts a line where label fields begin. Returns what's left and whether anything was cut. */
    private fun cutAtField(line: String): Pair<String, Boolean> {
        val m = FIELD_TOKEN.find(line) ?: return line.trim() to false
        return line.substring(0, m.range.first).trim().trimEnd('-', ',', ':', ';') to true
    }

    private fun isFieldLine(line: String): Boolean {
        if (FIELD_LINE.containsMatchIn(line)) return true
        val m = FIELD_TOKEN.find(line) ?: return false
        return line.substring(0, m.range.first).isBlank()
    }

    private fun words(text: String) = text.uppercase().split(Regex("""[^A-Z0-9/.½]+""")).filter { it.isNotBlank() }

    /** Whether a following line reads as more of the same directions. */
    private fun continuesDirections(soFar: String, next: String): Boolean {
        val nextWords = words(next).filter { w -> w.any { it.isLetter() } }
        if (nextWords.isEmpty()) return false
        val known = nextWords.count { it.trimEnd('.') in DIRECTION_WORDS }
        val ratio = known.toFloat() / nextWords.size
        val dangling = words(soFar).lastOrNull()?.trimEnd('.') in DANGLING && !soFar.trimEnd().endsWith(".")
        if (dangling) return ratio >= 0.5f
        // Once the directions say how often, only a clear continuation ("with food") is added.
        if (FREQUENCY_WORDS.containsMatchIn(soFar) || soFar.trimEnd().endsWith(".")) {
            return nextWords.first().trimEnd('.') in CONTINUES && ratio >= 0.6f
        }
        return ratio >= 0.6f
    }

    private fun findName(lines: List<String>): Pair<Scanned, String?> {
        val fixed = lines.map(::unglue)
        // 1. A line naming a medicine we know, preferring one that also shows a strength.
        val known = fixed.mapIndexedNotNull { i, line ->
            val hit = knownIn(line) ?: return@mapIndexedNotNull null
            Triple(hit, i, (if (STRENGTH.containsMatchIn(line)) 2 else 0) + (if (FORM.containsMatchIn(line)) 1 else 0))
        }.maxByOrNull { it.third }
        if (known != null) {
            val (med, i, _) = known
            // A large heading may wrap: "Buprenorphine and" on one line, "Naloxone" on the next.
            val withNext = if (i + 1 < fixed.size && Regex("""\b${Regex.escape(med.uppercase())}\s*(?:/|&|\bAND)\s*$""").containsMatchIn(fixed[i].uppercase())) {
                fixed[i] + " " + fixed[i + 1]
            } else fixed[i]
            return Scanned(withPartner(med, withNext), Read.OK) to lines[i]
        }

        // 2. A line that looks like a drug line: words followed by a strength or a dosage form.
        val candidates = fixed.withIndex().filter { (_, it) -> (STRENGTH.containsMatchIn(it) || FORM.containsMatchIn(it)) && !FIELD_LINE.containsMatchIn(it) && !QTY.containsMatchIn(it) }
        for ((i, line) in candidates) {
            val cut = listOfNotNull(STRENGTH.find(line)?.range?.first, FORM.find(line)?.range?.first).minOrNull() ?: line.length
            val head = line.substring(0, cut)
            // A combination such as "BUPRENORPHINE/NALOX" or "AMOX-CLAV" keeps both parts.
            COMBO.find(head)?.let { m ->
                val first = comboPart(head.substring(0, m.range.first) + m.groupValues[1])
                val combo = first + "/" + expand(m.groupValues[2])
                return Scanned(combo, Read.CHECK) to lines[i]
            }
            val words = head.split(' ', ',', '-')
                .map { it.filter { ch -> ch.isLetter() } }
                .filter { it.length >= 3 && it.uppercase() !in NOT_A_NAME }
            if (words.isEmpty()) continue
            // The medicine's name sits right before its strength. Salts and release types such as
            // "HCL ER" come after the name, and anything before it (a patient's name merged into
            // the line) is not part of it.
            val kept = words.dropLastWhile { it.uppercase() in NOT_PART_OF_NAME }
            if (kept.isEmpty()) continue
            val last = kept.last()
            fuzzyKnown(last)?.let { return Scanned(it, Read.CHECK) to lines[i] }
            // The text reader sometimes splits one long word in two: "UPRENOR PHINE".
            if (kept.size >= 2) fuzzyKnown(kept[kept.size - 2] + last)?.let { return Scanned(it, Read.CHECK) to lines[i] }
            val name = if (kept.size >= 2 && kept[kept.size - 2].uppercase() in NAME_PREFIXES) kept[kept.size - 2] + " " + last else last
            return Scanned(titleCase(name), Read.CHECK) to lines[i]
        }
        return Scanned.Missing to null
    }

    private val COMBO = Regex("""\b([A-Z]{4,})\s*[/-]\s*([A-Z]{3,})\b""", IC)

    /** The first half of a combination, fixing a long name the text reader split in two. */
    private fun comboPart(head: String): String {
        val words = head.split(' ', ',').map { it.filter(Char::isLetter) }.filter { it.isNotBlank() }
        val last = words.last()
        ABBREVIATIONS[last.uppercase()]?.let { return it }
        fuzzyKnown(last)?.let { return it }
        if (words.size >= 2) fuzzyKnown(words[words.size - 2] + last)?.let { return it }
        return titleCase(last)
    }

    /** Pharmacy abbreviations for the second half of a combination product. */
    private val ABBREVIATIONS = mapOf(
        "NALOX" to "Naloxone", "APAP" to "Acetaminophen", "ACETAMIN" to "Acetaminophen", "HCTZ" to "Hydrochlorothiazide",
        "HCT" to "Hydrochlorothiazide", "CLAV" to "Clavulanate", "CLAVUL" to "Clavulanate", "SMX" to "Sulfamethoxazole", "TMP" to "Trimethoprim",
        "AMOX" to "Amoxicillin",
    )

    /** Medicines that mostly appear as the second half of a combination. */
    private val PARTNERS = setOf("Naloxone", "Clavulanate", "Sulfamethoxazole", "Trimethoprim", "Sacubitril", "Carbidopa", "Levodopa", "Triamterene")

    /** Salts, release types and routes printed after a name. They are not part of the name itself. */
    private val NOT_PART_OF_NAME = setOf(
        "HCL", "HCI", "HBR", "SODIUM", "POTASSIUM", "CALCIUM", "MAGNESIUM", "MALEATE", "SUCCINATE", "SUCC", "TARTRATE", "TART",
        "MESYLATE", "BESYLATE", "CITRATE", "SULFATE", "ACETATE", "FUMARATE", "HYDROCHLORIDE", "HYCLATE", "MONOHYDRATE", "BROMIDE",
        "ER", "XR", "SR", "DR", "CR", "XL", "LA", "ODT", "EC", "DELAYED", "EXTENDED", "RELEASE", "REL", "SL", "ORAL", "SOLN", "SUSP",
    )

    /** Words that start a two-word name, such as "Sodium bicarbonate" or "Folic acid". */
    private val NAME_PREFIXES = setOf("SODIUM", "POTASSIUM", "CALCIUM", "MAGNESIUM", "FERROUS", "FOLIC", "VITAMIN", "INSULIN", "NITRO", "ISOSORBIDE")

    private fun expand(word: String): String = ABBREVIATIONS[word.uppercase()] ?: fuzzyKnown(word) ?: titleCase(word)

    /** A word that is surely a medicine: a known name, a common partner or a pharmacy abbreviation. */
    private fun recognizedPartner(word: String): String? {
        val w = word.uppercase()
        if (w in NOT_PART_OF_NAME || w in NOT_A_NAME) return null
        ABBREVIATIONS[w]?.let { return it }
        (PARTNERS + CommonMeds.map { it.substringBefore(' ') }).firstOrNull { it.equals(w, true) }?.let { return it }
        return fuzzyKnown(word)?.takeIf { it.uppercase() !in NOT_PART_OF_NAME }
    }

    /**
     * Adds the second ingredient when the label prints a combination, such as "X/Y" or "X AND Y".
     * Only a word that is surely a medicine is added after a dash or a space, so salts, the
     * patient's name and other printed text never end up in the name.
     */
    private fun withPartner(known: String, line: String): String {
        val m = Regex("""\b${Regex.escape(known.uppercase())}\s*(/|-|\bAND\b|&|\s)\s*([A-Z]{3,})(?![A-Z])""").find(line.uppercase()) ?: return known
        val sep = m.groupValues[1].trim()
        val partner = m.groupValues[2]
        if (partner in NOT_A_NAME || partner in NOT_PART_OF_NAME || FORM.matches(partner) || partner.equals(known, true)) return known
        recognizedPartner(partner)?.let { return "$known/$it" }
        // A slash or "and" clearly joins two medicines, even one Daydose doesn't know.
        return if ((sep == "/" || sep == "AND" || sep == "&") && partner.length >= 4) "$known/${titleCase(partner)}" else known
    }

    /**
     * Splits a known name from letters the text reader glued onto it: a slash read as "I", "l"
     * or "1" ("BUPRENORPHINEINALOX") or a missing space ("GABAPENTINCAP").
     */
    private fun unglue(line: String): String {
        var out = line
        GLUE_NAMES.forEach { med ->
            out = Regex("""\b(${Regex.escape(med)})([Il1|]?)([A-Za-z]{2,})""", IC).replace(out) { m ->
                val rest = m.groupValues[3]
                val slip = m.groupValues[2]
                when {
                    recognizedPartner(rest) != null -> "${m.groupValues[1]}/$rest"
                    slip.isNotEmpty() && recognizedPartner(slip + rest) != null -> "${m.groupValues[1]} $slip$rest"
                    else -> "${m.groupValues[1]} $slip$rest"
                }
            }
        }
        return out
    }

    private val GLUE_NAMES = CommonMeds.map { it.substringBefore(' ') }.filter { it.length >= 6 }.distinct().sortedByDescending { it.length }

    private fun knownIn(line: String): String? {
        val upper = line.uppercase()
        CommonMeds.sortedByDescending { it.length }.forEach { med ->
            if (Regex("""\b${Regex.escape(med.uppercase())}\b""").containsMatchIn(upper)) return med
        }
        // A two-word name such as "Metoprolol succinate" may appear as just its first word.
        CommonMeds.forEach { med ->
            val first = med.substringBefore(' ')
            if (first.length >= 5 && first != med && Regex("""\b${Regex.escape(first.uppercase())}\b""").containsMatchIn(upper)) return first
        }
        return null
    }

    /**
     * The final safety net for the name field: only the medicine's name is kept. Anything after it,
     * such as a strength, form, route, salt or other label text, is removed.
     */
    fun tidyName(name: String): String {
        val parts = name.trim().split('/').map { part ->
            val words = part.trim().split(Regex("""\s+""")).filter { it.isNotBlank() }
            val end = words.withIndex().indexOfFirst { (i, w) ->
                val u = w.uppercase().trim(',', '.', ';', ':')
                // A salt word can start a name ("Sodium bicarbonate") but never follows one.
                u.any(Char::isDigit) && !Regex("""^[A-Z]+-?\d{1,2}$""").matches(u) || FORM.matches(u) ||
                    (i > 0 && u in NOT_PART_OF_NAME) || u in NOT_A_NAME || FIELD_TOKEN.containsMatchIn(w)
            }
            (if (end < 0) words else words.take(end)).take(3).joinToString(" ")
        }.filter { it.isNotBlank() }
        return parts.joinToString("/")
    }

    /** A known name that is one or two letters away from what was read, for small OCR slips. */
    private fun fuzzyKnown(word: String): String? {
        if (word.length < 5) return null
        val w = word.lowercase()
        val limit = if (w.length >= 8) 2 else 1
        return CommonMeds.map { it.substringBefore(' ') }.distinct()
            .map { it to distance(w, it.lowercase()) }
            .filter { it.second <= limit }
            .minByOrNull { it.second }?.first
    }

    private fun distance(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) > 2) return 99
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]
            d[0] = i
            for (j in 1..b.length) {
                val tmp = d[j]
                d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return d[b.length]
    }

    private fun findStrength(nameLine: String?, lines: List<String>): Scanned {
        nameLine?.let { l -> STRENGTH.find(l)?.let { return Scanned(formatStrength(it), Read.OK) } }
        val other = lines.firstNotNullOfOrNull { l -> if (QTY.containsMatchIn(l)) null else STRENGTH.find(l) }
        return other?.let { Scanned(formatStrength(it), Read.CHECK) } ?: Scanned.Missing
    }

    private fun formatStrength(m: MatchResult): String {
        val num = m.groupValues[1].replace(',', '.').replace(Regex("""\s*/\s*"""), "/").replace(Regex("""\s*-\s*"""), "-")
        val unit = when (val u = m.groupValues[2].uppercase()) {
            "ML" -> "mL"; "UG", "µG" -> "mcg"; "GM" -> "g"; "UNIT", "UNITS" -> "units"; "IU" -> "IU"; "MEQ" -> "mEq"; "%" -> "%"
            else -> u.lowercase()
        }
        val per = m.groupValues.getOrNull(4).orEmpty()
        val perAmount = m.groupValues.getOrNull(3).orEmpty().trim()
        val suffix = if (per.isNotBlank()) "/" + (if (perAmount.isNotBlank()) "$perAmount " else "") + (if (per.equals("ML", true)) "mL" else per.lowercase()) else ""
        return if (unit == "%") "$num%$suffix" else "$num $unit$suffix"
    }

    /**
     * The amount and form written in the directions, such as "2.5 films". Decimals and the
     * label's own form are kept. "Take two daily" gives "2" with no form. When the amount can't
     * be read, the dose is left blank rather than guessed.
     */
    /**
     * The dose, only when the directions state it clearly: an amount followed by what to take,
     * such as "2.5 films". Anything less certain is left blank for the person to fill in, and
     * nothing is ever assumed (no "1 tablet" default).
     */
    private fun findDose(directions: String, repaired: Boolean): Scanned {
        if (directions.isBlank() || repaired) return Scanned.Missing
        DOSE.find(directions)?.let { m ->
            val amount = amount(m.groupValues[1])
            return Scanned("$amount ${unitWord(m.groupValues[2], amount)}", Read.OK)
        }
        return Scanned.Missing
    }

    /** What the directions seem to say when the dose itself was left blank, shown as a hint. */
    private fun findDoseHint(directions: String): String {
        if (directions.isBlank()) return ""
        DOSE.find(directions)?.let { m -> return m.value.trim() }
        DOSE_NO_UNIT.find(directions)?.let { m -> return m.value.trim() }
        return ""
    }

    private fun amount(raw: String): String = when (val a = raw.uppercase().replace(Regex("""\s+"""), " ").trim()) {
        "ONE", "A", "AN" -> "1"; "TWO" -> "2"; "THREE" -> "3"; "FOUR" -> "4"; "FIVE" -> "5"; "SIX" -> "6"
        "HALF", "HALF A", "HALF OF A", "½" -> "1/2"
        "ONE AND HALF", "ONE AND A HALF" -> "1 1/2"
        else -> if (a.startsWith(".")) "0$a" else a
    }

    private fun unitWord(raw: String, amount: String): String {
        val u = raw.uppercase()
        val singular = when (u.trimEnd('S').ifBlank { u }) {
            "TABLET", "TAB" -> "tablet"; "CAPLET" -> "caplet"; "CAPSULE", "CAP" -> "capsule"; "SOFTGEL" -> "softgel"
            "FILM" -> "film"; "STRIP" -> "strip"; "PUFF" -> "puff"; "DROP" -> "drop"
            "SPRAY" -> "spray"; "ML", "MLS", "M" -> "mL"; "TEASPOON", "TEASPOONFUL", "TSP" -> "teaspoon"; "TABLESPOON", "TBSP" -> "tablespoon"
            "UNIT" -> "unit"; "PATCH", "PATCHE" -> "patch"; "PACKET" -> "packet"; "SACHET" -> "sachet"; "PILL" -> "pill"
            "SUPPOSITORY", "SUPPOSITORIE" -> "suppository"; "INHALATION" -> "inhalation"; "VIAL" -> "vial"; "AMPULE" -> "ampule"
            "APPLICATION" -> "application"; "APPLICATORFUL" -> "applicatorful"; "GRAM", "G" -> "gram"
            "LOZENGE" -> "lozenge"; "TROCHE" -> "troche"; "WAFER" -> "wafer"; "PIECE" -> "piece"
            "MG" -> "mg"; "MCG" -> "mcg"
            else -> u.lowercase()
        }
        val one = amount == "1" || amount == "1/2" || amount == "0.5"
        return when {
            one || singular == "mL" || singular == "mg" || singular == "mcg" -> singular
            singular == "patch" -> "patches"
            singular == "suppository" -> "suppositories"
            else -> singular + "s"
        }
    }

    private fun formFor(text: String): ProductForm {
        val t = text.uppercase()
        return when {
            Regex("""\bFILMS?\b|\bSTRIPS?\b""").containsMatchIn(t) -> ProductForm.FILM
            Regex("""\bCAP(SULE)?S?\b|\bSOFTGELS?\b""").containsMatchIn(t) -> ProductForm.CAPSULE
            Regex("""\bTAB(LET)?S?\b|\bCAPLETS?\b|\bODT\b""").containsMatchIn(t) -> ProductForm.TABLET
            Regex("""SOLN|SOLUTION|SUSP|LIQUID|SYRUP|ELIXIR""").containsMatchIn(t) -> ProductForm.LIQUID
            Regex("""DROP|OPHTH|INHALER|HFA|CREAM|OINTMENT|PATCH|\bINJ|PEN\b|SYRINGE|SPRAY|GEL\b""").containsMatchIn(t) -> ProductForm.OTHER
            else -> ProductForm.UNKNOWN
        }
    }

    private fun shapeFor(text: String): PillShape? {
        val t = text.uppercase()
        return when {
            Regex("""\bCAP(SULE)?S?\b""").containsMatchIn(t) -> PillShape.CAPSULE
            Regex("""DROP|OPHTH""").containsMatchIn(t) -> PillShape.DROPS
            Regex("""\bINJ|PEN\b|SYRINGE|UNITS""").containsMatchIn(t) -> PillShape.INJECTION
            Regex("""SOLN|SOLUTION|SUSP|LIQUID|SYRUP|ELIXIR|\bML\b""").containsMatchIn(t) -> PillShape.LIQUID
            Regex("""\bTAB""").containsMatchIn(t) -> PillShape.ROUND
            else -> null
        }
    }

    fun scheduleFor(directions: String, today: DayOfWeek): ScheduleGuess {
        val d = directions.uppercase()
        val course = COURSE.find(d)?.let { m ->
            val days = m.groupValues[1]
            if (days.isNotBlank()) "The label says to take it for $days days. Pause it in Daydose when you finish."
            else "The label says to take it until it's gone. Pause it in Daydose when you finish."
        }.orEmpty()

        if (AS_NEEDED.containsMatchIn(d)) {
            return ScheduleGuess(
                ScheduleKind.AS_NEEDED,
                summary = "Take only when needed",
                note = "\"As needed\" medicines don't get daily reminders. Log a dose from Today whenever you take one.",
            )
        }
        if (UNCLEAR.containsMatchIn(d)) {
            return ScheduleGuess(
                ScheduleKind.UNCLEAR, read = Read.CHECK,
                summary = "The directions change over time or say \"as directed\"",
                note = "Daydose won't guess a schedule like this. Ask your pharmacist, then pick times yourself if you want reminders.",
            )
        }
        if (EVERY_OTHER_DAY.containsMatchIn(d)) {
            return ScheduleGuess(ScheduleKind.EVERY_N_DAYS, listOf(timeOfDay(d)), intervalDays = 2, summary = "Every other day", note = course)
        }
        EVERY_N_DAYS.find(d)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 2..30 }?.let { n ->
            return ScheduleGuess(ScheduleKind.EVERY_N_DAYS, listOf(timeOfDay(d)), intervalDays = n, summary = "Every $n days", note = course)
        }
        val namedDays = DAY_NAMES.filter { (_, r) -> r.containsMatchIn(d) }.keys
        val perWeek = PER_WEEK.find(d)
        if (WEEKLY.containsMatchIn(d) || perWeek != null || namedDays.isNotEmpty()) {
            val wanted = when (perWeek?.groupValues?.get(1)) { "TWO", "2" -> 2; "THREE", "3" -> 3; else -> 1 }
            return if (namedDays.isNotEmpty()) {
                val mask = namedDays.fold(0) { acc, day -> acc or Schedule.dayBit(day) }
                ScheduleGuess(
                    ScheduleKind.SPECIFIC_DAYS, listOf(timeOfDay(d)), daysMask = mask,
                    summary = namedDays.sorted().joinToString(", ") { it.name.lowercase().replaceFirstChar(Char::uppercase) },
                    note = course,
                )
            } else {
                ScheduleGuess(
                    ScheduleKind.SPECIFIC_DAYS, listOf(timeOfDay(d)), daysMask = Schedule.dayBit(today),
                    read = Read.CHECK,
                    summary = if (wanted == 1) "Once a week" else "$wanted times a week",
                    note = "The label doesn't say which day" + (if (wanted > 1) "s" else "") + ". Pick the day" + (if (wanted > 1) "s" else "") + " you take it.",
                )
            }
        }
        val hours = HOURS.find(d)?.let { m -> (m.groupValues[1].ifBlank { m.groupValues[2] }).toIntOrNull() }
        val perDay = when {
            FOUR.containsMatchIn(d) || hours == 6 -> 4
            THREE.containsMatchIn(d) || hours == 8 -> 3
            TWO.containsMatchIn(d) || hours == 12 -> 2
            hours == 24 || (hours == null && ONE.containsMatchIn(d)) -> 1
            else -> 0
        }
        if (perDay == 0) {
            return ScheduleGuess(
                ScheduleKind.UNCLEAR, read = Read.CHECK,
                summary = if (hours != null) "Every $hours hours" else "We couldn't tell how often",
                note = "Daydose won't guess a schedule like this. Pick times yourself if you want reminders.",
            )
        }
        val bedtime = BEDTIME.containsMatchIn(d)
        val times = when (perDay) {
            1 -> listOf(timeOfDay(d))
            2 -> listOf(480, if (bedtime) 1260 else 1200)
            3 -> listOf(480, 840, 1200)
            else -> listOf(480, 720, 960, 1200)
        }
        val summary = when (perDay) { 1 -> "Once a day"; 2 -> "Twice a day"; else -> "$perDay times a day" }
        return ScheduleGuess(ScheduleKind.DAILY, times, summary = summary, note = course)
    }

    private fun timeOfDay(d: String): Int = when {
        BEDTIME.containsMatchIn(d) -> 1260 // 9:00 PM
        EVENING.containsMatchIn(d) -> 1140 // 7:00 PM
        else -> 480 // 8:00 AM
    }

    /** An existing medication this label is probably for: same Rx number, or the same medicine name. */
    fun findMatch(name: String, rxNumber: String, meds: List<Medication>): Medication? {
        if (rxNumber.isNotBlank()) meds.firstOrNull { it.rxNumber.isNotBlank() && it.rxNumber == rxNumber }?.let { return it }
        val key = nameKey(name)
        if (key.length < 3) return null
        return meds.firstOrNull { nameKey(it.name) == key }
    }

    private fun nameKey(name: String) = name.lowercase().substringBefore(' ').filter { it.isLetter() }

    private fun titleCase(s: String) = s.lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

    private fun sentenceCase(s: String): String {
        val letters = s.filter { it.isLetter() }
        // Labels are often all capitals, which is hard to read. Keep mixed case as printed.
        if (letters.isEmpty() || letters.any { it.isLowerCase() }) return s
        return s.lowercase().replaceFirstChar { it.uppercase() }
    }
}
