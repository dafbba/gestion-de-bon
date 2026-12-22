package com.example.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BetonDefaults
import com.example.data.BetonRepository
import com.example.data.BonCalcule
import com.example.data.BonEntity
import com.example.data.BonStatusFilter
import com.example.data.ConsoDosage
import com.example.data.DashboardKpis
import com.example.data.PaiementEntity
import com.example.data.RecapLot
import com.example.data.RecapMensuel
import com.example.data.SettingsEntity
import com.example.data.SoldeFournisseur
import com.example.data.TarifEntity
import com.example.domain.BetonCalculator
import com.example.domain.ReportExporter
import com.example.firebase.BonScannerService
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class BonFilters(
    val query: String = "",
    val status: BonStatusFilter = BonStatusFilter.TOUS,
    val fournisseur: String = "",
    val client: String = "",
    val projet: String = "",
    val date: String = "",
) {
    val hasActiveFilters: Boolean
        get() = query.isNotBlank() || status != BonStatusFilter.TOUS ||
            fournisseur.isNotBlank() || client.isNotBlank() ||
            projet.isNotBlank() || date.isNotBlank()
}

data class ScanProgress(
    val isScanning: Boolean = false,
    val current: Int = 0,
    val total: Int = 0,
    val error: String? = null,
)

data class BetonUiState(
    val isLoading: Boolean = true,
    val cloudError: String? = null,
    val bonsCalcules: List<BonCalcule> = emptyList(),
    val bonsFiltres: List<BonCalcule> = emptyList(),
    val recapsLots: List<RecapLot> = emptyList(),
    val consoDosage: List<ConsoDosage> = emptyList(),
    val recapMensuel: List<RecapMensuel> = emptyList(),
    val soldesFournisseurs: List<SoldeFournisseur> = emptyList(),
    val paiements: List<PaiementEntity> = emptyList(),
    val tarifs: List<TarifEntity> = listOf(
        TarifEntity.fromMap(BetonDefaults.TARIF_DEFAUT, BetonDefaults.PU_DEFAUT, BetonDefaults.TARIF_DEFAUT_DOC_ID)
    ),
    val settings: SettingsEntity = SettingsEntity(),
    val kpis: DashboardKpis = DashboardKpis(),
    val filters: BonFilters = BonFilters(),
    val availableFournisseurs: List<String> = emptyList(),
    val availableClients: List<String> = emptyList(),
    val availableProjets: List<String> = emptyList(),
    val availableDates: List<String> = emptyList(),
    val scanProgress: ScanProgress = ScanProgress(),
)

sealed interface UiEvent {
    data class ShowMessage(val message: String) : UiEvent
    data class OpenBonEditor(val bon: BonEntity) : UiEvent
}

