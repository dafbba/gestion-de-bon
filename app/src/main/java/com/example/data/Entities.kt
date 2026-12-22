package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

object BetonDefaults {
    const val TARIF_DEFAUT = "Défaut"
    const val TARIF_DEFAUT_DOC_ID = "default"
    const val SETTINGS_BILLING_DOC_ID = "billing"
    const val FOURNISSEUR_DEFAUT = "Non précisé"
    val DOSAGES = listOf("150", "200", "250", "300", "350", "400", "Autre")
    val PU_DEFAUT: Map<String, Double> = linkedMapOf(
        "150" to 0.0,
        "200" to 0.0,
        "250" to 9500.0,
        "300" to 10500.0,
        "350" to 11500.0,
        "400" to 12500.0,
        "Autre" to 11500.0,
    )
    val MODES_PAIEMENT = listOf("Virement", "Chèque", "Espèces", "Effet", "Autre")
    val STATUTS_ALERTE = setOf("SURLIVRAISON", "MANQUANT", "NON LIVRÉ")
}

@Keep
@IgnoreExtraProperties
data class BonEntity(
    @DocumentId val id: String = "",
    val userId: String = "",
    val dateLivraison: String = "",        // JJ/MM/AAAA
    val numeroBonComplet: String = "",
    val numRotationCamion: Int = 1,
    val chauffeur: String = "",
    val immatriculation: String = "",
    val heureSortie: String = "",          // HH:MM
    val quantiteDemandee: Double = 0.0,    // m³
    val quantiteLivreeCumul: Double = 0.0, // m³
    val dosage: String = "350",
    val client: String = "",
    val projet: String = "",
    val fournisseur: String = BetonDefaults.FOURNISSEUR_DEFAUT,
    val photoPath: String? = null,
    val sourceFilename: String = "",
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PaiementEntity(
    @DocumentId val id: String = "",
    val userId: String = "",
    val datePaiement: String = "", // JJ/MM/AAAA
    val moisConcerne: String = "", // AAAA-MM ou "" (non affecté)
    val fournisseur: String = "",
    val montant: Double = 0.0,     // DA
    val mode: String = "Virement",
    val reference: String = "",
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class TarifEntity(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fournisseur: String = "",
    val prix150: Double = 0.0,
    val prix200: Double = 0.0,
    val prix250: Double = 9500.0,
    val prix300: Double = 10500.0,
    val prix350: Double = 11500.0,
    val prix400: Double = 12500.0,
    val prixAutre: Double = 11500.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toMap(): Map<String, Double> = linkedMapOf(
        "150" to prix150,
        "200" to prix200,
        "250" to prix250,
        "300" to prix300,
        "350" to prix350,
        "400" to prix400,
        "Autre" to prixAutre,
    )

    companion object {
        fun fromMap(fournisseur: String, map: Map<String, Double>, id: String = ""): TarifEntity = TarifEntity(
            id = id.ifEmpty {
                if (fournisseur.trim() == BetonDefaults.TARIF_DEFAUT) BetonDefaults.TARIF_DEFAUT_DOC_ID else ""
            },
            fournisseur = fournisseur.trim(),
            prix150 = map["150"] ?: 0.0,
            prix200 = map["200"] ?: 0.0,
            prix250 = map["250"] ?: 9500.0,
            prix300 = map["300"] ?: 10500.0,
            prix350 = map["350"] ?: 11500.0,
            prix400 = map["400"] ?: 12500.0,
            prixAutre = map["Autre"] ?: 11500.0,
        )
    }
}

@Keep
@IgnoreExtraProperties
data class SettingsEntity(
    @DocumentId val id: String = BetonDefaults.SETTINGS_BILLING_DOC_ID,
    val userId: String = "",
    val pompeActive: Boolean = true,
    val forfaitPompe: Double = 20000.0,
    val seuilPompe: Double = 40.0,
    val prixSupPompe: Double = 500.0,
    val tvaPct: Double = 19.0,
    val toleranceEcartPct: Double = 5.0,
    val themeMode: String = "SYSTEM", // SYSTEM, LIGHT, DARK
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

// Computed Domain Models
data class BonCalcule(
    val bon: BonEntity,
    val dateIso: String,
    val qteLivreeCamion: Double,
    val ecart: Double?,
    val statutEcart: String,
    val puBetonHt: Double,
    val montantBetonHt: Double,
) {
    val enAlerte: Boolean get() = statutEcart in BetonDefaults.STATUTS_ALERTE
}

data class RecapLot(
    val dateLivraison: String,
    val dateIso: String,
    val fournisseur: String,
    val client: String,
    val projet: String,
    val nbBons: Int,
    val dernierNumCamion: Int,
    val qteDemandee: Double,
    val livreCumulMax: Double,
    val livreSommeCamions: Double,
    val bonsEnEcart: Int,
    val coutBetonHt: Double,
    val fraisPompeHt: Double,
    val totalHt: Double,
    val montantTva: Double,
    val totalTtc: Double,
    val dosages: String,
)

data class RecapMensuel(
    val mois: String,
    val fournisseur: String,
    val nbBons: Int,
    val volumeLivre: Double,
    val totalHt: Double,
    val tva: Double,
    val totalTtc: Double,
    val bonsEnEcart: Int,
    val paye: Double,
    val solde: Double,
)

data class SoldeFournisseur(
    val fournisseur: String,
    val volumeLivre: Double,
    val totalTtc: Double,
    val totalPaye: Double,
    val payeNonAffecte: Double,
    val solde: Double,
)

data class ConsoDosage(
    val fournisseur: String,
    val dosage: String,
    val nbBons: Int,
    val volumeTotal: Double,
    val puHt: Double,
    val montantHt: Double,
)

data class DashboardKpis(
    val nbBons: Int = 0,
    val volumeLivre: Double = 0.0,
    val volumeDemande: Double = 0.0,
    val totalHt: Double = 0.0,
    val totalTva: Double = 0.0,
    val totalTtc: Double = 0.0,
    val totalPaye: Double = 0.0,
    val soldeAPayer: Double = 0.0,
    val nbEcarts: Int = 0,
    val nbOk: Int = 0,
    val volumeParFournisseur: List<Pair<String, Double>> = emptyList(),
    val ttcParMoisCumule: List<Pair<String, Double>> = emptyList(),
)

enum class BonStatusFilter(val label: String) {
    TOUS("Tous"),
    ECARTS("Écarts"),
    OK("OK"),
}
