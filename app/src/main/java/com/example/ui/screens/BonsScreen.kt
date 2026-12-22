package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.BonCalcule
import com.example.data.BonStatusFilter
import com.example.domain.BetonCalculator
import com.example.ui.BetonUiState
import com.example.ui.BonFilters
import com.example.ui.components.DropdownSelectorField
import com.example.ui.components.EmptyStateBlock
import com.example.ui.components.MetricInlineChip
import com.example.ui.components.StatusBadge
import java.io.File

@Composable
fun BonsScreen(
    state: BetonUiState,
    onUpdateFilters: ((BonFilters) -> BonFilters) -> Unit,
    onResetFilters: () -> Unit,
    onNewBon: () -> Unit,
    onScanPhotos: () -> Unit,
    onEditBon: (BonCalcule) -> Unit,
    onDeleteBon: (BonCalcule) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAdvancedFilters by remember { mutableStateOf(false) }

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
                            text = "Bons de livraison",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "${state.bonsFiltres.size} affiché(s) sur ${state.bonsCalcules.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        enabled = !state.scanProgress.isScanning,
                        onClick = onScanPhotos,
                        modifier = Modifier.testTag("bons_scan_ai_button"),
                    ) {
                        if (state.scanProgress.isScanning) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = "Scanner des bons par IA Gemini",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    IconButton(
                        onClick = { showAdvancedFilters = !showAdvancedFilters },
                        modifier = Modifier.testTag("bons_toggle_filters_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FilterList,
                            contentDescription = "Filtres avancés",
                            tint = if (showAdvancedFilters || state.filters.hasActiveFilters) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }

            if (state.scanProgress.isScanning) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(12.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Lecture IA Gemini (${state.scanProgress.current}/${state.scanProgress.total})...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = state.filters.query,
                    onValueChange = { q -> onUpdateFilters { it.copy(query = q) } },
                    placeholder = { Text("Rechercher N° bon, client, chantier, chauffeur...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.filters.query.isNotEmpty()) {
                            IconButton(onClick = { onUpdateFilters { it.copy(query = "") } }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Effacer la recherche")
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bons_search_input"),
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BonStatusFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = state.filters.status == filter,
                            onClick = { onUpdateFilters { it.copy(status = filter) } },
                            label = {
                                val count = when (filter) {
                                    BonStatusFilter.TOUS -> state.bonsCalcules.size
                                    BonStatusFilter.ECARTS -> state.kpis.nbEcarts
                                    BonStatusFilter.OK -> state.kpis.nbOk
                                }
                                Text("${filter.label} ($count)")
                            },
                            modifier = Modifier.testTag("bons_chip_${filter.name.lowercase()}"),
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    if (state.filters.hasActiveFilters) {
                        TextButton(onClick = onResetFilters) {
                            Text("Réinit.")
                        }
                    }
                }
            }

            item {
                AnimatedVisibility(visible = showAdvancedFilters) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                DropdownSelectorField(
                                    label = "Fournisseur",
                                    selectedValue = state.filters.fournisseur,
                                    options = listOf("") + state.availableFournisseurs,
                                    onSelected = { v -> onUpdateFilters { it.copy(fournisseur = v) } },
                                    modifier = Modifier.weight(1f),
                                )
                                DropdownSelectorField(
                                    label = "Date",
                                    selectedValue = state.filters.date,
                                    options = listOf("") + state.availableDates,
                                    onSelected = { v -> onUpdateFilters { it.copy(date = v) } },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                DropdownSelectorField(
                                    label = "Client",
                                    selectedValue = state.filters.client,
                                    options = listOf("") + state.availableClients,
                                    onSelected = { v -> onUpdateFilters { it.copy(client = v) } },
                                    modifier = Modifier.weight(1f),
                                )
                                DropdownSelectorField(
                                    label = "Projet",
                                    selectedValue = state.filters.projet,
                                    options = listOf("") + state.availableProjets,
                                    onSelected = { v -> onUpdateFilters { it.copy(projet = v) } },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            if (state.bonsFiltres.isEmpty()) {
                item {
                    EmptyStateBlock(
                        icon = Icons.Rounded.Description,
                        title = if (state.bonsCalcules.isEmpty()) {
                            stringResource(R.string.empty_bons_title)
                        } else {
                            "Aucun résultat pour ces filtres"
                        },
                        message = if (state.bonsCalcules.isEmpty()) {
                            stringResource(R.string.empty_bons_hint)
                        } else {
                            "Essayez d'élargir votre recherche ou réinitialisez les filtres actifs."
                        },
                        action = {
                            if (state.bonsCalcules.isEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(onClick = onScanPhotos, modifier = Modifier.testTag("bons_empty_scan_button")) {
                                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(stringResource(R.string.action_import_photo))
                                    }
                                    OutlinedButton(onClick = onNewBon, modifier = Modifier.testTag("bons_empty_new_button")) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Saisir")
                                    }
                                }
                            } else {
                                OutlinedButton(onClick = onResetFilters) {
                                    Text(stringResource(R.string.action_reset_filters))
                                }
                            }
                        }
                    )
                }
            } else {
                items(state.bonsFiltres, key = { it.bon.id.ifBlank { "${it.bon.numeroBonComplet}_${it.hashCode()}" } }) { bc ->
                    BonItemCard(
                        item = bc,
                        onClick = { onEditBon(bc) },
                        onDelete = { onDeleteBon(bc) },
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(88.dp)) }
        }
    }
}

@Composable
private fun BonItemCard(
    item: BonCalcule,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val b = item.bon
    val hasPhoto = !b.photoPath.isNullOrBlank() && File(b.photoPath).exists()

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (item.enAlerte) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("bon_card_${b.id}"),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (hasPhoto) {
                    AsyncImage(
                        model = File(b.photoPath!!),
                        contentDescription = "Miniature du bon",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                } else {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "#${b.numRotationCamion}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = b.numeroBonComplet.ifBlank { "Bon #${b.id.take(6)} · Camion ${b.numRotationCamion}" },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        StatusBadge(item.statutEcart)
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = listOfNotNull(
                            b.fournisseur.takeIf { it.isNotBlank() },
                            b.dateLivraison.takeIf { it.isNotBlank() },
                            b.heureSortie.takeIf { it.isNotBlank() },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (b.client.isNotBlank() || b.projet.isNotBlank()) {
                        Text(
                            text = listOf(b.client, b.projet).filter { it.isNotBlank() }.joinToString(" — "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MetricInlineChip("CAMION", BetonCalculator.formatVolume(item.qteLivreeCamion, compact = true))
                MetricInlineChip(
                    "ÉCART",
                    BetonCalculator.formatEcart(item.ecart),
                    highlightColor = if (item.enAlerte) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                MetricInlineChip("DOSAGE", b.dosage)
                MetricInlineChip("HT", BetonCalculator.formatDa(item.montantBetonHt))
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("bon_delete_${b.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Supprimer le bon",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