class BetonViewModel(
    private val repository: BetonRepository,
    private val scannerService: BonScannerService,
    private val currentUserId: String,
) : ViewModel() {

    private val filtersFlow = MutableStateFlow(BonFilters())
    private val scanProgressFlow = MutableStateFlow(ScanProgress())

    private val _events = MutableSharedFlow<UiEvent>()
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    val uiState: StateFlow<BetonUiState> = combine(
        repository.observeBons(currentUserId),
        repository.observePaiements(currentUserId),
        repository.observeTarifs(currentUserId),
        repository.observeSettings(currentUserId),
        filtersFlow,
        scanProgressFlow,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val bons = values[0] as List<BonEntity>
        @Suppress("UNCHECKED_CAST")
        val paiements = values[1] as List<PaiementEntity>
        @Suppress("UNCHECKED_CAST")
        val tarifs = values[2] as List<TarifEntity>
        val settings = values[3] as SettingsEntity
        val filters = values[4] as BonFilters
        val scanProgress = values[5] as ScanProgress

        val bonsCalcules = BetonCalculator.calculerBons(bons, tarifs, settings)
        val recapsLots = BetonCalculator.calculerRecapsLots(bonsCalcules, settings)
        val consoDosage = BetonCalculator.calculerConsoDosage(bonsCalcules)
        val recapMensuel = BetonCalculator.calculerRecapMensuel(recapsLots, paiements)
        val soldes = BetonCalculator.calculerSoldesFournisseurs(recapsLots, paiements)
        val kpis = BetonCalculator.calculerKpis(bonsCalcules, recapsLots, recapMensuel, paiements)

        val q = filters.query.trim().lowercase()
        val filtered = bonsCalcules.filter { bc ->
            val b = bc.bon
            val matchQuery = q.isEmpty() || listOf(
                b.numeroBonComplet, b.fournisseur, b.client, b.projet,
                b.chauffeur, b.immatriculation, b.dosage, b.dateLivraison,
            ).any { it.lowercase().contains(q) }
            val matchStatus = when (filters.status) {
                BonStatusFilter.TOUS -> true
                BonStatusFilter.ECARTS -> bc.enAlerte
                BonStatusFilter.OK -> bc.statutEcart == "OK"
            }
            val matchFourn = filters.fournisseur.isEmpty() || b.fournisseur.equals(filters.fournisseur, ignoreCase = true)
            val matchClient = filters.client.isEmpty() || b.client.equals(filters.client, ignoreCase = true)
            val matchProjet = filters.projet.isEmpty() || b.projet.equals(filters.projet, ignoreCase = true)
            val matchDate = filters.date.isEmpty() || b.dateLivraison == filters.date
            matchQuery && matchStatus && matchFourn && matchClient && matchProjet && matchDate
        }.sortedWith(compareByDescending<BonCalcule> { it.dateIso }.thenByDescending { it.bon.createdAt?.seconds ?: 0L })

        val supplierNames = (
            bons.map { it.fournisseur.trim() } +
                tarifs.map { it.fournisseur.trim() }.filter { it != BetonDefaults.TARIF_DEFAUT } +
                paiements.map { it.fournisseur.trim() }
            ).filter { it.isNotEmpty() }.distinct().sorted()

        BetonUiState(
            isLoading = false,
            cloudError = null,
            bonsCalcules = bonsCalcules,
            bonsFiltres = filtered,
            recapsLots = recapsLots,
            consoDosage = consoDosage,
            recapMensuel = recapMensuel,
            soldesFournisseurs = soldes,
            paiements = paiements,
            tarifs = tarifs,
            settings = settings,
            kpis = kpis,
            filters = filters,
            availableFournisseurs = supplierNames,
            availableClients = bons.map { it.client.trim() }.filter { it.isNotEmpty() }.distinct().sorted(),
            availableProjets = bons.map { it.projet.trim() }.filter { it.isNotEmpty() }.distinct().sorted(),
            availableDates = bons.map { it.dateLivraison.trim() }.filter { it.isNotEmpty() }.distinct().sortedByDescending { BetonCalculator.dateIso(it) },
            scanProgress = scanProgress,
        )
    }.catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        emit(
            BetonUiState(
                isLoading = false,
                cloudError = rootError.localizedMessage ?: "Erreur de synchronisation Firestore.",
            )
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = BetonUiState(),
    )

    fun updateFilters(transform: (BonFilters) -> BonFilters) {
        filtersFlow.value = transform(filtersFlow.value)
    }

    fun resetFilters() {
        filtersFlow.value = BonFilters()
    }

    fun dismissScanError() {
        scanProgressFlow.value = ScanProgress()
    }

    fun saveBon(bon: BonEntity) {
        viewModelScope.launch {
            repository.saveBon(bon)
                .onSuccess {
                    _events.emit(UiEvent.ShowMessage(if (bon.id.isBlank()) "Bon enregistré dans le cloud" else "Bon mis à jour"))
                }
                .onFailure { e ->
                    _events.emit(UiEvent.ShowMessage("Erreur : ${e.localizedMessage ?: "enregistrement impossible"}"))
                }
        }
    }

    fun deleteBon(bon: BonEntity) {
        viewModelScope.launch {
            repository.deleteBon(bon)
                .onSuccess { _events.emit(UiEvent.ShowMessage("Bon supprimé")) }
                .onFailure { e -> _events.emit(UiEvent.ShowMessage("Erreur : ${e.localizedMessage}")) }
        }
    }

    fun scanPhotoAndOpenEditor(uri: Uri) {
        viewModelScope.launch {
            scanProgressFlow.value = ScanProgress(isScanning = true, current = 1, total = 1)
            val copied = repository.copyPhotoToInternalStorage(uri)
            if (copied == null) {
                scanProgressFlow.value = ScanProgress(error = "Impossible d'importer la photo.")
                return@launch
            }
            val (photoPath, filename) = copied
            val result = scannerService.scanBonPhoto(photoPath, filename)
            result.onSuccess { parsedBon ->
                scanProgressFlow.value = ScanProgress()
                _events.emit(UiEvent.OpenBonEditor(parsedBon))
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Échec de la lecture IA."
                scanProgressFlow.value = ScanProgress(error = msg)
                // Open editor with attached photo so user can still adjust manually if desired
                _events.emit(
                    UiEvent.OpenBonEditor(
                        BonEntity(photoPath = photoPath, sourceFilename = filename)
                    )
                )
            }
        }
    }

    fun scanMultiplePhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (uris.size == 1) {
            scanPhotoAndOpenEditor(uris.first())
            return
        }
        viewModelScope.launch {
            var successCount = 0
            var failCount = 0
            var lastError: String? = null
            uris.forEachIndexed { index, uri ->
                scanProgressFlow.value = ScanProgress(isScanning = true, current = index + 1, total = uris.size)
                val copied = repository.copyPhotoToInternalStorage(uri)
                if (copied == null) {
                    failCount++
                    lastError = "Impossible de lire une image."
                } else {
                    val result = scannerService.scanBonPhoto(copied.first, copied.second)
                    result.onSuccess { parsedBon ->
                        repository.saveBon(parsedBon)
                            .onSuccess { successCount++ }
                            .onFailure { e ->
                                failCount++
                                lastError = e.localizedMessage
                            }
                    }.onFailure { e ->
                        failCount++
                        lastError = e.localizedMessage
                    }
                }
            }
            scanProgressFlow.value = ScanProgress(error = if (failCount > 0) lastError else null)
            _events.emit(
                UiEvent.ShowMessage(
                    if (failCount == 0) "$successCount bon(s) extrait(s) et synchronisé(s) !"
                    else "$successCount importé(s), $failCount erreur(s)."
                )
            )
        }
    }

    suspend fun copyPhotoForEditor(uri: Uri): Pair<String, String>? {
        return repository.copyPhotoToInternalStorage(uri)
    }

    suspend fun scanExistingPhotoPath(photoPath: String, filename: String): Result<BonEntity> {
        return scannerService.scanBonPhoto(photoPath, filename)
    }

    fun savePaiement(paiement: PaiementEntity) {
        viewModelScope.launch {
            repository.savePaiement(paiement)
                .onSuccess { _events.emit(UiEvent.ShowMessage(if (paiement.id.isBlank()) "Paiement enregistré" else "Paiement modifié")) }
                .onFailure { e -> _events.emit(UiEvent.ShowMessage("Erreur : ${e.localizedMessage}")) }
        }
    }

    fun deletePaiement(paiement: PaiementEntity) {
        viewModelScope.launch {
            repository.deletePaiement(paiement)
                .onSuccess { _events.emit(UiEvent.ShowMessage("Paiement supprimé")) }
                .onFailure { e -> _events.emit(UiEvent.ShowMessage("Erreur : ${e.localizedMessage}")) }
        }
    }

    fun saveTarif(tarif: TarifEntity) {
        viewModelScope.launch {
            repository.saveTarif(tarif)
                .onSuccess { _events.emit(UiEvent.ShowMessage("Tarif ${tarif.fournisseur} enregistré")) }
                .onFailure { e -> _events.emit(UiEvent.ShowMessage("Erreur : ${e.localizedMessage}")) }
        }
    }

    fun deleteTarif(tarif: TarifEntity) {
        viewModelScope.launch {
            repository.deleteTarif(tarif)
                .onSuccess { _events.emit(UiEvent.ShowMessage("Tarif supprimé")) }
                .onFailure { e -> _events.emit(UiEvent.ShowMessage("Erreur : ${e.localizedMessage}")) }
        }
    }

    fun saveSettings(settings: SettingsEntity) {
        viewModelScope.launch {
            repository.saveSettings(settings)
                .onSuccess { _events.emit(UiEvent.ShowMessage("Paramètres enregistrés")) }
                .onFailure { e -> _events.emit(UiEvent.ShowMessage("Erreur : ${e.localizedMessage}")) }
        }
    }

    fun toggleThemeMode(mode: String) {
        val current = uiState.value.settings
        viewModelScope.launch {
            repository.saveSettings(current.copy(themeMode = mode))
        }
    }

    fun clearAllRecords() {
        viewModelScope.launch {
            repository.clearAllRecords()
                .onSuccess {
                    filtersFlow.value = BonFilters()
                    _events.emit(UiEvent.ShowMessage("Données cloud effacées"))
                }
                .onFailure { e -> _events.emit(UiEvent.ShowMessage("Erreur : ${e.localizedMessage}")) }
        }
    }

    fun exportReport(context: Context) {
        val s = uiState.value
        val ok = ReportExporter.exportAndShare(
            context = context,
            bonsCalcules = s.bonsCalcules,
            recapsLots = s.recapsLots,
            consoDosage = s.consoDosage,
            recapMensuel = s.recapMensuel,
            paiements = s.paiements,
            settings = s.settings,
        )
        if (!ok) {
            viewModelScope.launch {
                _events.emit(UiEvent.ShowMessage("Erreur lors de l'export du rapport"))
            }
        }
    }
}
