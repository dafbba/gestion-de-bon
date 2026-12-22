package com.example.domain

import com.example.data.BetonDefaults
import com.example.data.BonCalcule
import com.example.data.BonEntity
import com.example.data.ConsoDosage
import com.example.data.DashboardKpis
import com.example.data.PaiementEntity
import com.example.data.RecapLot
import com.example.data.RecapMensuel
import com.example.data.SettingsEntity
import com.example.data.SoldeFournisseur
import com.example.data.TarifEntity
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

object BetonCalculator {

    private val frSymbols = DecimalFormatSymbols(Locale.FRANCE).apply {
        groupingSeparator = ' '
        decimalSeparator = ','
    }
    private val fmtDa = DecimalFormat("#,##0", frSymbols)
    private val fmtDaDec = DecimalFormat("#,##0.00", frSymbols)
    private val fmtVol = DecimalFormat("#,##0.00", frSymbols)
    private val fmtVolShort = DecimalFormat("#,##0.#", frSymbols)
    private val dateRegex = Regex("""(\d{1,2})/(\d{1,2})/(\d{4})""")
    private val isoDateRegex = Regex("""(\d{4})-(\d{1,2})-(\d{1,2})""")
    private val dosageNumRegex = Regex("""\b(150|200|250|300|350|400)\b""")

    fun round2(value: Double): Double = (value * 100.0).roundToLong() / 100.0
    fun round3(value: Double): Double = (value * 1000.0).roundToLong() / 1000.0

    fun formatDa(value: Double, decimals: Boolean = false): String =
        "${if (decimals) fmtDaDec.format(value) else fmtDa.format(value)} DA"

    fun formatVolume(value: Double, compact: Boolean = false): String =
        "${if (compact) fmtVolShort.format(value) else fmtVol.format(value)} m³"

    fun formatEcart(value: Double?): String {
        if (value == null) return "—"
        val prefix = if (value > 0) "+" else ""
        return "$prefix${fmtVol.format(value)} m³"
    }

    fun parseNumber(raw: String): Double {
        val cleaned = raw.trim()
            .replace("\u00A0", "")
            .replace(" ", "")
            .replace(",", ".")
        return cleaned.toDoubleOrNull() ?: 0.0
    }

    /** Converts JJ/MM/AAAA (or YYYY-MM-DD) to sortable YYYY-MM-DD. */
    fun dateIso(dateStr: String): String {
        val s = dateStr.trim()
        dateRegex.find(s)?.let { m ->
            val dd = m.groupValues[1].padStart(2, '0')
            val mm = m.groupValues[2].padStart(2, '0')
            val yyyy = m.groupValues[3]
            return "$yyyy-$mm-$dd"
        }
        isoDateRegex.find(s)?.let { m ->
            val yyyy = m.groupValues[1]
            val mm = m.groupValues[2].padStart(2, '0')
            val dd = m.groupValues[3].padStart(2, '0')
            return "$yyyy-$mm-$dd"
        }
        return s
    }

    /** Extracts YYYY-MM month key from a JJ/MM/AAAA or YYYY-MM-DD date string. */
    fun moisDeDate(dateStr: String): String {
        val iso = dateIso(dateStr)
        return if (iso.length >= 7 && iso[4] == '-') iso.substring(0, 7) else ""
    }

    fun formatMoisLabel(moisKey: String): String {
        if (moisKey.length != 7 || moisKey[4] != '-') return moisKey
        val year = moisKey.substring(0, 4)
        val month = moisKey.substring(5, 7).toIntOrNull() ?: return moisKey
        val names = listOf(
            "Jan", "Fév", "Mar", "Avr", "Mai", "Juin",
            "Juil", "Août", "Sep", "Oct", "Nov", "Déc",
        )
        return if (month in 1..12) "${names[month - 1]} $year" else moisKey
    }

    fun normaliserDosage(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "Autre"
        if (trimmed in BetonDefaults.DOSAGES) return trimmed
        val digitsOnly = trimmed.replace(Regex("[^0-9]"), " ")
        dosageNumRegex.find(digitsOnly)?.let { return it.groupValues[1] }
        return "Autre"
    }

