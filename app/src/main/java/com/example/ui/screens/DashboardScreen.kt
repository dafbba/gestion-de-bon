package com.example.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.BonCalcule
import com.example.domain.BetonCalculator
import com.example.ui.BetonUiState
import com.example.ui.components.CumulativeTtcChartCard
import com.example.ui.components.KpiCard
import com.example.ui.components.MetricInlineChip
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.SupplierDonutChartCard
import com.example.ui.components.VolumeBarChartCard
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.AmberLight
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.SteelBlue

@Composable
fun DashboardScreen(
    state: BetonUiState,
    onNewBon: () -> Unit,
    onScanPhotos: () -> Unit,
    onDismissScanError: () -> Unit,
    onOpenBonsAlerts: () -> Unit,
    onOpenBonDetail: (BonCalcule) -> Unit,
    onExportCsv: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val kpis = state.kpis
    val latestBon = state.bonsCalcules.maxByOrNull { it.bon.createdAt?.seconds ?: 0L }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Hero Banner
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                    shadowElevation = 2.dp,
                ) {
                    Box(modifier = Modifier.fillMaxWidth().background(Color(0xFF0A1426))) {
                        AsyncImage(
                            model = R.drawable.hero_beton_banner,
                            contentDescription = "Bannière Gestion Béton",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize(),
                        )
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            Color(0xE80A1426),
                                            Color(0xBA0F203D),
                                            Color(0x70152B4F),
                                        )
                                    )
                                )
                        )
                        Column(modifier = Modifier.padding(20.dp)) {
                            Surface(
                                color = EmeraldOk.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(50.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.cloud_ai_badge),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color(0xFF6EE7B7),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Gestion Béton",
                                style = MaterialTheme.typography.displaySmall,
                                color = Color.White,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Scannez vos bons par IA Gemini, suivez les volumes cumulés, écarts, pompage et règlements synchronisés dans le cloud.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFFD6E2F5),
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Button(
                                    onClick = onScanPhotos,
                                    enabled = !state.scanProgress.isScanning,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = AmberAccent,
                                        contentColor = Color(0xFF0C1628),
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("dashboard_scan_ai_button"),
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_import_photo), maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = onNewBon,
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("dashboard_new_bon_button"),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_new_bon), maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            // Cloud error banner
            if (!state.cloudError.isNullOrBlank()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(14.dp),
                        ) {
                            Icon(Icons.Rounded.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = state.cloudError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }

            // AI Scan Progress or Error
            if (state.scanProgress.isScanning) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(14.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.5.dp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Analyse Gemini en cours (${state.scanProgress.current}/${state.scanProgress.total})...",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Text(
                                    text = "Extraction automatique des 12 champs du bon.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }
                }
            } else if (!state.scanProgress.error.isNullOrBlank()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                        ) {
                            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = state.scanProgress.error,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = onDismissScanError) {
                                Icon(Icons.Rounded.Close, contentDescription = "Fermer l'alerte")
                            }
                        }
                    }
                }
            }

            // Discrepancy alert strip
            if (kpis.nbEcarts > 0) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, CoralAlert.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenBonsAlerts)
                            .testTag("dashboard_alert_banner"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(14.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = "Alertes écarts",
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${kpis.nbEcarts} bon(s) en écart détecté(s)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Text(
                                    text = "Appuyez pour filtrer les livraisons hors tolérance (${state.settings.toleranceEcartPct}%).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                }
            }

            // 2x2 KPI Grid
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        KpiCard(
                            title = "Bons enregistrés",
                            value = "${kpis.nbBons}",
                            subtitle = "${kpis.nbOk} OK · ${kpis.nbEcarts} écart(s)",
                            icon = Icons.Rounded.Description,
                            accentColor = SteelBlue,
                            modifier = Modifier.weight(1f),
                        )
                        KpiCard(
                            title = "Volume livré",
                            value = BetonCalculator.formatVolume(kpis.volumeLivre, compact = true),
                            subtitle = "Demandé : ${BetonCalculator.formatVolume(kpis.volumeDemande, compact = true)}",
                            icon = Icons.Rounded.LocalShipping,
                            accentColor = EmeraldOk,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        KpiCard(
                            title = "Total TTC",
                            value = BetonCalculator.formatDa(kpis.totalTtc),
                            subtitle = "HT : ${BetonCalculator.formatDa(kpis.totalHt)}",
                            icon = Icons.Rounded.Payments,
                            accentColor = AmberLight,
                            modifier = Modifier.weight(1f),
                        )
                        KpiCard(
                            title = "Solde à payer",
                            value = BetonCalculator.formatDa(kpis.soldeAPayer),
                            subtitle = "Payé : ${BetonCalculator.formatDa(kpis.totalPaye)}",
                            icon = Icons.Rounded.AccountBalanceWallet,
                            accentColor = if (kpis.soldeAPayer > 0.01) CoralAlert else EmeraldOk,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Latest Bon card
            if (latestBon != null) {
                item {
                    SectionHeader(
                        title = "Dernier bon synchronisé",
                        trailing = {
                            OutlinedButton(
                                onClick = onExportCsv,
                                modifier = Modifier.testTag("dashboard_export_button"),
                            ) {
                                Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Export")
                            }
                        }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenBonDetail(latestBon) },
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = latestBon.bon.numeroBonComplet.ifBlank { "Bon #${latestBon.bon.id.take(6)}" },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${latestBon.bon.fournisseur} · ${latestBon.bon.dateLivraison.ifBlank { "Sans date" }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                StatusBadge(latestBon.statutEcart)
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                MetricInlineChip("LIVRÉ", BetonCalculator.formatVolume(latestBon.qteLivreeCamion))
                                MetricInlineChip("DOSAGE", latestBon.bon.dosage)
                                MetricInlineChip("MONTANT HT", BetonCalculator.formatDa(latestBon.montantBetonHt))
                            }
                        }
                    }
                }
            }

            // Charts
            item { SupplierDonutChartCard(data = kpis.volumeParFournisseur) }
            item { VolumeBarChartCard(bons = state.bonsCalcules) }
            item { CumulativeTtcChartCard(points = kpis.ttcParMoisCumule) }

            item { Spacer(modifier = Modifier.height(80.dp)) }
        }
    }
}
