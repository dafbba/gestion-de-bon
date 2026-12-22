package com.example.firebase

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.example.data.BetonDefaults
import com.example.data.BonEntity
import com.example.domain.BetonCalculator
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

private const val TAG = "BonScannerService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class BonScannerService {

    private val bonSchema = Schema.obj(
        properties = mapOf(
            "date_livraison" to Schema.string(description = "Date de livraison au format JJ/MM/AAAA"),
            "numero_bon_complet" to Schema.string(description = "Numéro complet du bon de livraison"),
            "num_rotation_camion" to Schema.integer(description = "Numéro de rotation/voyage du camion toupie (>= 1)"),
            "chauffeur" to Schema.string(description = "Nom du chauffeur"),
            "immatriculation" to Schema.string(description = "Numéro d'immatriculation du camion"),
            "heure_sortie" to Schema.string(description = "Heure de sortie de centrale au format HH:MM"),
            "quantite_demandee" to Schema.double(description = "Quantité de béton demandée/commandée en m³"),
            "quantite_livree_cumul" to Schema.double(description = "Quantité cumulée livrée affichée sur le bon en m³"),
            "dosage" to Schema.string(description = "Dosage ciment en kg/m³ (150, 200, 250, 300, 350, 400 ou texte brut)"),
            "client" to Schema.string(description = "Nom du client"),
            "projet" to Schema.string(description = "Nom du projet ou chantier"),
            "fournisseur" to Schema.string(description = "Nom de la centrale à béton / fournisseur"),
        ),
        optionalProperties = listOf(
            "chauffeur",
            "immatriculation",
            "heure_sortie",
            "client",
            "projet",
        ),
    )

    private val instructionText = content {
        text(
            "Tu es un expert en extraction de bons de livraison de béton prêt à l'emploi (Algérie/France). " +
                "Extrais précisément les 12 champs demandés depuis la photo du bon. " +
                "Retourne JJ/MM/AAAA pour la date, HH:MM pour l'heure, un entier >= 1 pour num_rotation_camion " +
                "(si absent, mets 1), et des nombres décimaux en m³ pour les quantités. " +
                "Si un texte est illisible ou absent, retourne une chaîne vide (ou 0 pour un nombre)."
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = bonSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = instructionText,
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = instructionText,
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun scanBonPhoto(photoPath: String, sourceFilename: String): Result<BonEntity> {
        return try {
            val bitmap = withContext(Dispatchers.IO) { decodeScaledBitmap(photoPath) }
                ?: return Result.failure(IllegalArgumentException("Impossible de lire la photo sélectionnée."))

            val prompt = content {
                image(bitmap)
                text("Analyse ce bon de livraison de béton et retourne les champs au format JSON strict.")
            }

            val jsonText = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }

            if (jsonText.isBlank()) {
                return Result.failure(IllegalStateException("Le modèle IA a retourné une réponse vide."))
            }

            val obj = JSONObject(jsonText)
            val parsed = BonEntity(
                dateLivraison = obj.optString("date_livraison", "").trim(),
                numeroBonComplet = obj.optString("numero_bon_complet", "").trim(),
                numRotationCamion = obj.optInt("num_rotation_camion", 1).coerceAtLeast(1),
                chauffeur = obj.optString("chauffeur", "").trim(),
                immatriculation = obj.optString("immatriculation", "").trim(),
                heureSortie = obj.optString("heure_sortie", "").trim(),
                quantiteDemandee = obj.optDouble("quantite_demandee", 0.0).takeIf { !it.isNaN() && it >= 0 } ?: 0.0,
                quantiteLivreeCumul = obj.optDouble("quantite_livree_cumul", 0.0).takeIf { !it.isNaN() && it >= 0 } ?: 0.0,
                dosage = BetonCalculator.normaliserDosage(obj.optString("dosage", "")),
                client = obj.optString("client", "").trim(),
                projet = obj.optString("projet", "").trim(),
                fournisseur = obj.optString("fournisseur", "").trim().ifEmpty { BetonDefaults.FOURNISSEUR_DEFAUT },
                photoPath = photoPath,
                sourceFilename = sourceFilename,
            )
            Result.success(parsed)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI scan timed out after fallback attempt", e)
            Result.failure(Exception("Délai dépassé lors de la lecture du bon. Veuillez réessayer."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI bon scan failed", e)
            Result.failure(Exception(e.localizedMessage ?: "Erreur lors de l'analyse IA du bon."))
        }
    }

    private fun decodeScaledBitmap(path: String): Bitmap? {
        val file = File(path)
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val maxDim = max(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (maxDim / sampleSize > 1600) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeFile(path, opts) ?: return null
        // Re-encode lightly if needed to keep inline payload well under 20MB
        val out = ByteArrayOutputStream()
        decoded.compress(Bitmap.CompressFormat.JPEG, 82, out)
        val bytes = out.toByteArray()
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: decoded
    }
}
