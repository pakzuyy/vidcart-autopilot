package com.vidcart.autopilot

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class GeminiGenerationResult(
    val videoContentUri: String?,
    val generatedCaption: String?,
    val error: String? = null
)

object GeminiVideoClient {
    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"

    fun generateVideoAndCaptionFromPhoto(
        context: Context,
        imageUriStr: String,
        productTitle: String,
        config: GeminiStudioConfig,
        onProgress: (String) -> Unit
    ): GeminiGenerationResult {
        val apiKey = config.apiKey.trim()
        if (apiKey.isEmpty()) {
            return GeminiGenerationResult(null, null, "Gemini API Key belum diisi di menu 'AI & Hashtag'.")
        }

        return try {
            onProgress("Membaca foto produk...")
            val uri = Uri.parse(imageUriStr)
            val mimeType = context.contentResolver.getType(uri) ?: "image/jpeg"
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return GeminiGenerationResult(null, null, "Gagal membaca file foto produk.")
            val base64Img = Base64.encodeToString(bytes, Base64.NO_WRAP)

            // 1. Generate Caption via Gemini Flash
            onProgress("Membuat caption affiliate via Gemini...")
            val caption = generateCaption(apiKey, base64Img, mimeType, productTitle)

            // 2. Start Veo Image-to-Video Long Running Operation
            onProgress("Mengirim foto + karakter + prompt ke Gemini Veo...")
            val fullPrompt = buildString {
                if (config.characterProfile.isNotBlank()) {
                    append("Character: ").append(config.characterProfile.trim()).append(". ")
                }
                if (config.masterPrompt.isNotBlank()) {
                    append(config.masterPrompt.trim()).append(". ")
                }
                if (productTitle.isNotBlank()) {
                    append("Featured product: ").append(productTitle.trim()).append(".")
                }
            }

            // Optional Character Reference Photo (saved once in AI & Tag)
            val referenceImagesArray = JSONArray()
            if (config.characterPhotoUri.isNotBlank()) {
                try {
                    val charUri = Uri.parse(config.characterPhotoUri)
                    val charMime = context.contentResolver.getType(charUri) ?: "image/jpeg"
                    val charBytes = context.contentResolver.openInputStream(charUri)?.use { it.readBytes() }
                    if (charBytes != null && charBytes.isNotEmpty()) {
                        val charBase64 = Base64.encodeToString(charBytes, Base64.NO_WRAP)
                        referenceImagesArray.put(JSONObject().apply {
                            put("image", JSONObject().apply {
                                put("bytesBase64Encoded", charBase64)
                                put("mimeType", charMime)
                            })
                            put("referenceType", "asset")
                        })
                    }
                } catch (_: Exception) {
                }
            }

            val instanceObj = JSONObject().apply {
                put("prompt", fullPrompt)
                put("image", JSONObject().apply {
                    put("bytesBase64Encoded", base64Img)
                    put("mimeType", mimeType)
                })
                if (referenceImagesArray.length() > 0) {
                    put("referenceImages", referenceImagesArray)
                }
            }

            val payload = JSONObject().apply {
                put("instances", JSONArray().apply {
                    put(instanceObj)
                })
                put("parameters", JSONObject().apply {
                    put("aspectRatio", "9:16")
                    put("resolution", "720p")
                    put("durationSeconds", 8)
                    put("sampleCount", 1)
                })
            }

            val model = config.veoModel.trim().ifEmpty { "veo-3.1-generate-preview" }
            val startResp = postJson("$BASE_URL/models/$model:predictLongRunning", apiKey, payload)
            val opName = startResp.optString("name", "")
            if (opName.isBlank()) {
                val errMsg = startResp.optJSONObject("error")?.optString("message") ?: "Gagal memulai Veo API"
                return GeminiGenerationResult(null, caption, errMsg)
            }

            // 3. Poll until done (max ~3 minutes)
            var videoDownloadUrl: String? = null
            for (attempt in 1..36) {
                onProgress("Merender video AI Veo (${attempt * 5} detik)...")
                Thread.sleep(5000L)
                val pollResp = getJson("$BASE_URL/$opName", apiKey)
                if (pollResp.optBoolean("done", false)) {
                    val err = pollResp.optJSONObject("error")
                    if (err != null) {
                        return GeminiGenerationResult(null, caption, err.optString("message", "Render Veo gagal"))
                    }
                    val respObj = pollResp.optJSONObject("response")
                    val genResp = respObj?.optJSONObject("generateVideoResponse")
                    val samples = genResp?.optJSONArray("generatedSamples")
                    if (samples != null && samples.length() > 0) {
                        videoDownloadUrl = samples.getJSONObject(0)
                            .optJSONObject("video")
                            ?.optString("uri", null)
                    }
                    break
                }
            }

            if (videoDownloadUrl.isNullOrBlank()) {
                return GeminiGenerationResult(null, caption, "Timeout atau URI video tidak ditemukan dari Veo.")
            }

            // 4. Download MP4 to app filesDir/videos/ and expose via FileProvider
            onProgress("Mengunduh hasil video MP4 ke HP...")
            val videosDir = File(context.filesDir, "videos").apply { mkdirs() }
            val outFile = File(videosDir, "vidcart_${System.currentTimeMillis()}.mp4")
            downloadFile(videoDownloadUrl, apiKey, outFile)

            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            GeminiGenerationResult(contentUri.toString(), caption, null)
        } catch (e: Exception) {
            GeminiGenerationResult(null, null, e.message ?: "Terjadi kesalahan saat menghubungi Gemini API")
        }
    }