    fun grilleMap(tarifs: List<TarifEntity>): Map<String, Map<String, Double>> {
        val map = linkedMapOf<String, Map<String, Double>>()
        for (t in tarifs) {
            map[t.fournisseur.trim()] = t.toMap()
        }
        if (!map.containsKey(BetonDefaults.TARIF_DEFAUT)) {
            map[BetonDefaults.TARIF_DEFAUT] = BetonDefaults.PU_DEFAUT
        }
        return map
    }

    /** Exact lookup matching Python v12.4: exact supplier -> substring (>=3 chars) -> Défaut; dosage -> Autre. */
    fun prixUnitaire(
        grille: Map<String, Map<String, Double>>,
        fournisseur: String,
        dosage: String,
    ): Double {
        val dos = normaliserDosage(dosage)
        val f = fournisseur.trim().uppercase(Locale.ROOT)
        val nonDefault = grille.keys.filter { it != BetonDefaults.TARIF_DEFAUT }

        val exact = if (f.isNotEmpty()) {
            nonDefault.filter { it.trim().uppercase(Locale.ROOT) == f }
        } else {
            emptyList()
        }
        val substring = if (exact.isEmpty() && f.isNotEmpty()) {
            nonDefault.filter { it.trim().length >= 3 && f.contains(it.trim().uppercase(Locale.ROOT)) }
        } else {
            emptyList()
        }
        val ordre = exact + substring + BetonDefaults.TARIF_DEFAUT

        for (cle in listOf(dos, "Autre")) {
            for (nom in ordre) {
                val value = grille[nom]?.get(cle)
                if (value != null && value > 0.0) {
                    return value
                }
            }
        }
        // Return explicit 0.0 if explicitly defined as 0 for the matched dosage/supplier
        for (cle in listOf(dos, "Autre")) {
            for (nom in ordre) {
                val value = grille[nom]?.get(cle)
                if (value != null) {
                    return value
                }
            }
        }
        return 0.0
    }

    /** Exact discrepancy rule matching Python v12.4 calculer_ecart. */
    fun calculerEcart(
        demande: Double,
        livre: Double,
        tolerancePct: Double,
    ): Pair<Double?, String> {
        if (demande <= 0.0) return null to "—"
        val ecart = round3(livre - demande)
        if (livre <= 0.0) return ecart to "NON LIVRÉ"
        val tol = demande * maxOf(0.0, tolerancePct) / 100.0
        return when {
            ecart > tol + 1e-9 -> ecart to "SURLIVRAISON"
            ecart < -tol - 1e-9 -> ecart to "MANQUANT"
            else -> ecart to "OK"
        }
    }

    /** Sorts bons, derives individual truck volume from cumulative volume per group, computes discrepancies & HT amounts. */
    fun calculerBons(
        bons: List<BonEntity>,
        tarifs: List<TarifEntity>,
        settings: SettingsEntity,
    ): List<BonCalcule> {
        if (bons.isEmpty()) return emptyList()
        val grille = grilleMap(tarifs)
        val sorted = bons.sortedWith(
            compareBy(
                { dateIso(it.dateLivraison) },
                { it.fournisseur.trim().uppercase(Locale.ROOT) },
                { it.client.trim().uppercase(Locale.ROOT) },
                { it.projet.trim().uppercase(Locale.ROOT) },
                { if (it.numRotationCamion > 0) it.numRotationCamion else 9999 },
                { it.heureSortie.trim() },
                { it.id },
            )
        )

        val prevCumulByKey = mutableMapOf<String, Double>()
        return sorted.map { bon ->
            val key = listOf(
                bon.dateLivraison.trim(),
                bon.fournisseur.trim().uppercase(Locale.ROOT),
                bon.client.trim().uppercase(Locale.ROOT),
                bon.projet.trim().uppercase(Locale.ROOT),
            ).joinToString("|")

            val cumul = bon.quantiteLivreeCumul
            val qteIndiv = if (cumul <= 0.0) {
                0.0
            } else {
                val prev = prevCumulByKey[key]
                val indiv = if (prev == null || bon.numRotationCamion == 1) {
                    cumul
                } else {
                    val diff = round3(cumul - prev)
                    if (diff > 0.0) diff else cumul
                }
                prevCumulByKey[key] = cumul
                indiv
            }

            val (ecart, statut) = calculerEcart(
                demande = bon.quantiteDemandee,
                livre = qteIndiv,
                tolerancePct = settings.toleranceEcartPct,
            )
            val pu = prixUnitaire(grille, bon.fournisseur, bon.dosage)
            val montantHt = round2(qteIndiv * pu)

            BonCalcule(
                bon = bon,
                dateIso = dateIso(bon.dateLivraison),
                qteLivreeCamion = qteIndiv,
                ecart = ecart,
                statutEcart = statut,
                puBetonHt = pu,
                montantBetonHt = montantHt,
            )
        }
    }

