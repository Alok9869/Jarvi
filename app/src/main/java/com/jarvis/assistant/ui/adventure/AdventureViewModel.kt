package com.jarvis.assistant.ui.adventure

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.data.db.ChecklistItemEntity
import com.jarvis.assistant.data.db.TripEntity
import com.jarvis.assistant.data.db.TripJournalEntity
import com.jarvis.assistant.data.db.VehicleLogEntity
import com.jarvis.assistant.data.repo.AdventureRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MotorcycleStats(
    val odometer: Double?,
    val kmPerLitre: Double?,
    val fuelSpendThisMonth: Double,
    val nextServiceKm: Double?,
    val nextServiceAt: Long?,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AdventureViewModel @Inject constructor(private val repo: AdventureRepository) : ViewModel() {
    val trips = repo.trips().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val logs = repo.vehicleLogs().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val stats: StateFlow<MotorcycleStats> = repo.vehicleLogs().map { all -> computeStats(all) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MotorcycleStats(null, null, 0.0, null, null))

    val tripId = MutableStateFlow<Long?>(null)
    val trip: StateFlow<TripEntity?> = tripId.flatMapLatest { id -> id?.let { i -> repo.trips().map { l -> l.firstOrNull { it.id == i } } } ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val checklist = tripId.flatMapLatest { id -> id?.let { repo.checklist(it) } ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val journal = tripId.flatMapLatest { id -> id?.let { repo.journal(it) } ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val tripExpenses = tripId.flatMapLatest { id -> id?.let { repo.tripExpenses(it) } ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    suspend fun saveTrip(t: TripEntity): Long = repo.saveTrip(t)
    fun deleteTrip(id: Long) = viewModelScope.launch { repo.deleteTrip(id) }
    fun saveChecklist(i: ChecklistItemEntity) = viewModelScope.launch { repo.saveChecklist(i) }
    fun deleteChecklist(id: Long) = viewModelScope.launch { repo.deleteChecklist(id) }
    fun saveJournal(j: TripJournalEntity) = viewModelScope.launch { repo.saveJournal(j) }
    fun deleteJournal(id: Long) = viewModelScope.launch { repo.deleteJournal(id) }
    fun addTripExpense(amount: Double, note: String) = viewModelScope.launch { tripId.value?.let { repo.addTripExpense(it, amount, note) } }
    fun addLog(v: VehicleLogEntity, recordExpense: Boolean) = viewModelScope.launch { repo.addVehicleLog(v, recordExpense) }
    fun deleteLog(id: Long) = viewModelScope.launch { repo.deleteVehicle(id) }

    companion object {
        /** Mileage from consecutive full fills: distance between fills / litres added at the later fill. */
        fun computeStats(all: List<VehicleLogEntity>, now: Long = System.currentTimeMillis()): MotorcycleStats {
            val odo = all.mapNotNull { it.odometerKm }.maxOrNull()
            val fills = all.filter { it.kind == "FUEL" && it.odometerKm != null && (it.liters ?: 0.0) > 0 }.sortedBy { it.odometerKm }
            val kmpl = if (fills.size >= 2) {
                val distance = fills.last().odometerKm!! - fills.first().odometerKm!!
                val litres = fills.drop(1).sumOf { it.liters!! }
                if (distance > 0 && litres > 0) distance / litres else null
            } else null
            val monthStart = java.time.LocalDate.now().withDayOfMonth(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            val spend = all.filter { it.kind == "FUEL" && it.at >= monthStart && it.at <= now }.sumOf { it.cost ?: 0.0 }
            val service = all.filter { it.kind == "SERVICE" }.maxByOrNull { it.at }
            return MotorcycleStats(odo, kmpl, spend, service?.nextServiceKm, service?.nextServiceAt)
        }
    }
}
