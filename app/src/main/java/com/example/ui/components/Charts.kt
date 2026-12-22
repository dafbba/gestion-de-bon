package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.BonCalcule
import com.example.domain.BetonCalculator
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.ChartPalette
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.NumericCompactStyle
import com.example.ui.theme.SteelBlue

@Composable
fun SupplierDonutChartCard(
    data: List<Pair<String, Double>>,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Volume par fournisseur",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(12.dp))
            if (data.isEmpty()) {
                Text(
                    text = "Ajoutez des bons pour afficher la répartition.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val total = data.sumOf { it.second }.coerceAtLeast(0.001)
                val trackColor = MaterialTheme.colorScheme.surfaceVariant
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier.size(124.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(modifier = Modifier.size(120.dp)) {
                            val strokeWidth = 20.dp.toPx()
                            val inset = strokeWidth / 2f
                            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                            drawArc(
                                color = trackColor,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = arcSize,
                                style = Stroke(width = strokeWidth),
                            )
                            var start = -90f
                            data.forEachIndexed { idx, (_, vol) ->
                                val sweep = ((vol / total) * 360.0).toFloat()
                                drawArc(
                                    color = ChartPalette[idx % ChartPalette.size],
                                    startAngle = start,
                                    sweepAngle = (sweep - 1.5f).coerceAtLeast(0.5f),
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
                                )
                                start += sweep
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = BetonCalculator.formatVolume(total, compact = true),
                                style = NumericCompactStyle,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${data.size} fourn.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        data.take(5).forEachIndexed { idx, (name, vol) ->
                            val pct = (vol / total * 100.0).toInt()
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(ChartPalette[idx % ChartPalette.size]),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "$pct%",
                                    style = NumericCompactStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VolumeBarChartCard(
    bons: List<BonCalcule>,
    modifier: Modifier = Modifier,
) {
    val recent = bons.takeLast(12)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Volume par bon (derniers)",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LegendDot(SteelBlue, "OK")
                    Spacer(modifier = Modifier.width(10.dp))
                    LegendDot(CoralAlert, "Écart")
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            if (recent.isEmpty()) {
                Text(
                    text = "Aucune livraison enregistrée pour le graphique.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val maxVol = recent.maxOf { maxOf(it.qteLivreeCamion, it.bon.quantiteDemandee) }.coerceAtLeast(1.0)
                val gridColor = MaterialTheme.colorScheme.outlineVariant
                val primaryColor = MaterialTheme.colorScheme.primary
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                ) {
                    val h = size.height
                    val w = size.width
                    // Subtle grid lines
                    for (i in 0..3) {
                        val y = h * (i / 3f)
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                    val count = recent.size
                    val slotW = w / count
                    val barW = (slotW * 0.56f).coerceAtMost(28.dp.toPx())
                    recent.forEachIndexed { idx, bc ->
                        val ratio = (bc.qteLivreeCamion / maxVol).toFloat().coerceIn(0f, 1f)
                        val barH = (h - 6.dp.toPx()) * ratio
                        val x = idx * slotW + (slotW - barW) / 2f
                        val y = h - barH
                        val color = when (bc.statutEcart) {
                            "SURLIVRAISON" -> AmberAccent
                            "MANQUANT", "NON LIVRÉ" -> CoralAlert
                            else -> primaryColor
                        }
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(x, y),
                            size = Size(barW, barH.coerceAtLeast(3.dp.toPx())),
                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = recent.first().bon.dateLivraison.ifBlank { "—" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Pic : ${BetonCalculator.formatVolume(maxVol, compact = true)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = recent.last().bon.dateLivraison.ifBlank { "—" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun CumulativeTtcChartCard(
    points: List<Pair<String, Double>>,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Évolution cumulée TTC",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(12.dp))
            if (points.isEmpty()) {
                Text(
                    text = "La courbe mensuelle apparaîtra dès le premier bon daté.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val maxVal = points.maxOf { it.second }.coerceAtLeast(1.0)
                val lineColor = MaterialTheme.colorScheme.tertiary
                val gridColor = MaterialTheme.colorScheme.outlineVariant
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp),
                ) {
                    val w = size.width
                    val h = size.height
                    for (i in 0..2) {
                        val y = h * (i / 2f)
                        drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
                    }
                    val coords = if (points.size == 1) {
                        listOf(
                            Offset(0f, h - (points[0].second / maxVal).toFloat() * (h - 12.dp.toPx())),
                            Offset(w, h - (points[0].second / maxVal).toFloat() * (h - 12.dp.toPx())),
                        )
                    } else {
                        points.mapIndexed { idx, (_, v) ->
                            val x = idx.toFloat() / (points.size - 1) * w
                            val y = h - 6.dp.toPx() - (v / maxVal).toFloat() * (h - 18.dp.toPx())
                            Offset(x, y)
                        }
                    }

                    val linePath = Path().apply {
                        moveTo(coords.first().x, coords.first().y)
                        for (i in 1 until coords.size) {
                            lineTo(coords[i].x, coords[i].y)
                        }
                    }
                    val fillPath = Path().apply {
                        addPath(linePath)
                        lineTo(coords.last().x, h)
                        lineTo(coords.first().x, h)
                        close()
                    }
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(lineColor.copy(alpha = 0.28f), lineColor.copy(alpha = 0.02f)),
                        ),
                    )
                    drawPath(
                        path = linePath,
                        color = lineColor,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                    )
                    coords.forEach { pt ->
                        drawCircle(color = lineColor, radius = 4.dp.toPx(), center = pt)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = BetonCalculator.formatMoisLabel(points.first().first),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = BetonCalculator.formatDa(points.last().second),
                        style = NumericCompactStyle,
                        color = lineColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: androidx.compose.ui.graphics.Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
