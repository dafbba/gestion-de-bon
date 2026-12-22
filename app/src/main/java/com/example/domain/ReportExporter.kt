package com.example.domain

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.data.BonCalcule
import com.example.data.ConsoDosage
import com.example.data.PaiementEntity
import com.example.data.RecapLot
import com.example.data.RecapMensuel
import com.example.data.SettingsEntity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ReportExporter {

    private fun csvCell(value: Any?): String {
        val text = value?.toString()?.replace("\r", " ")?.replace("\n", " ") ?: ""
        return if (text.contains(';') || text.contains('"')) {
            "\"${text.replace("\"", "\"\"")}\""
        } else {
            text
        }
    }

    private fun row(vararg cells: Any?): String = cells.joinToString(";") { csvCell(it) }

    fun buildCsvContent(
        bonsCalcules: List<BonCalcule>,
        recapsLots: List<RecapLot>,
        consoDosage: List<ConsoDosage>,
        recapMensuel: List<RecapMensuel>,
        paiements: List<PaiementEntity>,
        settings: SettingsEntity,
    ): String = buildString {
        // UTF-8 BOM so Microsoft Excel / LibreOffice opens French accents properly
        append('\uFEFF')

        appendLine(row("RAPPORT GESTION BÉTON", "Généré le ${SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date())}"))
        appendLine(
            row(
                "Paramètres",
                "Pompe=${if (settings.pompeActive) "Active" else "Inactive"}",
                "Forfait=${settings.forfaitPompe} DA",
                "Seuil=${settings.seuilPompe} m³",
                "Sup.=${settings.prixSupPompe} DA/m³",
                "TVA=${settings.tvaPct}%",
                "Tolérance=${settings.toleranceEcartPct}%",
            )
        )
        appendLine()

        // 1. Détail des bons
        appendLine("=== DÉTAIL DES BONS ===")
        appendLine(
            row(
                "Date", "N° Bon", "Camion N°", "Heure", "Fournisseur", "Client", "Projet",
                "Chauffeur", "Immatriculation", "Dosage", "Qté Demandée (m³)",
                "Qté Cumulée (m³)", "Qté Camion (m³)", "Écart (m³)", "Statut",
                "PU HT (DA/m³)", "Montant Béton HT (DA)",
            )
        )
        for (bc in bonsCalcules) {
            val b = bc.bon
            appendLine(
                row(
                    b.dateLivraison, b.numeroBonComplet, b.numRotationCamion, b.heureSortie,
                    b.fournisseur, b.client, b.projet, b.chauffeur, b.immatriculation,
                    b.dosage, b.quantiteDemandee, b.quantiteLivreeCumul, bc.qteLivreeCamion,
                    bc.ecart ?: "", bc.statutEcart, bc.puBetonHt, bc.montantBetonHt,
                )
            )
        }
        appendLine()

        // 2. Synthèse journalière par chantier
        appendLine("=== SYNTHÈSE JOURNALIÈRE ===")
        appendLine(
            row(
                "Date", "Fournisseur", "Client", "Projet", "Nb Bons", "Dernier Camion",
                "Qté Demandée (m³)", "Livré Cumul Max (m³)", "Livré Somme (m³)",
                "Bons en écart", "Coût Béton HT (DA)", "Frais Pompe HT (DA)",
                "Total HT (DA)", "TVA (${settings.tvaPct}%) (DA)", "Total TTC (DA)", "Dosage(s)",
            )
        )
        for (lot in recapsLots) {
            appendLine(
                row(
                    lot.dateLivraison, lot.fournisseur, lot.client, lot.projet, lot.nbBons,
                    lot.dernierNumCamion, lot.qteDemandee, lot.livreCumulMax, lot.livreSommeCamions,
                    lot.bonsEnEcart, lot.coutBetonHt, lot.fraisPompeHt, lot.totalHt,
                    lot.montantTva, lot.totalTtc, lot.dosages,
                )
            )
        }
        appendLine()

        // 3. Consommation par dosage
        appendLine("=== CONSOMMATION PAR DOSAGE ===")
        appendLine(row("Fournisseur", "Dosage (kg/m³)", "Nb Bons", "Volume (m³)", "PU Moyen HT (DA/m³)", "Montant HT (DA)"))
        for (c in consoDosage) {
            appendLine(row(c.fournisseur, c.dosage, c.nbBons, c.volumeTotal, c.puHt, c.montantHt))
        }
        appendLine()

        // 4. Récap mensuel
        appendLine("=== RÉCAPITULATIF MENSUEL ===")
        appendLine(row("Mois", "Fournisseur", "Nb Bons", "m³ livrés", "Total HT (DA)", "TVA (DA)", "Total TTC (DA)", "Bons en écart", "Payé (DA)", "Solde (DA)"))
        for (m in recapMensuel) {
            appendLine(row(m.mois, m.fournisseur, m.nbBons, m.volumeLivre, m.totalHt, m.tva, m.totalTtc, m.bonsEnEcart, m.paye, m.solde))
        }
        appendLine()

        // 5. Paiements
        appendLine("=== PAIEMENTS ===")
        appendLine(row("Date", "Mois concerné", "Fournisseur", "Montant (DA)", "Mode", "Référence", "Note"))
        for (p in paiements) {
            appendLine(row(p.datePaiement, p.moisConcerne.ifBlank { "Non affecté" }, p.fournisseur, p.montant, p.mode, p.reference, p.note))
        }
        appendLine()

        // 6. Alertes écarts
        val alertes = bonsCalcules.filter { it.enAlerte }
        appendLine("=== ALERTES ÉCARTS (${alertes.size}) ===")
        appendLine(row("Date", "N° Bon", "Fournisseur", "Client", "Projet", "Demandé (m³)", "Livré (m³)", "Écart (m³)", "Statut"))
        for (a in alertes) {
            val b = a.bon
            appendLine(row(b.dateLivraison, b.numeroBonComplet, b.fournisseur, b.client, b.projet, b.quantiteDemandee, a.qteLivreeCamion, a.ecart ?: "", a.statutEcart))
        }
    }

    fun exportAndShare(
        context: Context,
        bonsCalcules: List<BonCalcule>,
        recapsLots: List<RecapLot>,
        consoDosage: List<ConsoDosage>,
        recapMensuel: List<RecapMensuel>,
        paiements: List<PaiementEntity>,
        settings: SettingsEntity,
    ): Boolean = runCatching {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.FRANCE).format(Date())
        val file = File(dir, "rapport_gestion_beton_$stamp.csv")
        file.writeText(
            buildCsvContent(bonsCalcules, recapsLots, consoDosage, recapMensuel, paiements, settings),
            Charsets.UTF_8,
        )
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Rapport Gestion Béton ($stamp)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Partager le rapport CSV"))
        true
    }.getOrDefault(false)
}
