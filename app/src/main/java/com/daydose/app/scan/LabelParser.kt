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
        """(\d+(?:[.,]\d+)?(?:\s*/\s*\d+(?:[.,]\d+)?)?)\s*($UNIT)(?:\s*/\s*(\d+(?:\.\d+)?\s*)?(ML|ACT|SPRAY|HR))?(?![A-Z])""", IC,
    )
    private val FORM = Regex("""\b(TABLETS?|TABS?|CAPSULES?|CAPS?|SOLN|SOLUTION|SUSP|SUSPENSION|LIQUID|SYRUP|ELIXIR|DROPS?|OPHTH|INJ|INJECTION|PEN|SYRINGE|INHALER|HFA|CREAM|OINTMENT|PATCH|ER|XR|DR|SR|ODT|CHEW)\b""", IC)
    private val VERBS = """TAKE|GIVE|APPLY|INSTILL|INHALE|USE|PLACE|INSERT|CHEW|DISSOLVE|SPRAY|INJECT|SWALLOW|PUT|RUB"""
    private val DIRECTIONS_START = Regex("""\b($VERBS)\b\s+(\d|ONE|TWO|THREE|FOUR|HALF|A|AN|1/2|½|\()""", IC)
    private val FIELD_LINE = Regex(
        """^\s*(QTY|QUANTITY|RX\b|RX#|REFILL|NO REFILL|DR\b|DR\.|PRESCRIBER|PRESCRIBED|DATE|FILLED|FILL DATE|DISCARD|USE BY|USE BEFORE|EXP|MFG|MFR|NDC|ORIG|PHARMACIST|RPH|CAUTION|WARNING|FEDERAL LAW|GENERIC|SUBSTITUTED|PH\b|PHONE|TEL\b|\(\d{3}\)|\d{3}[-. ]\d{3}[-. ]\d{4})""", IC,
    )
    private val DOSE = Regex(
        """\b(?:$VERBS)\s+(\d+(?:\.\d+)?|1/2|½|ONE|TWO|THREE|FOUR|FIVE|HALF(?:\s+A)?|A|AN)\s+(TABLETS?|TABS?|CAPSULES?|CAPS?|PUFFS?|DROPS?|SPRAYS?|ML|MLS|TEASPOONS?|TSP|TABLESPOONS?|UNITS?|PATCH(?:ES)?|PACKETS?|SUPPOSITOR(?:Y|IES)|PILLS?|INHALATIONS?|VIALS?|APPLICATIONS?|GRAMS?)\b""",
        IC,
    )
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
        "AND", "OF", "WITH", "USE", "DAILY", "PHARMACY", "PATIENT", "NAME", "DISCARD", "AFTER", "EXP", "SUBSTITUTED",
    )

    /** Fixes common OCR slips: a lowercase L or capital I read in place of the number 1. */
    private fun clean(line: String): String = line
        .replace(Regex("""(?<![A-Za-z])[lI|](?=\s+(?:TAB|CAP|PUFF|DROP|SPRAY|TIME|PILL))""", IC), "1")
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
        val dose = findDose(directions, formSource)
        val schedule = if (directions.isBlank()) {
            ScheduleGuess(ScheduleKind.UNCLEAR, read = Read.MISSING, summary = "We couldn't find the directions on this photo.")
        } else scheduleFor(directions, today)

        val all = lines.joinToString("\n")
        val instructions = when {
            Regex("""WITH (?:FOOD|MEALS?|A MEAL|BREAKFAST|SUPPER|DINNER)""", IC).containsMatchIn(directions) -> "With food"
            Regex("""EMPTY STOMACH""", IC).containsMatchIn(all) -> "Empty stomach"
            Regex("""PLENTY OF WATER|FULL GLASS OF WATER""", IC).containsMatchIn(all) -> "With water"
            else -> ""
        }

        return LabelDraft(
            name = name,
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
        )
    }

    /** The directions start at a verb such as "Take 1" and may wrap onto a few more lines. */
    private fun findDirections(lines: List<String>): Pair<String, Set<Int>>? {
        val start = lines.indexOfFirst { DIRECTIONS_START.containsMatchIn(it) }
        if (start < 0) return null
        val first = lines[start]
        val parts = mutableListOf(first.substring(DIRECTIONS_START.find(first)!!.range.first))
        val used = mutableSetOf(start)
        var i = start + 1
        while (i < lines.size && used.size < 4) {
            val l = lines[i]
            if (FIELD_LINE.containsMatchIn(l) || DIRECTIONS_START.containsMatchIn(l) || STRENGTH.containsMatchIn(l)) break
            if (QTY.containsMatchIn(l) || RX.containsMatchIn(l) || REFILLS.containsMatchIn(l)) break
            // A short line that is only a name, such as the patient's, usually ends the directions.
            if (parts.last().endsWith(".") && !l.first().isLowerCase()) break
            parts += l
            used += i
            i++
        }
        return parts.joinToString(" ").trim().trimEnd('.', ',') to used
    }

    private fun findName(lines: List<String>): Pair<Scanned, String?> {
        // 1. A line naming a medicine we know, preferring one that also shows a strength.
        val known = lines.mapNotNull { line ->
            val hit = knownIn(line) ?: return@mapNotNull null
            Triple(hit, line, (if (STRENGTH.containsMatchIn(line)) 2 else 0) + (if (FORM.containsMatchIn(line)) 1 else 0))
        }.maxByOrNull { it.third }
        if (known != null) return Scanned(known.first, Read.OK) to known.second

        // 2. A line that looks like a drug line: words followed by a strength or a dosage form.
        val candidates = lines.filter { (STRENGTH.containsMatchIn(it) || FORM.containsMatchIn(it)) && !FIELD_LINE.containsMatchIn(it) && !QTY.containsMatchIn(it) }
        for (line in candidates) {
            val cut = listOfNotNull(STRENGTH.find(line)?.range?.first, FORM.find(line)?.range?.first).minOrNull() ?: line.length
            val words = line.substring(0, cut).split(' ', ',', '-')
                .map { it.filter { ch -> ch.isLetter() } }
                .filter { it.length >= 3 && it.uppercase() !in NOT_A_NAME }
            if (words.isEmpty()) continue
            val raw = words.take(3).joinToString(" ")
            val fuzzy = fuzzyKnown(words.first())
            return Scanned(fuzzy ?: titleCase(raw), Read.CHECK) to line
        }
        return Scanned.Missing to null
    }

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
        val num = m.groupValues[1].replace(',', '.').replace(Regex("""\s*/\s*"""), "/")
        val unit = when (val u = m.groupValues[2].uppercase()) {
            "ML" -> "mL"; "UG", "µG" -> "mcg"; "GM" -> "g"; "UNIT", "UNITS" -> "units"; "IU" -> "IU"; "MEQ" -> "mEq"; "%" -> "%"
            else -> u.lowercase()
        }
        val per = m.groupValues.getOrNull(4).orEmpty()
        val perAmount = m.groupValues.getOrNull(3).orEmpty().trim()
        val suffix = if (per.isNotBlank()) "/" + (if (perAmount.isNotBlank()) "$perAmount " else "") + (if (per.equals("ML", true)) "mL" else per.lowercase()) else ""
        return if (unit == "%") "$num%$suffix" else "$num $unit$suffix"
    }

    private fun findDose(directions: String, formSource: String): Scanned {
        DOSE.find(directions)?.let { m ->
            val amount = when (val a = m.groupValues[1].uppercase()) {
                "ONE", "A", "AN" -> "1"; "TWO" -> "2"; "THREE" -> "3"; "FOUR" -> "4"; "FIVE" -> "5"
                "HALF", "HALF A", "½" -> "1/2"
                else -> a
            }
            return Scanned("$amount ${unitWord(m.groupValues[2], amount)}", Read.OK)
        }
        val form = defaultUnit(formSource)
        return Scanned("1 $form", if (directions.isBlank()) Read.MISSING else Read.CHECK)
    }

    private fun unitWord(raw: String, amount: String): String {
        val singular = when (val u = raw.uppercase().trimEnd('S')) {
            "TABLET", "TAB" -> "tablet"; "CAPSULE", "CAP" -> "capsule"; "PUFF" -> "puff"; "DROP" -> "drop"
            "SPRAY" -> "spray"; "ML", "MLS" -> "mL"; "TEASPOON", "TSP" -> "teaspoon"; "TABLESPOON" -> "tablespoon"
            "UNIT" -> "unit"; "PATCH", "PATCHE" -> "patch"; "PACKET" -> "packet"; "PILL" -> "pill"
            "SUPPOSITORY", "SUPPOSITORIE" -> "suppository"; "INHALATION" -> "inhalation"; "VIAL" -> "vial"
            "APPLICATION" -> "application"; "GRAM" -> "gram"
            else -> u.lowercase()
        }
        val one = amount == "1" || amount == "1/2" || amount == "0.5"
        return when {
            one || singular == "mL" -> singular
            singular == "patch" -> "patches"
            singular == "suppository" -> "suppositories"
            else -> singular + "s"
        }
    }

    private fun defaultUnit(text: String): String {
        val t = text.uppercase()
        return when {
            Regex("""\bCAP""").containsMatchIn(t) -> "capsule"
            Regex("""DROP|OPHTH""").containsMatchIn(t) -> "drop"
            Regex("""SOLN|SOLUTION|SUSP|LIQUID|SYRUP|ELIXIR""").containsMatchIn(t) -> "mL"
            Regex("""INHALER|HFA""").containsMatchIn(t) -> "puff"
            else -> "tablet"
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
