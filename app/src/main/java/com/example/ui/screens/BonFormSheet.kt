package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.BetonDefaults
import com.example.data.BonEntity
import com.example.data.SettingsEntity
import com.example.data.TarifEntity
import com.example.domain.BetonCalculator
import com.example.ui.components.DropdownSelectorField
import com.example.ui.components.MetricInlineChip
import com.example.ui.components.StatusBadge
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BonFormSheet(
    initialBon: BonEntity,
    tarifs: List<TarifEntity>,
    settings: SettingsEntity,
    availableFournisseurs: List<String>,
    onCopyPhoto: suspend (Uri) -> Pair<String, String>?,
    onScanPhoto: suspend (String, String) -> Result<BonEntity>,
    onSave: (BonEntity) -> Unit,
    onDelete: ((BonEntity) -> Unit)?,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val today = remember { SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE).format(Date()) }
    val nowTime = remember { SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date()) }

    var dateLivraison by remember { mutableStateOf(initialBon.dateLivraison.ifBlank { today }) }
    var numeroBon by remember { mutableStateOf(initialBon.numeroBonComplet) }
    var numCamion by remember { mutableStateOf(if (initialBon.numRotationCamion > 0) initialBon.numRotationCamion.toString() else "1") }
    var heureSortie by remember { mutableStateOf(initialBon.heureSortie.ifBlank { nowTime }) }
    var chauffeur by remember { mutableStateOf(initialBon.chauffeur) }
    var immatriculation by remember { mutableStateOf(initialBon.immatriculation) }
    var qteDemandee by remember { mutableStateOf(if (initialBon.quantiteDemandee > 0) initialBon.quantiteDemandee.toString() else "") }
    var qteCumul by remember { mutableStateOf(if (initialBon.quantiteLivreeCumul > 0) initialBon.quantiteLivreeCumul.toString() else "") }
    var dosage by remember { mutableStateOf(initialBon.dosage.ifBlank { "350" }) }
    var client by remember { mutableStateOf(initialBon.client) }
    var projet by remember { mutableStateOf(initialBon.projet) }
    var fournisseur by remember {
        mutableStateOf(
            if (initialBon.fournisseur == BetonDefaults.FOURNISSEUR_DEFAUT && initialBon.id.isBlank()) ""
            else initialBon.fournisseur
        )
    }
    var notes by remember { mutableStateOf(initialBon.notes) }
    var photoPath by remember { mutableStateOf(initialBon.photoPath) }
    var sourceFilename by remember { mutableStateOf(initialBon.sourceFilename) }

    var isScanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }

    fun applyExtracted(parsed: BonEntity) {
        if (parsed.dateLivraison.isNotBlank()) dateLivraison = parsed.dateLivraison
        if (parsed.numeroBonComplet.isNotBlank()) numeroBon = parsed.numeroBonComplet
        if (parsed.numRotationCamion > 0) numCamion = parsed.numRotationCamion.toString()
        if (parsed.heureSortie.isNotBlank()) heureSortie = parsed.heureSortie
        if (parsed.chauffeur.isNotBlank()) chauffeur = parsed.chauffeur
        if (parsed.immatriculation.isNotBlank()) immatriculation = parsed.immatriculation
        if (parsed.quantiteDemandee > 0) qteDemandee = parsed.quantiteDemandee.toString()
        if (parsed.quantiteLivreeCumul > 0) qteCumul = parsed.quantiteLivreeCumul.toString()
        if (parsed.dosage.isNotBlank()) dosage = parsed.dosage
        if (parsed.client.isNotBlank()) client = parsed.client
        if (parsed.projet.isNotBlank()) projet = parsed.projet
        if (parsed.fournisseur.isNotBlank() && parsed.fournisseur != BetonDefaults.FOURNISSEUR_DEFAUT) {
            fournisseur = parsed.fournisseur
        }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                scanError = null
                val copied = onCopyPhoto(uri)
                if (copied != null) {
                    photoPath = copied.first
                    sourceFilename = copied.second
                    isScanning = true
                    onScanPhoto(copied.first, copied.second)
                        .onSuccess { applyExtracted(it) }
                        .onFailure { err -> scanError = err.localizedMessage ?: "Échec de l'analyse IA." }
                    isScanning = false
                }
            }
        }
    }

    val parsedDem = BetonCalculator.parseNumber(qteDemandee)
    val parsedCumul = BetonCalculator.parseNumber(qteCumul)
    val previewPu = BetonCalculator.prixUnitaire(
        BetonCalculator.grilleMap(tarifs),
        fournisseur.ifBlank { BetonDefaults.FOURNISSEUR_DEFAUT },
        dosage,
    )
    val previewHt = BetonCalculator.round2(parsedCumul * previewPu)
    val (previewEcart, previewStatut) = BetonCalculator.calculerEcart(parsedDem, parsedCumul, settings.toleranceEcartPct)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (initialBon.id.isBlank()) "Nouveau bon de livraison" else "Modifier le bon",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (onDelete != null && initialBon.id.isNotBlank()) {
                    IconButton(
                        onClick = {
                            onDelete(initialBon)
                            onDismiss()
                        },
                        modifier = Modifier.testTag("bon_form_delete_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "Supprimer le bon",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            // Photo + Re-scan with Gemini AI
            if (!photoPath.isNullOrBlank() && File(photoPath!!).exists()) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column {
                        AsyncImage(
                            model = File(photoPath!!),
                            contentDescription = "Photo du bon de livraison",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                enabled = !isScanning,
                                onClick = {
                                    scope.launch {
                                        scanError = null
                                        isScanning = true
                                        onScanPhoto(photoPath!!, sourceFilename)
                                            .onSuccess { applyExtracted(it) }
                                            .onFailure { err -> scanError = err.localizedMessage ?: "Échec de l'analyse IA." }
                                        isScanning = false
                                    }
                                },
                                modifier = Modifier.testTag("bon_form_rescan_ai_button"),
                            ) {
                                if (isScanning) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isScanning) "Lecture..." else "Relire avec IA")
                            }
                            TextButton(
                                enabled = !isScanning,
                                onClick = {
                                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }
                            ) {
                                Text("Remplacer")
                            }
                        }
                    }
                }
            } else {
                OutlinedButton(
                    enabled = !isScanning,
                    onClick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bon_form_attach_photo_button"),
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isScanning) "Analyse Gemini..." else "Joindre et lire par IA Gemini")
                }
            }

            if (!scanError.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = scanError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            // Live calculation strip
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MetricInlineChip("PU HT", BetonCalculator.formatDa(previewPu))
                    MetricInlineChip("HT EST.", BetonCalculator.formatDa(previewHt))
                    Column(horizontalAlignment = Alignment.End) {
                        StatusBadge(previewStatut)
                        if (previewEcart != null) {
                            Text(
                                text = BetonCalculator.formatEcart(previewEcart),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = dateLivraison,
                    onValueChange = { dateLivraison = it },
                    label = { Text("Date (JJ/MM/AAAA)") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("bon_form_date_input"),
                )
                OutlinedTextField(
                    value = heureSortie,
                    onValueChange = { heureSortie = it },
                    label = { Text("Heure sortie") },
                    singleLine = true,
                    modifier = Modifier.weight(0.8f),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = numeroBon,
                    onValueChange = { numeroBon = it },
                    label = { Text("N° Bon complet") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1.3f)
                        .testTag("bon_form_numero_input"),
                )
                OutlinedTextField(
                    value = numCamion,
                    onValueChange = { numCamion = it.filter(Char::isDigit) },
                    label = { Text("Camion N°") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(0.7f),
                )
            }

            OutlinedTextField(
                value = fournisseur,
                onValueChange = { fournisseur = it },
                label = { Text("Fournisseur") },
                singleLine = true,
                supportingText = if (availableFournisseurs.isNotEmpty()) {
                    { Text("Connus : ${availableFournisseurs.take(3).joinToString(", ")}") }
                } else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bon_form_fournisseur_input"),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = client,
                    onValueChange = { client = it },
                    label = { Text("Client") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = projet,
                    onValueChange = { projet = it },
                    label = { Text("Projet / Chantier") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = qteDemandee,
                    onValueChange = { qteDemandee = it },
                    label = { Text("Qté demandée (m³)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("bon_form_qte_dem_input"),
                )
                OutlinedTextField(
                    value = qteCumul,
                    onValueChange = { qteCumul = it },
                    label = { Text("Qté cumulée (m³)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("bon_form_qte_cumul_input"),
                )
            }

            DropdownSelectorField(
                label = "Dosage (kg/m³)",
                selectedValue = dosage,
                options = BetonDefaults.DOSAGES,
                onSelected = { dosage = it },
                emptyLabel = "Autre",
                modifier = Modifier.fillMaxWidth(),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = chauffeur,
                    onValueChange = { chauffeur = it },
                    label = { Text("Chauffeur") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = immatriculation,
                    onValueChange = { immatriculation = it },
                    label = { Text("Immatriculation") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Observations (optionnel)") },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text("Annuler")
                }
                Button(
                    onClick = {
                        onSave(
                            initialBon.copy(
                                dateLivraison = dateLivraison.trim(),
                                numeroBonComplet = numeroBon.trim(),
                                numRotationCamion = numCamion.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                                chauffeur = chauffeur.trim(),
                                immatriculation = immatriculation.trim(),
                                heureSortie = heureSortie.trim(),
                                quantiteDemandee = parsedDem,
                                quantiteLivreeCumul = parsedCumul,
                                dosage = dosage.ifBlank { "Autre" },
                                client = client.trim(),
                                projet = projet.trim(),
                                fournisseur = fournisseur.trim().ifBlank { BetonDefaults.FOURNISSEUR_DEFAUT },
                                photoPath = photoPath,
                                sourceFilename = sourceFilename,
                                notes = notes.trim(),
                            )
                        )
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("bon_form_save_button"),
                ) {
                    Text("Enregistrer")
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}
