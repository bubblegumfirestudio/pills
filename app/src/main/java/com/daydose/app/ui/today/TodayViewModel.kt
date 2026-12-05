package com.daydose.app.ui.today

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.daydose.app.container
import com.daydose.app.data.Appointment
import com.daydose.app.data.Contact
import com.daydose.app.data.DaySummary
import com.daydose.app.data.DoseItem
import com.daydose.app.data.DoseState
import com.daydose.app.data.Frequency
import com.daydose.app.data.Medication
import com.daydose.app.data.Schedule
import com.daydose.app.data.streakOf
import com.daydose.app.reminders.DoseActions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

data class TodayState(
    val loading: Boolean = true,
    val date: LocalDate = LocalDate.now(),
    val items: List<DoseItem> = emptyList(),
    val asNeeded: List<Medication> = emptyList(),
    val week: List<DaySummary> = emptyList(),
    val refills: List<Pair<Medication, Int>> = emptyList(),
    val hasMeds: Boolean = false,
    val streak: Int = 0,
    val now: Long = System.currentTimeMillis(),
    val care: CareInfo = CareInfo(),
) {
    val taken get() = items.count { it.state == DoseState.TAKEN && it.med.frequency != Frequency.AS_NEEDED }
    val total get() = items.count { it.med.frequency != Frequency.AS_NEEDED }
    val next: DoseItem? get() = items.firstOrNull { it.state == DoseState.DUE || it.state == DoseState.OVERDUE || it.state == DoseState.UPCOMING }
}

/** Appointments for the selected day, the next one coming up, and saved contacts. */
data class CareInfo(
    val dayAppointments: List<Appointment> = emptyList(),
    val upcoming: Appointment? = null,
    val contacts: Map<Long, Contact> = emptyMap(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(app: Application) : AndroidViewModel(app) {
    private val c = app.container
    private val zone: ZoneId get() = ZoneId.systemDefault()

    val selectedDate = MutableStateFlow(LocalDate.now())
    private val streak = MutableStateFlow(0)

    /** Ticks every 30 s so "due" and "in 25 minutes" stay fresh. */
    private val clock = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(30_000)
        }
    }

    private val dayItems = selectedDate.flatMapLatest { date ->
        c.doses.observeDay(date, zone) { System.currentTimeMillis() }
    }

    private val weekFlow = selectedDate.flatMapLatest { date ->
        val monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val (from, _) = Schedule.dayBounds(monday, zone)
        val (_, to) = Schedule.dayBounds(monday.plusDays(6), zone)
        combine(c.db.medicationDao().observeActive(), c.db.doseLogDao().observeBetween(from, to)) { meds, logs ->
            (0..6).map { i ->
                val d = monday.plusDays(i.toLong())
                val items = c.doses.buildDay(d, zone, meds, logs, System.currentTimeMillis())
                    .filter { it.med.frequency != Frequency.AS_NEEDED }
                DaySummary(d, items.size, items.count { it.state == DoseState.TAKEN }, items.count { it.state == DoseState.SKIPPED })
            }
        }
    }

    private val careFlow = combine(
        selectedDate.flatMapLatest { date ->
            val (from, to) = Schedule.dayBounds(date, zone)
            c.db.careDao().observeAppointmentsBetween(from, to)
        },
        c.db.careDao().observeAppointmentsFrom(Schedule.dayBounds(LocalDate.now(), zone).first),
        c.db.careDao().observeContacts(),
    ) { day, upcoming, contacts ->
        val now = System.currentTimeMillis()
        CareInfo(
            dayAppointments = day,
            upcoming = upcoming.firstOrNull { it.startsAt > now && it.startsAt < now + 14 * 86_400_000L },
            contacts = contacts.associateBy { it.id },
        )
    }

    val state: StateFlow<TodayState> = combine(
        selectedDate, dayItems, c.db.medicationDao().observeActive(), weekFlow,
        combine(clock, streak, careFlow) { now, s, care -> Triple(now, s, care) },
    ) { date, items, meds, week, (now, s, care) ->
        val refreshed = items.map { it.copy(state = c.doses.stateOf(it.scheduledAt, it.log, now)) }
        TodayState(
            loading = false,
            date = date,
            items = refreshed,
            asNeeded = meds.filter { it.frequency == Frequency.AS_NEEDED },
            week = week,
            refills = meds.filter { Schedule.needsRefill(it) }.map { it to (Schedule.daysOfSupply(it) ?: 0) },
            hasMeds = meds.isNotEmpty(),
            streak = s,
            now = now,
            care = care,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayState())

    init {
        viewModelScope.launch {
            dayItems.collect { refreshStreak() }
        }
    }

    private suspend fun refreshStreak() {
        val today = LocalDate.now()
        streak.value = streakOf(c.doses.summaries(today.minusDays(180), today, zone))
    }

    fun select(date: LocalDate) { selectedDate.value = date }

    fun take(item: DoseItem) = act(item.scheduledAt) {
        // Logging a past day assumes it was taken on time; the time can be changed after.
        val isPastDay = Schedule.localDate(item.scheduledAt, zone).isBefore(LocalDate.now())
        c.doses.markTaken(item.med.id, item.scheduledAt, if (isPastDay) item.scheduledAt else System.currentTimeMillis())
    }

    /** Records the dose as taken at [minutesOfDay] on the dose's own day. */
    fun takeAt(item: DoseItem, minutesOfDay: Int) = act(item.scheduledAt) {
        val date = Schedule.localDate(item.scheduledAt, zone)
        var at = Schedule.toMillis(date, minutesOfDay, zone)
        // A late-night dose taken after midnight belongs to the next calendar day.
        if (at < item.scheduledAt - 12 * 3_600_000L) at += 24 * 3_600_000L
        c.doses.markTaken(item.med.id, item.scheduledAt, at.coerceAtMost(System.currentTimeMillis()))
    }

    fun shiftWeek(weeks: Long) { selectedDate.value = selectedDate.value.plusWeeks(weeks) }
    fun skip(item: DoseItem) = act(item.scheduledAt) { c.doses.markSkipped(item.med.id, item.scheduledAt) }
    fun undo(item: DoseItem) = act(item.scheduledAt) { c.doses.undo(item.med.id, item.scheduledAt) }
    fun logAsNeeded(med: Medication) = viewModelScope.launch { c.doses.logAsNeeded(med.id) }

    private fun act(at: Long, block: suspend () -> Unit) = viewModelScope.launch {
        block()
        DoseActions.afterChange(getApplication(), at)
    }
}
