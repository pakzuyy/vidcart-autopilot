package com.vidcart.autopilot

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class UploadTask(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val videoUri: String = "",
    val productImageUri: String = "",
    val caption: String,
    val hashtags: String = "",
    val productLinks: List<String> = emptyList(),
    val autoTapPublish: Boolean = true,
    val status: String = "SIAP"
) {
    fun fullCaptionText(): String {
        val c = caption.trim()
        val h = hashtags.trim()
        return when {
            c.isNotEmpty() && h.isNotEmpty() -> "$c\n\n$h"
            c.isNotEmpty() -> c
            else -> h
        }
    }
}

data class GeminiStudioConfig(
    val apiKey: String = "",
    val veoModel: String = "veo-3.1-generate-preview",
    val characterPhotoUri: String = "",
    val characterProfile: String = "Gunakan karakter sesuai foto referensi, ramah, pencahayaan studio cerah",
    val masterPrompt: String = "Video review produk vertical 9:16 untuk Shopee Video. Karakter memegang dan menunjukkan detail produk secara natural, gerakan kamera halus, pencahayaan bersih, siap jualan.",
    val defaultHashtags: String = "#shopeevideo #racunshopee #shopeehaul #spilproduk #rekomendasishopee"
)

data class SelectorConfig(
    val shopeePackage: String = "com.shopee.id",
    val videoTabLabel: String = "Video",
    val createButtonLabel: String = "Posting",
    val galleryButtonLabel: String = "Galeri",
    val nextButtonLabel: String = "Lanjut",
    val captionFieldHint: String = "Tambahkan deskripsi",
    val addProductLabel: String = "Tambah Produk",
    val addByLinkTabLabel: String = "Tambah dengan Link",
    val addCartItemLabel: String = "Tambah",
    val publishButtonLabel: String = "Posting",
    val stepDelayMs: Long = 2800L
)

object DataStore {
    private const val PREF_NAME = "vidcart_autopilot_prefs"
    private const val KEY_TASKS = "tasks_json"
    private const val KEY_CONFIG = "selector_config_json"
    private const val KEY_GEMINI = "gemini_studio_config_json"