    private fun generateCaption(
        apiKey: String,
        base64Img: String,
        mimeType: String,
        productTitle: String
    ): String {
        return try {
            val prompt = "Buatkan 1 caption singkat bahasa Indonesia yang menarik dan natural untuk Shopee Video Affiliate untuk produk '$productTitle' berdasarkan foto ini. Ajak penonton klik keranjang oranye di kiri bawah. Jangan sertakan hashtag."
            val body = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().put("text", prompt))
                            put(JSONObject().put("inlineData", JSONObject().apply {
                                put("mimeType", mimeType)
                                put("data", base64Img)
                            }))
                        })
                    })
                })
            }
            val resp = postJson("$BASE_URL/models/gemini-2.5-flash:generateContent", apiKey, body)
            val candidates = resp.optJSONArray("candidates")
            val text = candidates?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text", "")
                ?.trim()
            if (!text.isNullOrBlank()) text else "Wajib punya $productTitle ini! Langsung klik keranjang oranye di kiri bawah ya!"
        } catch (_: Exception) {
            "Wajib punya $productTitle ini! Langsung klik keranjang oranye di kiri bawah ya!"
        }
    }

    private fun postJson(urlStr: String, apiKey: String, body: JSONObject): JSONObject {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("x-goog-api-key", apiKey)
            setRequestProperty("Content-Type", "application/json")
            connectTimeout = 20000
            readTimeout = 45000
            doOutput = true
        }
        BufferedOutputStream(conn.outputStream).use { os ->
            os.write(body.toString().toByteArray(Charsets.UTF_8))
        }
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
        conn.disconnect()
        return JSONObject(text)
    }

    private fun getJson(urlStr: String, apiKey: String): JSONObject {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("x-goog-api-key", apiKey)
            connectTimeout = 20000
            readTimeout = 30000
        }
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
        conn.disconnect()
        return JSONObject(text)
    }

    private fun downloadFile(urlStr: String, apiKey: String, outFile: File) {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("x-goog-api-key", apiKey)
            instanceFollowRedirects = true
            connectTimeout = 20000
            readTimeout = 60000
        }
        conn.inputStream.use { input ->
            FileOutputStream(outFile).use { output ->
                input.copyTo(output)
            }
        }
        conn.disconnect()
    }
}