    /** Computes daily pour recaps with pump fee thresholds and VAT. */
    fun calculerRecapsLots(
        bonsCalcules: List<BonCalcule>,
        settings: SettingsEntity,
    ): List<RecapLot> {
        if (bonsCalcules.isEmpty()) return emptyList()
        val tvaTaux = settings.tvaPct / 100.0
        val grouped = bonsCalcules.groupBy { bc ->
            listOf(
                bc.bon.dateLivraison.trim(),
                bc.bon.fournisseur.trim(),
                bc.bon.client.trim(),
                bc.bon.projet.trim(),
            ).joinToString("|")
        }

        return grouped.values.map { group ->
            val first = group.first()
            val maxCamion = group.maxOfOrNull { it.bon.numRotationCamion } ?: group.size
            val qteDem = round3(group.sumOf { it.bon.quantiteDemandee })
            val maxCumul = round3(group.maxOfOrNull { it.bon.quantiteLivreeCumul } ?: 0.0)
            val sumCamions = round3(group.sumOf { it.qteLivreeCamion })
            val coutBetonHt = round2(group.sumOf { it.montantBetonHt })

            val volRef = if (maxCumul > 0.0) maxCumul else sumCamions
            val fraisPompeHt = round2(
                if (settings.pompeActive && volRef > 0.0) {
                    if (volRef <= settings.seuilPompe) {
                        settings.forfaitPompe
                    } else {
                        settings.forfaitPompe + (volRef - settings.seuilPompe) * settings.prixSupPompe
                    }
                } else {
                    0.0
                }
            )
            val totalHt = round2(coutBetonHt + fraisPompeHt)
            val tva = round2(totalHt * tvaTaux)
            val totalTtc = round2(totalHt + tva)
            val dosages = group.map { normaliserDosage(it.bon.dosage) }.distinct().sorted().joinToString(", ")

            RecapLot(
                dateLivraison = first.bon.dateLivraison.ifBlank { "Date inconnue" },
                dateIso = first.dateIso,
                fournisseur = first.bon.fournisseur,
                client = first.bon.client,
                projet = first.bon.projet,
                nbBons = group.size,
                dernierNumCamion = maxCamion,
                qteDemandee = qteDem,
                livreCumulMax = maxCumul,
                livreSommeCamions = sumCamions,
                bonsEnEcart = group.count { it.enAlerte },
                coutBetonHt = coutBetonHt,
                fraisPompeHt = fraisPompeHt,
                totalHt = totalHt,
                montantTva = tva,
                totalTtc = totalTtc,
                dosages = dosages,
            )
        }.sortedWith(compareByDescending<RecapLot> { it.dateIso }.thenBy { it.fournisseur })
    }

    fun calculerConsoDosage(bonsCalcules: List<BonCalcule>): List<ConsoDosage> {
        return bonsCalcules
            .groupBy { it.bon.fournisseur.trim() to normaliserDosage(it.bon.dosage) }
            .map { (key, list) ->
                val vol = round3(list.sumOf { it.qteLivreeCamion })
                val ht = round2(list.sumOf { it.montantBetonHt })
                val pu = if (vol > 0) round2(ht / vol) else (list.firstOrNull()?.puBetonHt ?: 0.0)
                ConsoDosage(
                    fournisseur = key.first,
                    dosage = key.second,
                    nbBons = list.size,
                    volumeTotal = vol,
                    puHt = pu,
                    montantHt = ht,
                )
            }
            .sortedWith(compareBy({ it.fournisseur }, { it.dosage }))
    }

    fun totalPaye(
        paiements: List<PaiementEntity>,
        fournisseur: String? = null,
        mois: String? = null,
    ): Double {
        val fNorm = fournisseur?.trim()?.uppercase(Locale.ROOT)
        val sum = paiements.filter { p ->
            val matchFourn = fNorm == null || p.fournisseur.trim().uppercase(Locale.ROOT) == fNorm
            val matchMois = mois == null || p.moisConcerne.trim() == mois.trim()
            matchFourn && matchMois
        }.sumOf { it.montant }
        return round2(sum)
    }