    fun loadTasks(context: Context): MutableList<UploadTask> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_TASKS, null)
        if (raw.isNullOrBlank()) {
            val seed = mutableListOf(
                UploadTask(
                    title = "Contoh: Paket Skincare Glowing",
                    caption = "Nyesel banget baru tau paket skincare ini sebagus ini! Klik keranjang oranye di kiri bawah ya",
                    hashtags = "#shopeevideo #racunshopee #skincareviral #shopeehaul",
                    productLinks = listOf(
                        "https://shopee.co.id/Sunscreen-SPF-50-Tone-Up-i.10293847.5566778899",
                        "https://shopee.co.id/Serum-Vitamin-C-Brightening-i.10293847.6677889900"
                    ),
                    autoTapPublish = true,
                    status = "SIAP"
                )
            )
            saveTasks(context, seed)
            return seed
        }
        val list = mutableListOf<UploadTask>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val links = mutableListOf<String>()
                val linksArr = o.optJSONArray("productLinks")
                if (linksArr != null) {
                    for (j in 0 until linksArr.length()) {
                        val lnk = linksArr.optString(j, "").trim()
                        if (lnk.isNotEmpty()) links.add(lnk)
                    }
                } else {
                    val legacy = o.optString("productLink", "").trim()
                    if (legacy.isNotEmpty()) links.add(legacy)
                }

                list.add(
                    UploadTask(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        title = o.optString("title", "Konten"),
                        videoUri = o.optString("videoUri", ""),
                        productImageUri = o.optString("productImageUri", ""),
                        caption = o.optString("caption", ""),
                        hashtags = o.optString("hashtags", ""),
                        productLinks = links,
                        autoTapPublish = o.optBoolean("autoTapPublish", true),
                        status = o.optString("status", "SIAP")
                    )
                )
            }
        } catch (_: Exception) {
        }
        return list
    }

    fun saveTasks(context: Context, tasks: List<UploadTask>) {
        val arr = JSONArray()
        for (t in tasks) {
            val o = JSONObject()
            o.put("id", t.id)
            o.put("title", t.title)
            o.put("videoUri", t.videoUri)
            o.put("productImageUri", t.productImageUri)
            o.put("caption", t.caption)
            o.put("hashtags", t.hashtags)
            val linksArr = JSONArray()
            for (lnk in t.productLinks) linksArr.put(lnk)
            o.put("productLinks", linksArr)
            o.put("autoTapPublish", t.autoTapPublish)
            o.put("status", t.status)
            arr.put(o)
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TASKS, arr.toString())
            .apply()
    }

    fun updateTaskStatus(context: Context, taskId: String, newStatus: String) {
        val tasks = loadTasks(context)
        val idx = tasks.indexOfFirst { it.id == taskId }
        if (idx >= 0) {
            tasks[idx] = tasks[idx].copy(status = newStatus)
            saveTasks(context, tasks)
        }
    }

    fun loadGeminiConfig(context: Context): GeminiStudioConfig {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_GEMINI, null) ?: return GeminiStudioConfig()
        return try {
            val o = JSONObject(raw)
            val def = GeminiStudioConfig()
            GeminiStudioConfig(
                apiKey = o.optString("apiKey", def.apiKey),
                veoModel = o.optString("veoModel", def.veoModel).ifBlank { def.veoModel },
                characterPhotoUri = o.optString("characterPhotoUri", ""),
                characterProfile = o.optString("characterProfile", def.characterProfile),
                masterPrompt = o.optString("masterPrompt", def.masterPrompt),
                defaultHashtags = o.optString("defaultHashtags", def.defaultHashtags)
            )
        } catch (_: Exception) {
            GeminiStudioConfig()
        }
    }

    fun saveGeminiConfig(context: Context, cfg: GeminiStudioConfig) {
        val o = JSONObject()
        o.put("apiKey", cfg.apiKey)
        o.put("veoModel", cfg.veoModel)
        o.put("characterPhotoUri", cfg.characterPhotoUri)
        o.put("characterProfile", cfg.characterProfile)
        o.put("masterPrompt", cfg.masterPrompt)
        o.put("defaultHashtags", cfg.defaultHashtags)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_GEMINI, o.toString())
            .apply()
    }

    fun loadConfig(context: Context): SelectorConfig {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_CONFIG, null) ?: return SelectorConfig()
        return try {
            val o = JSONObject(raw)
            SelectorConfig(
                shopeePackage = o.optString("shopeePackage", "com.shopee.id"),
                videoTabLabel = o.optString("videoTabLabel", "Video"),
                createButtonLabel = o.optString("createButtonLabel", "Posting"),
                galleryButtonLabel = o.optString("galleryButtonLabel", "Galeri"),
                nextButtonLabel = o.optString("nextButtonLabel", "Lanjut"),
                captionFieldHint = o.optString("captionFieldHint", "Tambahkan deskripsi"),
                addProductLabel = o.optString("addProductLabel", "Tambah Produk"),
                addByLinkTabLabel = o.optString("addByLinkTabLabel", "Tambah dengan Link"),
                addCartItemLabel = o.optString("addCartItemLabel", "Tambah"),
                publishButtonLabel = o.optString("publishButtonLabel", "Posting"),
                stepDelayMs = o.optLong("stepDelayMs", 2800L).coerceIn(1000L, 10000L)
            )
        } catch (_: Exception) {
            SelectorConfig()
        }
    }

    fun saveConfig(context: Context, cfg: SelectorConfig) {
        val o = JSONObject()
        o.put("shopeePackage", cfg.shopeePackage)
        o.put("videoTabLabel", cfg.videoTabLabel)
        o.put("createButtonLabel", cfg.createButtonLabel)
        o.put("galleryButtonLabel", cfg.galleryButtonLabel)
        o.put("nextButtonLabel", cfg.nextButtonLabel)
        o.put("captionFieldHint", cfg.captionFieldHint)
        o.put("addProductLabel", cfg.addProductLabel)
        o.put("addByLinkTabLabel", cfg.addByLinkTabLabel)
        o.put("addCartItemLabel", cfg.addCartItemLabel)
        o.put("publishButtonLabel", cfg.publishButtonLabel)
        o.put("stepDelayMs", cfg.stepDelayMs)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CONFIG, o.toString())
            .apply()
    }
}
