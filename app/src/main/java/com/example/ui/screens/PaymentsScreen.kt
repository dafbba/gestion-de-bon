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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BetonDefaults
import com.example.data.PaiementEntity
import com.example.data.RecapMensuel
import com.example.data.SoldeFournisseur
import com.example.domain.BetonCalculator
import com.example.ui.BetonUiState
import com.example.ui.components.DropdownSelectorField
import com.example.ui.components.EmptyStateBlock
import com.example.ui.components.MetricInlineChip
import com.example.ui.components.SectionHeader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PaymentsScreen(
    state: BetonUiState,
    onSavePaiement: (PaiementEntity) -> Unit,
    onDeletePaiement: (PaiementEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Récap mensuel, 1 = Paiements
    var editingPaiement by remember { mutableStateOf<PaiementEntity?>(null) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Récap & Paiements",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "Solde global : ${BetonCalculator.formatDa(state.kpis.soldeAPayer)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.kpis.soldeAPayer > 0.01) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    Button(
                        onClick = { editingPaiement = PaiementEntity() },
                        modifier = Modifier.testTag("payments_add_button"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Payer")
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        label = { Text("Récap mensuel (${state.recapMensuel.size})") },
                        modifier = Modifier.testTag("payments_tab_recap"),
                    )
                    FilterChip(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        label = { Text("Paiements (${state.paiements.size})") },
                        modifier = Modifier.testTag("payments_tab_history"),
                    )
                }
            }

            if (selectedTab == 0) {
                if (state.soldesFournisseurs.isEmpty()) {
                    item {
                        EmptyStateBlock(
                            icon = Icons.Rounded.CalendarMonth,
                            title = "Aucun récapitulatif mensuel",
                            message = "Ajoutez des bons datés (JJ/MM/AAAA) pour générer automatiquement les totaux HT, TVA, TTC et soldes par fournisseur.",
                        )
                    }
                } else {
                    item { SectionHeader(title = "Soldes globaux par fournisseur") }
                    items(state.soldesFournisseurs, key = { "solde_${it.fournisseur}" }) { s ->
                        SupplierBalanceCard(s)
                    }

                    if (state.recapMensuel.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(6.dp))
                            SectionHeader(title = "Détail par mois")
                        }
                        items(state.recapMensuel, key = { "${it.mois}_${it.fournisseur}" }) { m ->
                            MonthlyRecapCard(m)
                        }
                    }
                }
            } else {
                if (state.paiements.isEmpty()) {
                    item {
                        EmptyStateBlock(
                            icon = Icons.Rounded.Payments,
                            title = stringResource(R.string.empty_payments_title),
                            message = stringResource(R.string.empty_payments_hint),
                            action = {
                                Button(onClick = { editingPaiement = PaiementEntity() }) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_add_payment))
                                }
                            }
                        )
                    }
                } else {
                    items(state.paiements, key = { "pay_${it.id}" }) { p ->
                        PaiementCard(
                            paiement = p,
                            onClick = { editingPaiement = p },
                            onDelete = { onDeletePaiement(p) },
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(88.dp)) }
        }
    }

    editingPaiement?.let { current ->
        PaiementFormSheet(
            initial = current,
            availableFournisseurs = state.availableFournisseurs,
            availableMonths = state.recapMensuel.map { it.mois }.distinct().sortedDescending(),
            onSave = onSavePaiement,
            onDismiss = { editingPaiement = null },
        )
    }
}

