package com.example

import com.example.data.BetonDefaults
import com.example.data.BonEntity
import com.example.data.PaiementEntity
import com.example.data.SettingsEntity
import com.example.data.TarifEntity
import com.example.domain.BetonCalculator
import com.example.domain.ReportExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BetonCalculatorTest {

    @Test
    fun cumulativeVolumeDerivesIndividualTruckVolumes() {
        val bons = listOf(
            BonEntity(id = "1", dateLivraison = "12/05/2026", fournisseur = "SARL HARIZI", client = "SPA", projet = "Bloc A", numRotationCamion = 1, quantiteDemandee = 8.0, quantiteLivreeCumul = 8.0, dosage = "350"),
            BonEntity(id = "2", dateLivraison = "12/05/2026", fournisseur = "SARL HARIZI", client = "SPA", projet = "Bloc A", numRotationCamion = 2, quantiteDemandee = 7.5, quantiteLivreeCumul = 15.5, dosage = "350"),
            BonEntity(id = "3", dateLivraison = "12/05/2026", fournisseur = "SARL HARIZI", client = "SPA", projet = "Bloc A", numRotationCamion = 3, quantiteDemandee = 8.0, quantiteLivreeCumul = 22.0, dosage = "350"),
        )
        val result = BetonCalculator.calculerBons(bons, emptyList(), SettingsEntity(toleranceEcartPct = 5.0))
        assertEquals(8.0, result[0].qteLivreeCamion, 0.001)
        assertEquals("OK", result[0].statutEcart)

        assertEquals(7.5, result[1].qteLivreeCamion, 0.001)
        assertEquals("OK", result[1].statutEcart)

        // Delivered 6.5 vs demanded 8.0 -> -1.5 (-18.75% > 5% tol) -> MANQUANT
        assertEquals(6.5, result[2].qteLivreeCamion, 0.001)
        assertEquals(-1.5, result[2].ecart!!, 0.001)
        assertEquals("MANQUANT", result[2].statutEcart)
    }

    @Test
    fun supplierTariffLookupMatchesExactThenSubstringThenDefault() {
        val tarifs = listOf(
            TarifEntity.fromMap(BetonDefaults.TARIF_DEFAUT, BetonDefaults.PU_DEFAUT),
            TarifEntity(fournisseur = "HARIZI", prix350 = 11200.0, prixAutre = 10800.0),
            TarifEntity(fournisseur = "COSIDER BETON", prix350 = 12000.0, prixAutre = 11000.0),
        )
        val grille = BetonCalculator.grilleMap(tarifs)
        // Exact
        assertEquals(12000.0, BetonCalculator.prixUnitaire(grille, "cosider beton", "350"), 0.01)
        // Substring
        assertEquals(11200.0, BetonCalculator.prixUnitaire(grille, "SARL HARIZI FOR", "B350 kg/m3"), 0.01)
        // Fallback to Défaut
        assertEquals(11500.0, BetonCalculator.prixUnitaire(grille, "AUTRE CENTRALE", "350"), 0.01)
        // Unknown dosage -> Autre
        assertEquals(11500.0, BetonCalculator.prixUnitaire(grille, "AUTRE CENTRALE", "C25/30"), 0.01)
    }

    @Test
    fun pumpFeeAppliesFlatRateAndOverThresholdSupplementWithVat() {
        val bons = listOf(
            BonEntity(id = "1", dateLivraison = "15/05/2026", fournisseur = "F1", client = "C1", projet = "P1", numRotationCamion = 1, quantiteDemandee = 45.0, quantiteLivreeCumul = 45.0, dosage = "350"),
        )
        val settings = SettingsEntity(
            pompeActive = true,
            forfaitPompe = 20000.0,
            seuilPompe = 40.0,
            prixSupPompe = 500.0,
            tvaPct = 19.0,
        )
        val calc = BetonCalculator.calculerBons(bons, emptyList(), settings)
        val lots = BetonCalculator.calculerRecapsLots(calc, settings)
        assertEquals(1, lots.size)
        // Concrete: 45 * 11500 = 517500; Pump: 20000 + (45 - 40) * 500 = 22500
        assertEquals(517500.0, lots[0].coutBetonHt, 0.01)
        assertEquals(22500.0, lots[0].fraisPompeHt, 0.01)
        assertEquals(540000.0, lots[0].totalHt, 0.01)
        assertEquals(102600.0, lots[0].montantTva, 0.01)
        assertEquals(642600.0, lots[0].totalTtc, 0.01)
    }

    @Test
    fun monthlyRecapAndGlobalBalancesHandleUnallocatedPayments() {
        val bons = listOf(
            BonEntity(id = "1", dateLivraison = "10/06/2026", fournisseur = "F1", client = "C1", projet = "P1", numRotationCamion = 1, quantiteDemandee = 10.0, quantiteLivreeCumul = 10.0, dosage = "300"),
        )
        val paiements = listOf(
            PaiementEntity(id = "1", datePaiement = "15/06/2026", moisConcerne = "2026-06", fournisseur = "F1", montant = 50000.0),
            PaiementEntity(id = "2", datePaiement = "20/06/2026", moisConcerne = "", fournisseur = "F1", montant = 30000.0),
        )
        val settings = SettingsEntity(pompeActive = false, tvaPct = 19.0)
        val calc = BetonCalculator.calculerBons(bons, emptyList(), settings)
        val lots = BetonCalculator.calculerRecapsLots(calc, settings)
        val mensuel = BetonCalculator.calculerRecapMensuel(lots, paiements)
        val soldes = BetonCalculator.calculerSoldesFournisseurs(lots, paiements)

        // HT = 10 * 10500 = 105000; TTC = 124950
        assertEquals(124950.0, mensuel[0].totalTtc, 0.01)
        assertEquals(50000.0, mensuel[0].paye, 0.01)
        assertEquals(74950.0, mensuel[0].solde, 0.01)

        // Global balance includes unallocated 30000
        assertEquals(80000.0, soldes[0].totalPaye, 0.01)
        assertEquals(30000.0, soldes[0].payeNonAffecte, 0.01)
        assertEquals(44950.0, soldes[0].solde, 0.01)
    }

    @Test
    fun csvReportIncludesBomAndFrenchSections() {
        val bons = listOf(
            BonEntity(id = "1", dateLivraison = "10/06/2026", numeroBonComplet = "BL-001", fournisseur = "F1", quantiteDemandee = 8.0, quantiteLivreeCumul = 8.0, dosage = "350"),
        )
        val settings = SettingsEntity()
        val calc = BetonCalculator.calculerBons(bons, emptyList(), settings)
        val lots = BetonCalculator.calculerRecapsLots(calc, settings)
        val conso = BetonCalculator.calculerConsoDosage(calc)
        val mensuel = BetonCalculator.calculerRecapMensuel(lots, emptyList())

        val csv = ReportExporter.buildCsvContent(calc, lots, conso, mensuel, emptyList(), settings)
        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("=== DÉTAIL DES BONS ==="))
        assertTrue(csv.contains("=== SYNTHÈSE JOURNALIÈRE ==="))
        assertTrue(csv.contains("BL-001"))
    }
}
