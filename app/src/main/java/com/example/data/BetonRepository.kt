package com.example.data

import android.content.Context
import android.net.Uri
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class BetonRepository(
    private val db: FirebaseFirestore,
    private val appContext: Context,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        appContext = context.applicationContext,
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("L'utilisateur doit être connecté avec Google.")
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    fun observeBons(uid: String): Flow<List<BonEntity>> = flow {
        val path = "users/$uid/bons"
        emitAll(
            userDoc(uid).collection("bons")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(BonEntity::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observePaiements(uid: String): Flow<List<PaiementEntity>> = flow {
        val path = "users/$uid/paiements"
        emitAll(
            userDoc(uid).collection("paiements")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(PaiementEntity::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeTarifs(uid: String): Flow<List<TarifEntity>> = flow {
        val path = "users/$uid/tarifs"
        emitAll(
            userDoc(uid).collection("tarifs")
                .snapshots()
                .map { snapshot ->
                    val list = snapshot.toObjects(TarifEntity::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    val withDefault = if (list.any { it.fournisseur == BetonDefaults.TARIF_DEFAUT || it.id == BetonDefaults.TARIF_DEFAUT_DOC_ID }) {
                        list
                    } else {
                        listOf(TarifEntity.fromMap(BetonDefaults.TARIF_DEFAUT, BetonDefaults.PU_DEFAUT, BetonDefaults.TARIF_DEFAUT_DOC_ID)) + list
                    }
                    withDefault.sortedWith(
                        compareBy<TarifEntity> { if (it.id == BetonDefaults.TARIF_DEFAUT_DOC_ID || it.fournisseur == BetonDefaults.TARIF_DEFAUT) 0 else 1 }
                            .thenBy { it.fournisseur.lowercase() }
                    )
                }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeSettings(uid: String): Flow<SettingsEntity> = flow {
        val path = "users/$uid/settings/${BetonDefaults.SETTINGS_BILLING_DOC_ID}"
        emitAll(
            userDoc(uid).collection("settings")
                .document(BetonDefaults.SETTINGS_BILLING_DOC_ID)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(SettingsEntity::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?: SettingsEntity()
                    } else {
                        SettingsEntity()
                    }
                }
                .catch { error ->
                    handleStreamError(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    private fun handleStreamError(error: Throwable, op: OperationType, path: String, uid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }

    suspend fun saveBon(bon: BonEntity): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bons"
        return try {
            val uid = requireUserId()
            val normalized = bon.copy(
                fournisseur = bon.fournisseur.trim().ifEmpty { BetonDefaults.FOURNISSEUR_DEFAUT }.take(150),
                dosage = bon.dosage.trim().ifEmpty { "Autre" }.take(30),
                dateLivraison = bon.dateLivraison.trim().take(20),
                numeroBonComplet = bon.numeroBonComplet.trim().take(100),
                numRotationCamion = bon.numRotationCamion.coerceIn(1, 10000),
                chauffeur = bon.chauffeur.trim().take(120),
                immatriculation = bon.immatriculation.trim().take(60),
                heureSortie = bon.heureSortie.trim().take(20),
                quantiteDemandee = bon.quantiteDemandee.coerceIn(0.0, 100000.0),
                quantiteLivreeCumul = bon.quantiteLivreeCumul.coerceIn(0.0, 100000.0),
                client = bon.client.trim().take(150),
                projet = bon.projet.trim().take(150),
                sourceFilename = bon.sourceFilename.trim().take(250),
                notes = bon.notes.trim().take(1000),
                photoPath = bon.photoPath?.trim()?.take(500),
            )
            val col = userDoc(uid).collection("bons")
            if (normalized.id.isBlank()) {
                val docRef = col.document()
                docPath = docRef.path
                val payload = linkedMapOf<String, Any?>(
                    "userId" to uid,
                    "dateLivraison" to normalized.dateLivraison,
                    "numeroBonComplet" to normalized.numeroBonComplet,
                    "numRotationCamion" to normalized.numRotationCamion,
                    "chauffeur" to normalized.chauffeur,
                    "immatriculation" to normalized.immatriculation,
                    "heureSortie" to normalized.heureSortie,
                    "quantiteDemandee" to normalized.quantiteDemandee,
                    "quantiteLivreeCumul" to normalized.quantiteLivreeCumul,
                    "dosage" to normalized.dosage,
                    "client" to normalized.client,
                    "projet" to normalized.projet,
                    "fournisseur" to normalized.fournisseur,
                    "photoPath" to normalized.photoPath,
                    "sourceFilename" to normalized.sourceFilename,
                    "notes" to normalized.notes,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null } as Map<String, Any>
                docRef.set(payload).await()
                Result.success(docRef.id)
            } else {
                val docRef = col.document(normalized.id)
                docPath = docRef.path
                val updates = linkedMapOf<String, Any?>(
                    "dateLivraison" to normalized.dateLivraison,
                    "numeroBonComplet" to normalized.numeroBonComplet,
                    "numRotationCamion" to normalized.numRotationCamion,
                    "chauffeur" to normalized.chauffeur,
                    "immatriculation" to normalized.immatriculation,
                    "heureSortie" to normalized.heureSortie,
                    "quantiteDemandee" to normalized.quantiteDemandee,
                    "quantiteLivreeCumul" to normalized.quantiteLivreeCumul,
                    "dosage" to normalized.dosage,
                    "client" to normalized.client,
                    "projet" to normalized.projet,
                    "fournisseur" to normalized.fournisseur,
                    "photoPath" to normalized.photoPath,
                    "sourceFilename" to normalized.sourceFilename,
                    "notes" to normalized.notes,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null } as Map<String, Any>
                docRef.update(updates).await()
                Result.success(normalized.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (bon.id.isBlank()) OperationType.CREATE else OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBon(bon: BonEntity): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bons/${bon.id}"
        return try {
            val uid = requireUserId()
            require(bon.id.isNotBlank()) { "ID de bon invalide" }
            val docRef = userDoc(uid).collection("bons").document(bon.id)
            docPath = docRef.path
            docRef.delete().await()
            bon.photoPath?.let { path ->
                withContext(Dispatchers.IO) {
                    runCatching {
                        val file = File(path)
                        if (file.exists() && file.parentFile?.name == "bon_photos") {
                            file.delete()
                        }
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun savePaiement(paiement: PaiementEntity): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/paiements"
        return try {
            val uid = requireUserId()
            val safeMode = if (paiement.mode in BetonDefaults.MODES_PAIEMENT) paiement.mode else "Autre"
            val col = userDoc(uid).collection("paiements")
            if (paiement.id.isBlank()) {
                val docRef = col.document()
                docPath = docRef.path
                val payload = mapOf<String, Any>(
                    "userId" to uid,
                    "datePaiement" to paiement.datePaiement.trim().take(20),
                    "moisConcerne" to paiement.moisConcerne.trim().take(10),
                    "fournisseur" to paiement.fournisseur.trim().ifEmpty { BetonDefaults.FOURNISSEUR_DEFAUT }.take(150),
                    "montant" to paiement.montant.coerceIn(0.0, 1_000_000_000.0),
                    "mode" to safeMode,
                    "reference" to paiement.reference.trim().take(150),
                    "note" to paiement.note.trim().take(500),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(payload).await()
                Result.success(docRef.id)
            } else {
                val docRef = col.document(paiement.id)
                docPath = docRef.path
                docRef.update(
                    mapOf<String, Any>(
                        "datePaiement" to paiement.datePaiement.trim().take(20),
                        "moisConcerne" to paiement.moisConcerne.trim().take(10),
                        "fournisseur" to paiement.fournisseur.trim().ifEmpty { BetonDefaults.FOURNISSEUR_DEFAUT }.take(150),
                        "montant" to paiement.montant.coerceIn(0.0, 1_000_000_000.0),
                        "mode" to safeMode,
                        "reference" to paiement.reference.trim().take(150),
                        "note" to paiement.note.trim().take(500),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
                Result.success(paiement.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (paiement.id.isBlank()) OperationType.CREATE else OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deletePaiement(paiement: PaiementEntity): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/paiements/${paiement.id}"
        return try {
            val uid = requireUserId()
            require(paiement.id.isNotBlank())
            val docRef = userDoc(uid).collection("paiements").document(paiement.id)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveTarif(tarif: TarifEntity): Result<Unit> {
        val name = tarif.fournisseur.trim().take(150)
        if (name.isEmpty()) return Result.failure(IllegalArgumentException("Nom de fournisseur requis."))
        val docId = when {
            name == BetonDefaults.TARIF_DEFAUT -> BetonDefaults.TARIF_DEFAUT_DOC_ID
            tarif.id.isNotBlank() -> tarif.id
            else -> {
                val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(40)
                "tarif_${slug.ifEmpty { "fourn" }}_${UUID.randomUUID().toString().take(6)}"
            }
        }
        val docRefPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tarifs/$docId"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("tarifs").document(docId)
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(
                    mapOf<String, Any>(
                        "prix150" to tarif.prix150.coerceIn(0.0, 100_000_000.0),
                        "prix200" to tarif.prix200.coerceIn(0.0, 100_000_000.0),
                        "prix250" to tarif.prix250.coerceIn(0.0, 100_000_000.0),
                        "prix300" to tarif.prix300.coerceIn(0.0, 100_000_000.0),
                        "prix350" to tarif.prix350.coerceIn(0.0, 100_000_000.0),
                        "prix400" to tarif.prix400.coerceIn(0.0, 100_000_000.0),
                        "prixAutre" to tarif.prixAutre.coerceIn(0.0, 100_000_000.0),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf<String, Any>(
                        "userId" to uid,
                        "fournisseur" to name,
                        "prix150" to tarif.prix150.coerceIn(0.0, 100_000_000.0),
                        "prix200" to tarif.prix200.coerceIn(0.0, 100_000_000.0),
                        "prix250" to tarif.prix250.coerceIn(0.0, 100_000_000.0),
                        "prix300" to tarif.prix300.coerceIn(0.0, 100_000_000.0),
                        "prix350" to tarif.prix350.coerceIn(0.0, 100_000_000.0),
                        "prix400" to tarif.prix400.coerceIn(0.0, 100_000_000.0),
                        "prixAutre" to tarif.prixAutre.coerceIn(0.0, 100_000_000.0),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRefPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTarif(tarif: TarifEntity): Result<Unit> {
        if (tarif.id == BetonDefaults.TARIF_DEFAUT_DOC_ID || tarif.fournisseur == BetonDefaults.TARIF_DEFAUT || tarif.id.isBlank()) {
            return Result.failure(IllegalArgumentException("Le tarif Défaut ne peut pas être supprimé."))
        }
        val docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tarifs/${tarif.id}"
        return try {
            val uid = requireUserId()
            userDoc(uid).collection("tarifs").document(tarif.id).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveSettings(settings: SettingsEntity): Result<Unit> {
        val docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/settings/${BetonDefaults.SETTINGS_BILLING_DOC_ID}"
        return try {
            val uid = requireUserId()
            val safeTheme = if (settings.themeMode in setOf("SYSTEM", "LIGHT", "DARK")) settings.themeMode else "SYSTEM"
            val docRef = userDoc(uid).collection("settings").document(BetonDefaults.SETTINGS_BILLING_DOC_ID)
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(
                    mapOf<String, Any>(
                        "pompeActive" to settings.pompeActive,
                        "forfaitPompe" to settings.forfaitPompe.coerceIn(0.0, 100_000_000.0),
                        "seuilPompe" to settings.seuilPompe.coerceIn(0.0, 100_000.0),
                        "prixSupPompe" to settings.prixSupPompe.coerceIn(0.0, 100_000_000.0),
                        "tvaPct" to settings.tvaPct.coerceIn(0.0, 100.0),
                        "toleranceEcartPct" to settings.toleranceEcartPct.coerceIn(0.0, 100.0),
                        "themeMode" to safeTheme,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf<String, Any>(
                        "userId" to uid,
                        "pompeActive" to settings.pompeActive,
                        "forfaitPompe" to settings.forfaitPompe.coerceIn(0.0, 100_000_000.0),
                        "seuilPompe" to settings.seuilPompe.coerceIn(0.0, 100_000.0),
                        "prixSupPompe" to settings.prixSupPompe.coerceIn(0.0, 100_000_000.0),
                        "tvaPct" to settings.tvaPct.coerceIn(0.0, 100.0),
                        "toleranceEcartPct" to settings.toleranceEcartPct.coerceIn(0.0, 100.0),
                        "themeMode" to safeTheme,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearAllRecords(): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        return try {
            val bonsSnap = userDoc(uid).collection("bons").get().await()
            val paySnap = userDoc(uid).collection("paiements").get().await()
            val allRefs = bonsSnap.documents.map { it.reference } + paySnap.documents.map { it.reference }
            allRefs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it) }
                batch.commit().await()
            }
            withContext(Dispatchers.IO) {
                val dir = File(appContext.filesDir, "bon_photos")
                if (dir.exists()) {
                    dir.listFiles()?.forEach { runCatching { it.delete() } }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun copyPhotoToInternalStorage(uri: Uri): Pair<String, String>? =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(appContext.filesDir, "bon_photos").apply { mkdirs() }
                val dest = File(dir, "bon_${UUID.randomUUID()}.jpg")
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                } ?: return@withContext null
                dest.absolutePath to (uri.lastPathSegment ?: dest.name)
            }.getOrNull()
        }
}