@Composable
private fun SupplierBalanceCard(solde: SoldeFournisseur) {
    val ratio = if (solde.totalTtc > 0.0) (solde.totalPaye / solde.totalTtc).toFloat().coerceIn(0f, 1f) else 0f
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = solde.fournisseur,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (solde.solde > 0.01) "Dû : ${BetonCalculator.formatDa(solde.solde)}" else "Soldé",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (solde.solde > 0.01) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { ratio },
                color = if (solde.solde > 0.01) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp)),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                MetricInlineChip("VOLUME", BetonCalculator.formatVolume(solde.volumeLivre, compact = true))
                MetricInlineChip("TOTAL TTC", BetonCalculator.formatDa(solde.totalTtc))
                MetricInlineChip("PAYÉ", BetonCalculator.formatDa(solde.totalPaye))
            }
            if (solde.payeNonAffecte > 0.0) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Dont non affecté à un mois : ${BetonCalculator.formatDa(solde.payeNonAffecte)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MonthlyRecapCard(m: RecapMensuel) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${BetonCalculator.formatMoisLabel(m.mois)} · ${m.fournisseur}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${m.nbBons} bon(s) · ${BetonCalculator.formatVolume(m.volumeLivre, compact = true)}${if (m.bonsEnEcart > 0) " · ${m.bonsEnEcart} écart(s)" else ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = BetonCalculator.formatDa(m.solde),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (m.solde > 0.01) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                MetricInlineChip("HT", BetonCalculator.formatDa(m.totalHt))
                MetricInlineChip("TVA", BetonCalculator.formatDa(m.tva))
                MetricInlineChip("TTC", BetonCalculator.formatDa(m.totalTtc))
                MetricInlineChip("PAYÉ", BetonCalculator.formatDa(m.paye))
            }
        }
    }
}

@Composable
private fun PaiementCard(
    paiement: PaiementEntity,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.AccountBalanceWallet,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(24.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = paiement.fournisseur.ifBlank { "Fournisseur" },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = listOfNotNull(
                        paiement.datePaiement.takeIf { it.isNotBlank() },
                        paiement.mode,
                        paiement.moisConcerne.takeIf { it.isNotBlank() }?.let { BetonCalculator.formatMoisLabel(it) } ?: "Non affecté",
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (paiement.reference.isNotBlank() || paiement.note.isNotBlank()) {
                    Text(
                        text = listOf(paiement.reference, paiement.note).filter { it.isNotBlank() }.joinToString(" — "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            Text(
                text = BetonCalculator.formatDa(paiement.montant),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Supprimer le paiement",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaiementFormSheet(
    initial: PaiementEntity,
    availableFournisseurs: List<String>,
    availableMonths: List<String>,
    onSave: (PaiementEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val today = remember { SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE).format(Date()) }

    var datePaiement by remember { mutableStateOf(initial.datePaiement.ifBlank { today }) }
    var fournisseur by remember { mutableStateOf(initial.fournisseur) }
    var moisConcerne by remember { mutableStateOf(initial.moisConcerne) }
    var montant by remember { mutableStateOf(if (initial.montant > 0) initial.montant.toString() else "") }
    var mode by remember { mutableStateOf(initial.mode.ifBlank { "Virement" }) }
    var reference by remember { mutableStateOf(initial.reference) }
    var note by remember { mutableStateOf(initial.note) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (initial.id.isBlank()) "Nouveau paiement" else "Modifier le paiement",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = datePaiement,
                    onValueChange = { datePaiement = it },
                    label = { Text("Date (JJ/MM/AAAA)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = montant,
                    onValueChange = { montant = it },
                    label = { Text("Montant (DA)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("payment_form_amount_input"),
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
                    .testTag("payment_form_supplier_input"),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DropdownSelectorField(
                    label = "Mode",
                    selectedValue = mode,
                    options = BetonDefaults.MODES_PAIEMENT,
                    onSelected = { mode = it },
                    emptyLabel = "Virement",
                    modifier = Modifier.weight(1f),
                )
                DropdownSelectorField(
                    label = "Mois affecté",
                    selectedValue = moisConcerne,
                    options = listOf("") + availableMonths,
                    onSelected = { moisConcerne = it },
                    emptyLabel = "Non affecté",
                    modifier = Modifier.weight(1f),
                )
            }
            OutlinedTextField(
                value = reference,
                onValueChange = { reference = it },
                label = { Text("Référence (N° chèque / virement)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Note (optionnel)") },
                maxLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text("Annuler")
                }
                Button(
                    onClick = {
                        onSave(
                            initial.copy(
                                datePaiement = datePaiement.trim(),
                                fournisseur = fournisseur.trim().ifBlank { BetonDefaults.FOURNISSEUR_DEFAUT },
                                moisConcerne = moisConcerne.trim(),
                                montant = BetonCalculator.parseNumber(montant),
                                mode = mode,
                                reference = reference.trim(),
                                note = note.trim(),
                            )
                        )
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("payment_form_save_button"),
                ) {
                    Text("Enregistrer")
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}