    fun calculerRecapMensuel(
        recapsLots: List<RecapLot>,
        paiements: List<PaiementEntity>,
    ): List<RecapMensuel> {
        val grouped = recapsLots
            .filter { moisDeDate(it.dateLivraison).isNotEmpty() }
            .groupBy { moisDeDate(it.dateLivraison) to it.fournisseur.trim() }

        return grouped.map { (key, lots) ->
            val (mois, fourn) = key
            val ht = round2(lots.sumOf { it.totalHt })
            val ttc = round2(lots.sumOf { it.totalTtc })
            val paye = totalPaye(paiements, fournisseur = fourn, mois = mois)
            RecapMensuel(
                mois = mois,
                fournisseur = fourn,
                nbBons = lots.sumOf { it.nbBons },
                volumeLivre = round3(lots.sumOf { it.livreSommeCamions }),
                totalHt = ht,
                tva = round2(ttc - ht),
                totalTtc = ttc,
                bonsEnEcart = lots.sumOf { it.bonsEnEcart },
                paye = paye,
                solde = round2(ttc - paye),
            )
        }.sortedWith(compareByDescending<RecapMensuel> { it.mois }.thenBy { it.fournisseur })
    }

    fun calculerSoldesFournisseurs(
        recapsLots: List<RecapLot>,
        paiements: List<PaiementEntity>,
    ): List<SoldeFournisseur> {
        val names = (recapsLots.map { it.fournisseur.trim() } + paiements.map { it.fournisseur.trim() })
            .filter { it.isNotEmpty() }
            .distinctBy { it.uppercase(Locale.ROOT) }
            .sorted()

        return names.map { fourn ->
            val key = fourn.uppercase(Locale.ROOT)
            val lots = recapsLots.filter { it.fournisseur.trim().uppercase(Locale.ROOT) == key }
            val vol = round3(lots.sumOf { it.livreSommeCamions })
            val ttc = round2(lots.sumOf { it.totalTtc })
            val payeTotal = totalPaye(paiements, fournisseur = fourn, mois = null)
            val payeNonAffecte = totalPaye(paiements, fournisseur = fourn, mois = "")
            SoldeFournisseur(
                fournisseur = fourn,
                volumeLivre = vol,
                totalTtc = ttc,
                totalPaye = payeTotal,
                payeNonAffecte = payeNonAffecte,
                solde = round2(ttc - payeTotal),
            )
        }
    }

    fun calculerKpis(
        bonsCalcules: List<BonCalcule>,
        recapsLots: List<RecapLot>,
        recapMensuel: List<RecapMensuel>,
        paiements: List<PaiementEntity>,
    ): DashboardKpis {
        val totalHt = round2(recapsLots.sumOf { it.totalHt })
        val totalTtc = round2(recapsLots.sumOf { it.totalTtc })
        val totalPaye = round2(paiements.sumOf { it.montant })

        val volParFournisseur = bonsCalcules
            .groupBy { it.bon.fournisseur.trim().ifEmpty { BetonDefaults.FOURNISSEUR_DEFAUT } }
            .mapValues { (_, list) -> round3(list.sumOf { it.qteLivreeCamion }) }
            .filter { it.value > 0.0 }
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }

        val byMonth = recapMensuel
            .groupBy { it.mois }
            .mapValues { (_, list) -> round2(list.sumOf { it.totalTtc }) }
            .toSortedMap()

        var running = 0.0
        val ttcCumule = byMonth.map { (mois, amount) ->
            running = round2(running + amount)
            mois to running
        }

        return DashboardKpis(
            nbBons = bonsCalcules.size,
            volumeLivre = round3(bonsCalcules.sumOf { it.qteLivreeCamion }),
            volumeDemande = round3(bonsCalcules.sumOf { it.bon.quantiteDemandee }),
            totalHt = totalHt,
            totalTva = round2(totalTtc - totalHt),
            totalTtc = totalTtc,
            totalPaye = totalPaye,
            soldeAPayer = round2(totalTtc - totalPaye),
            nbEcarts = bonsCalcules.count { it.enAlerte },
            nbOk = bonsCalcules.count { it.statutEcart == "OK" },
            volumeParFournisseur = volParFournisseur,
            ttcParMoisCumule = ttcCumule,
        )
    }

    fun absToleranceDiff(value: Double): Double = abs(value)
}
