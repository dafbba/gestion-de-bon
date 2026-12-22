package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.BetonDefaults
import com.example.data.SettingsEntity
import com.example.data.TarifEntity
import com.example.domain.BetonCalculator
import com.example.ui.BetonUiState
import com.example.ui.components.SectionHeader

@Composable
fun SettingsScreen(
    state: BetonUiState,
    userEmail: String,
    userDisplayName: String,
    onSignOut: () -> Unit,
    onSaveSettings: (SettingsEntity) -> Unit,
    onToggleTheme: (String) -> Unit,
    onSaveTarif: (TarifEntity) -> Unit,
    onDeleteTarif: (TarifEntity) -> Unit,
    onExportCsv: () -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = state.settings
    var pompeActive by remember(s) { mutableStateOf(s.pompeActive) }
    var forfait by remember(s) { mutableStateOf(s.forfaitPompe.toString()) }
    var seuil by remember(s) { mutableStateOf(s.seuilPompe.toString()) }
    var prixSup by remember(s) { mutableStateOf(s.prixSupPompe.toString()) }
    var tva by remember(s) { mutableStateOf(s.tvaPct.toString()) }
    var tolerance by remember(s) { mutableStateOf(s.toleranceEcartPct.toString()) }

    var editingTarif by remember { mutableStateOf<TarifEntity?>(null) }
    var isNewTarif by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }

    LaunchedEffect(s) {
        pompeActive = s.pompeActive
        forfait = s.forfaitPompe.toString()
        seuil = s.seuilPompe.toString()
        prixSup = s.prixSupPompe.toString()
        tva = s.tvaPct.toString()
        tolerance = s.toleranceEcartPct.toString()
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Text(
                    text = "Paramètres & Tarifs",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            // Google Account card
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = "Compte Google",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = userDisplayName.ifBlank { "Compte Google connecté" },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = userEmail.ifBlank { "Synchronisation cloud active" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(
                            onClick = onSignOut,
                            modifier = Modifier.testTag("settings_sign_out_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sortir")
                        }
                    }
                }
            }

            // Billing parameters
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SectionHeader(title = "Facturation, pompe & tolérance")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Frais de pompe actifs", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Appliqués par journée / chantier livré",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = pompeActive,
                                onCheckedChange = { pompeActive = it },
                                modifier = Modifier.testTag("settings_pompe_switch"),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = forfait,
                                onValueChange = { forfait = it },
                                label = { Text("Forfait pompe (DA)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = seuil,
                                onValueChange = { seuil = it },
                                label = { Text("Seuil inclus (m³)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = prixSup,
                                onValueChange = { prixSup = it },
                                label = { Text("Sup. (DA/m³)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = tva,
                                onValueChange = { tva = it },
                                label = { Text("TVA (%)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(0.7f),
                            )
                            OutlinedTextField(
                                value = tolerance,
                                onValueChange = { tolerance = it },
                                label = { Text("Tol. (%)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(0.7f),
                            )
                        }
                        Button(
                            onClick = {
                                onSaveSettings(
                                    s.copy(
                                        pompeActive = pompeActive,
                                        forfaitPompe = BetonCalculator.parseNumber(forfait),
                                        seuilPompe = BetonCalculator.parseNumber(seuil),
                                        prixSupPompe = BetonCalculator.parseNumber(prixSup),
                                        tvaPct = BetonCalculator.parseNumber(tva).coerceAtLeast(0.0),
                                        toleranceEcartPct = BetonCalculator.parseNumber(tolerance).coerceAtLeast(0.0),
                                    )
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_save_params_button"),
                        ) {
                            Text("Enregistrer les paramètres")
                        }
                    }
                }
            }

            // Supplier Tariff Grid
            item {
                SectionHeader(
                    title = "Grille tarifaire (HT DA/m³)",
                    subtitle = "La ligne « Défaut » sert de repli automatique.",
                    trailing = {
                        TextButton(
                            onClick = {
                                isNewTarif = true
                                editingTarif = TarifEntity(fournisseur = "")
                            },
                            modifier = Modifier.testTag("settings_add_tarif_button"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Ajouter")
                        }
                    }
                )
            }
            items(state.tarifs, key = { it.id.ifBlank { it.fournisseur } }) { tarif ->
                TarifRowCard(
                    tarif = tarif,
                    onEdit = {
                        isNewTarif = false
                        editingTarif = tarif
                    },
                    onDelete = if (tarif.fournisseur != BetonDefaults.TARIF_DEFAUT && tarif.id != BetonDefaults.TARIF_DEFAUT_DOC_ID) {
                        { onDeleteTarif(tarif) }
                    } else null,
                )
            }

            // Appearance
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SectionHeader(title = "Apparence")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("SYSTEM" to "Système", "LIGHT" to "Clair", "DARK" to "Sombre").forEach { (code, label) ->
                                FilterChip(
                                    selected = s.themeMode == code,
                                    onClick = { onToggleTheme(code) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("theme_chip_${code.lowercase()}"),
                                )
                            }
                        }
                    }
                }
            }

            // Export & Data
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SectionHeader(
                            title = "Export & données cloud",
                            subtitle = "Rapport CSV UTF-8 compatible Excel (détail, synthèse, dosages, mensuel, paiements, alertes).",
                        )
                        Button(
                            onClick = onExportCsv,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_export_csv_button"),
                        ) {
                            Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Exporter et partager le rapport CSV")
                        }
                        OutlinedButton(
                            onClick = { showClearDialog = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_clear_data_button"),
                        ) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Effacer tous les bons et paiements")
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(88.dp)) }
        }
    }

    editingTarif?.let { tarif ->
        TarifEditorSheet(
            initial = tarif,
            isNew = isNewTarif,
            onSave = onSaveTarif,
            onDismiss = { editingTarif = null },
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Effacer les données cloud ?") },
            text = { Text("Cette action supprime tous les bons de livraison, photos associées et paiements de votre compte. La grille tarifaire est conservée.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearAll()
                        showClearDialog = false
                    }
                ) {
                    Text("Effacer", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Annuler")
                }
            },
        )
    }
}

@Composable
private fun TarifRowCard(
    tarif: TarifEntity,
    onEdit: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tarif.fournisseur,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "250: ${BetonCalculator.formatDa(tarif.prix250)} · 300: ${BetonCalculator.formatDa(tarif.prix300)} · 350: ${BetonCalculator.formatDa(tarif.prix350)} · 400: ${BetonCalculator.formatDa(tarif.prix400)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Rounded.Edit, contentDescription = "Modifier tarif", modifier = Modifier.size(18.dp))
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Supprimer tarif",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TarifEditorSheet(
    initial: TarifEntity,
    isNew: Boolean,
    onSave: (TarifEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var nom by remember { mutableStateOf(initial.fournisseur) }
    var p150 by remember { mutableStateOf(initial.prix150.toString()) }
    var p200 by remember { mutableStateOf(initial.prix200.toString()) }
    var p250 by remember { mutableStateOf(initial.prix250.toString()) }
    var p300 by remember { mutableStateOf(initial.prix300.toString()) }
    var p350 by remember { mutableStateOf(initial.prix350.toString()) }
    var p400 by remember { mutableStateOf(initial.prix400.toString()) }
    var pAutre by remember { mutableStateOf(initial.prixAutre.toString()) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (isNew) "Nouveau tarif fournisseur" else "Modifier : ${initial.fournisseur}",
                style = MaterialTheme.typography.headlineSmall,
            )
            OutlinedTextField(
                value = nom,
                onValueChange = { nom = it },
                enabled = isNew,
                label = { Text("Nom du fournisseur") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PriceField("150 kg/m³", p150, { p150 = it }, Modifier.weight(1f))
                PriceField("200 kg/m³", p200, { p200 = it }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PriceField("250 kg/m³", p250, { p250 = it }, Modifier.weight(1f))
                PriceField("300 kg/m³", p300, { p300 = it }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PriceField("350 kg/m³", p350, { p350 = it }, Modifier.weight(1f))
                PriceField("400 kg/m³", p400, { p400 = it }, Modifier.weight(1f))
            }
            PriceField("Autre dosage", pAutre, { pAutre = it }, Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Annuler") }
                Button(
                    enabled = nom.isNotBlank(),
                    onClick = {
                        onSave(
                            initial.copy(
                                fournisseur = nom.trim(),
                                prix150 = BetonCalculator.parseNumber(p150),
                                prix200 = BetonCalculator.parseNumber(p200),
                                prix250 = BetonCalculator.parseNumber(p250),
                                prix300 = BetonCalculator.parseNumber(p300),
                                prix350 = BetonCalculator.parseNumber(p350),
                                prix400 = BetonCalculator.parseNumber(p400),
                                prixAutre = BetonCalculator.parseNumber(pAutre),
                            )
                        )
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Enregistrer")
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun PriceField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}
