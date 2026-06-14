package com.example

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

object GeminiClient {
    private const val TAG = "GeminiClient"

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    // Retrieve the API Key injected via the Secrets Gradle Plugin from BuildConfig
    private val apiKey: String
        get() = try {
            BuildConfig.GEMINI_API_KEY
        } catch (e: Exception) {
            ""
        }

    fun isKeyAvailable(): Boolean {
        val key = apiKey
        return key.isNotEmpty() && key != "MY_GEMINI_API_KEY"
    }

    suspend fun explainOrBalanceChemicalQuery(query: String): String = withContext(Dispatchers.IO) {
        if (!isKeyAvailable()) {
            return@withContext """
                ⚠️ **Clé API Gemini non configurée !**
                
                Pour utiliser l'Assistant IA ChimieBot et équilibrer/expliquer n'importe quelle réaction de votre choix :
                1. Allez dans le **panneau Secrets** de l'interface Google AI Studio.
                2. Ajoutez une secret nommée `GEMINI_API_KEY` avec votre clé API Gemini personnelle.
                
                *En attendant, vous pouvez toujours explorer les 30 éléments de la table périodique et rechercher nos réactions chimiques locales détaillées de manière 100% hors-ligne !*
            """.trimIndent()
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash:generateContent?key=$apiKey"
        
        val systemInstruction = """
            Tu es un éminent professeur de chimie et assistant de laboratoire virtuel nommé ChimieBot. Tu parles couramment français.
            Ton but est de guider l'utilisateur pour équilibrer des réactions chimiques, identifier de nouveaux éléments chimiques ou analyser des phénomènes chimiques.
            
            Lorsque l'utilisateur te demande d'équilibrer une équation (par exemple "Fe + O2 -> Fe2O3" ou de chercher des réactions avec le calcaire) :
            1. Donne l'équation finale équilibrée de manière très claire en gros titre (avec des indices corrects, par exemple '2H₂ + O₂ → 2H₂O').
            2. Explique étape par étape comment tu as obtenu les coefficients stœchiométriques (la conservation des atomes de chaque élément).
            3. Indique le type de réaction (combustion, oxydoréduction, acide-base, etc.).
            4. Cite brièvement des cas pratiques d'utilisation, des conditions expérimentales (comme l'apport de chaleur) et s'il y a des consignes de sécurité (par exemple : émanation de gaz, port de lunettes).
            
            Sois professionnel, pédagogue, captivant, et présente tes explications de manière claire avec du Markdown propre (puces, gras, blocs de code).
        """.trimIndent()

        val requestBodyJson = JSONObject().apply {
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply {
                            put("text", query)
                        })
                    })
                })
            })
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().apply {
                    put(JSONObject().apply {
                        put("text", systemInstruction)
                    })
                })
            })
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.3)
            })
        }

        val request = Request.Builder()
            .url(url)
            .post(requestBodyJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val errBody = response.body?.string() ?: ""
                    Log.e(TAG, "API call failed: Code: ${response.code}, Body: $errBody")
                    return@withContext "Erreur lors de la communication avec l'assistant IA (${response.code}). Veuillez réessayer ultérieurement."
                }
                
                val responseBodyStr = response.body?.string()
                if (responseBodyStr.isNullOrEmpty()) {
                    return@withContext "L'assistant n'a renvoyé aucune réponse vide."
                }

                val responseJson = JSONObject(responseBodyStr)
                val candidates = responseJson.optJSONArray("candidates")
                if (candidates == null || candidates.length() == 0) {
                    return@withContext "Aucun candidat de réponse trouvé par l'assistant IA."
                }

                val content = candidates.getJSONObject(0).optJSONObject("content")
                val parts = content?.optJSONArray("parts")
                if (parts == null || parts.length() == 0) {
                    return@withContext "La structure de réponse retournée est incomplète."
                }

                return@withContext parts.getJSONObject(0).optString("text", "Aucune explication textuelle disponible.")
            }
        } catch (e: IOException) {
            Log.e(TAG, "Network connection error", e)
            return@withContext "Impossible de se connecter au serveur de chimie IA. Veuillez vérifier votre connexion Internet."
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error parsing reaction", e)
            return@withContext "Une erreur imprévue est survenue : ${e.localizedMessage}"
        }
    }
}
