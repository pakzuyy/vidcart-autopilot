package com.vidcart.autopilot

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var tvPermissionStatus: TextView
    private lateinit var tvLiveStatus: TextView
    private lateinit var taskListContainer: LinearLayout

    private var pickedVideoUri: String = ""
    private var pickedPhotoUri: String = ""
    private var pickedCharacterPhotoUri: String = ""
    private var batchPhotoUris: List<Uri> = emptyList()
    private var videoPickerLabel: TextView? = null
    private var photoPickerLabel: TextView? = null
    private var characterPhotoLabel: TextView? = null
    private var batchPhotosLabel: TextView? = null

    private val videoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            pickedVideoUri = uri.toString()
            videoPickerLabel?.text = "Video siap: ${uri.lastPathSegment ?: "Siap dikirim langsung"}"
        }
    }

    private val photoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            pickedPhotoUri = uri.toString()
            photoPickerLabel?.text = "Foto produk siap: ${uri.lastPathSegment ?: "Terpilih"}"
        }
    }

    private val characterPhotoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            pickedCharacterPhotoUri = uri.toString()
            characterPhotoLabel?.text = "Foto Karakter tersimpan: ${uri.lastPathSegment ?: "Siap dipakai"}"
        }
    }

    private val multiPhotoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            for (u in uris) {
                try {
                    contentResolver.takePersistableUriPermission(
                        u,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                }
            }
            batchPhotoUris = uris
            batchPhotosLabel?.text = "${uris.size} foto produk dipilih → akan dibuat ${uris.size} video AI!"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvPermissionStatus = findViewById(R.id.tvPermissionStatus)
        tvLiveStatus = findViewById(R.id.tvLiveStatus)
        taskListContainer = findViewById(R.id.taskListContainer)

        findViewById<Button>(R.id.btnEnableAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnEnableOverlay).setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }

        findViewById<Button>(R.id.btnBatchAi).setOnClickListener {
            showBatchAiDialog()
        }

        findViewById<Button>(R.id.btnAddTask).setOnClickListener {
            showAddTaskDialog()
        }

        findViewById<Button>(R.id.btnGeminiSetup).setOnClickListener {
            showGeminiStudioDialog()
        }

        findViewById<Button>(R.id.btnConfig).setOnClickListener {
            showSelectorConfigDialog()
        }

        ShopeeAutopilotService.onStatusChanged = { msg ->
            runOnUiThread {
                tvLiveStatus.text = "Status: $msg"
                renderTasks()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStatus()
        renderTasks()
    }

    private fun refreshPermissionStatus() {
        val accActive = ShopeeAutopilotService.instance != null
        val overlayActive = Settings.canDrawOverlays(this)
        val geminiReady = DataStore.loadGeminiConfig(this).apiKey.isNotBlank()
        val accText = if (accActive) "AKTIF" else "BELUM"
        val ovText = if (overlayActive) "AKTIF" else "BELUM"
        val aiText = if (geminiReady) "SIAP" else "BELUM DIISI"
        tvPermissionStatus.text = "Aksesibilitas: $accText | Overlay: $ovText | Gemini AI: $aiText"
    }

    private fun renderTasks() {
        taskListContainer.removeAllViews()
        val tasks = DataStore.loadTasks(this)

        if (tasks.isEmpty()) {
            val empty = TextView(this).apply {
                text = "Belum ada antrean video. Tap '+ Tambah' untuk masukkan foto produk (generate Gemini AI) atau video siap upload."
                setTextColor(Color.parseColor("#646B78"))
                setPadding(16, 32, 16, 32)
            }
            taskListContainer.addView(empty)
            return
        }

        for (task in tasks) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.WHITE)
                setPadding(32, 26, 32, 26)
                elevation = 3f
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.bottomMargin = 24
                layoutParams = lp
            }

            val titleTv = TextView(this).apply {
                text = "[${task.status}] ${task.title}"
                setTextColor(Color.parseColor("#181A1F"))
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            val metaTv = TextView(this).apply {
                val linkCount = task.productLinks.size
                val linkSummary = if (linkCount == 0) {
                    "Belum ada link produk"
                } else {
                    "$linkCount link produk (${task.productLinks.first().take(36)}...)"
                }
                val videoBadge = if (task.videoUri.isNotBlank()) "Video Siap" else "Belum ada file video"
                text = "Keranjang: $linkSummary\nVideo: $videoBadge"
                setTextColor(Color.parseColor("#EE4D2D"))
                textSize = 12f
                setPadding(0, 8, 0, 8)
            }

            val captionTv = TextView(this).apply {
                text = task.fullCaptionText()
                setTextColor(Color.parseColor("#4B5563"))
                textSize = 12f
                maxLines = 4
                setPadding(0, 0, 0, 16)
            }

            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            val btnStart = Button(this).apply {
                text = "Mulai di HP"
                setAllCaps(false)
                setBackgroundColor(Color.parseColor("#EE4D2D"))
                setTextColor(Color.WHITE)
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                lp.marginEnd = 12
                layoutParams = lp
                setOnClickListener {
                    val service = ShopeeAutopilotService.instance
                    if (service == null) {
                        Toast.makeText(
                            this@MainActivity,
                            "Aktifkan izin Aksesibilitas untuk VidCart Autopilot terlebih dahulu!",
                            Toast.LENGTH_LONG
                        ).show()
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    } else {
                        service.startTask(task)
                    }
                }
            }

            val btnDelete = Button(this).apply {
                text = "Hapus"
                setAllCaps(false)
                setBackgroundColor(Color.parseColor("#FEE2E2"))
                setTextColor(Color.parseColor("#DC2626"))
                setOnClickListener {
                    val updated = DataStore.loadTasks(this@MainActivity).filter { it.id != task.id }
                    DataStore.saveTasks(this@MainActivity, updated)
                    renderTasks()
                    Toast.makeText(this@MainActivity, "Antrean dihapus", Toast.LENGTH_SHORT).show()
                }
            }

            btnRow.addView(btnStart)
            btnRow.addView(btnDelete)

            card.addView(titleTv)
            card.addView(metaTv)
            card.addView(captionTv)
            card.addView(btnRow)
            taskListContainer.addView(card)
        }
    }

    private fun showAddTaskDialog() {
        pickedVideoUri = ""
        pickedPhotoUri = ""
        val geminiCfg = DataStore.loadGeminiConfig(this)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 16)
        }

        val etTitle = EditText(this).apply { hint = "Nama / Judul Produk (misal: Paket Skincare Glowing)" }

        // Section 1: Generate Video from Product Photo via Gemini AI
        val tvPhoto = TextView(this).apply {
            text = "Foto Produk (untuk Generate Video AI Gemini):"
            textSize = 12f
            setPadding(0, 14, 0, 4)
        }
        photoPickerLabel = tvPhoto

        val btnPickPhoto = Button(this).apply {
            text = "1. Pilih Foto Produk dari HP"
            setAllCaps(false)
            setOnClickListener { photoPickerLauncher.launch(arrayOf("image/*")) }
        }

        val tvAiProgress = TextView(this).apply {
            text = "Karakter & Master Prompt tersimpan akan dipakai otomatis."
            textSize = 11f
            setTextColor(Color.parseColor("#646B78"))
            setPadding(0, 6, 0, 6)
        }

        val etCaption = EditText(this).apply {
            hint = "Caption Shopee Video (otomatis terisi oleh Gemini atau ketik manual)..."
            minLines = 3
        }

        val btnGenerateAi = Button(this).apply {
            text = "2. Generate Video & Caption (Gemini AI)"
            setAllCaps(false)
            setBackgroundColor(Color.parseColor("#181A1F"))
            setTextColor(Color.WHITE)
        }

        val tvVideo = TextView(this).apply {
            text = "Atau pilih file video manual dari galeri:"
            textSize = 12f
            setPadding(0, 14, 0, 4)
        }
        videoPickerLabel = tvVideo

        val btnPickVideo = Button(this).apply {
            text = "Pilih Video Manual dari Galeri"
            setAllCaps(false)
            setOnClickListener { videoPickerLauncher.launch(arrayOf("video/*")) }
        }

        // Section 2: Multi-link Produk Shopee
        val tvLinks = TextView(this).apply {
            text = "Daftar Link Produk Shopee (bisa lebih dari 1, 1 link per baris):"
            textSize = 12f
            setPadding(0, 14, 0, 4)
        }
        val etLinks = EditText(this).apply {
            hint = "https://shopee.co.id/produk-1\nhttps://shopee.co.id/produk-2"
            minLines = 3
        }

        // Section 3: Editable Hashtags (pre-filled from saved defaultHashtags)
        val tvHashtags = TextView(this).apply {
            text = "Hashtag (otomatis dari pengaturan, bisa diedit):"
            textSize = 12f
            setPadding(0, 12, 0, 4)
        }
        val etHashtags = EditText(this).apply {
            setText(geminiCfg.defaultHashtags)
            hint = "#shopeevideo #racunshopee #shopeehaul"
        }

        val cbAutoPublish = CheckBox(this).apply {
            text = "Otomatis tekan tombol Posting terakhir (tanpa berhenti)"
            isChecked = true
        }

        btnGenerateAi.setOnClickListener {
            if (pickedPhotoUri.isBlank()) {
                Toast.makeText(this, "Pilih Foto Produk dulu!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val latestCfg = DataStore.loadGeminiConfig(this)
            if (latestCfg.apiKey.isBlank()) {
                Toast.makeText(this, "Isi Gemini API Key dulu di tombol 'AI & Tag'!", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            btnGenerateAi.isEnabled = false
            btnGenerateAi.text = "Sedang Generate Video AI..."
            val productName = etTitle.text.toString().trim().ifEmpty { "Produk Pilihan" }

            Thread {
                val res = GeminiVideoClient.generateVideoAndCaptionFromPhoto(
                    context = this,
                    imageUriStr = pickedPhotoUri,
                    productTitle = productName,
                    config = latestCfg,
                    onProgress = { msg ->
                        runOnUiThread { tvAiProgress.text = msg }
                    }
                )
                runOnUiThread {
                    btnGenerateAi.isEnabled = true
                    btnGenerateAi.text = "2. Generate Video & Caption (Gemini AI)"
                    if (!res.generatedCaption.isNullOrBlank()) {
                        etCaption.setText(res.generatedCaption)
                    }
                    if (!res.videoContentUri.isNullOrBlank()) {
                        pickedVideoUri = res.videoContentUri
                        tvVideo.text = "Video AI Gemini SIAP UPLOAD!"
                        tvAiProgress.text = "Berhasil! Video 9:16 & caption siap masuk antrean."
                        Toast.makeText(this, "Video AI Gemini selesai dibuat!", Toast.LENGTH_LONG).show()
                    } else {
                        tvAiProgress.text = "Gagal: ${res.error ?: "Cek API Key / kuota Veo"}"
                        Toast.makeText(this, res.error ?: "Gagal generate video", Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
        }

        container.addView(etTitle)
        container.addView(tvPhoto)
        container.addView(btnPickPhoto)
        container.addView(tvAiProgress)
        container.addView(btnGenerateAi)
        container.addView(tvVideo)
        container.addView(btnPickVideo)
        container.addView(tvLinks)
        container.addView(etLinks)
        container.addView(etCaption)
        container.addView(tvHashtags)
        container.addView(etHashtags)
        container.addView(cbAutoPublish)

        val scroll = ScrollView(this).apply { addView(container) }

        AlertDialog.Builder(this)
            .setTitle("Tambah Konten / Generate AI")
            .setView(scroll)
            .setPositiveButton("Simpan ke Antrean") { _, _ ->
                val title = etTitle.text.toString().trim()
                if (title.isEmpty()) {
                    Toast.makeText(this, "Judul produk wajib diisi", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val parsedLinks = etLinks.text.toString()
                    .split("\n")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }

                val tasks = DataStore.loadTasks(this)
                tasks.add(
                    0,
                    UploadTask(
                        title = title,
                        videoUri = pickedVideoUri,
                        productImageUri = pickedPhotoUri,
                        caption = etCaption.text.toString().trim(),
                        hashtags = etHashtags.text.toString().trim(),
                        productLinks = parsedLinks,
                        autoTapPublish = cbAutoPublish.isChecked,
                        status = "SIAP"
                    )
                )
                DataStore.saveTasks(this, tasks)
                renderTasks()
                Toast.makeText(this, "Konten + ${parsedLinks.size} link produk disimpan!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showBatchAiDialog() {
        batchPhotoUris = emptyList()
        val geminiCfg = DataStore.loadGeminiConfig(this)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 16)
        }

        val tvInfo = TextView(this).apply {
            text = "Pilih banyak foto produk sekaligus (misal 4 foto) → sistem otomatis membuat 4 video 9:16 + caption memakai Karakter & Master Prompt tersimpan!"
            textSize = 12f
            setTextColor(Color.parseColor("#4B5563"))
            setPadding(0, 0, 0, 12)
        }

        val tvCount = TextView(this).apply {
            text = "Belum ada foto dipilih"
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.parseColor("#EE4D2D"))
            setPadding(0, 4, 0, 8)
        }
        batchPhotosLabel = tvCount

        val btnPickMany = Button(this).apply {
            text = "Pilih Banyak Foto Produk Sekaligus"
            setAllCaps(false)
            setBackgroundColor(Color.parseColor("#181A1F"))
            setTextColor(Color.WHITE)
            setOnClickListener { multiPhotoPickerLauncher.launch(arrayOf("image/*")) }
        }

        val tvLinks = TextView(this).apply {
            text = "Link Produk Shopee (opsional, 1 link per baris — baris ke-1 untuk Foto #1, baris ke-2 untuk Foto #2, dst.):"
            textSize = 12f
            setPadding(0, 14, 0, 4)
        }
        val etLinks = EditText(this).apply {
            hint = "https://shopee.co.id/produk-1\nhttps://shopee.co.id/produk-2\nhttps://shopee.co.id/produk-3\nhttps://shopee.co.id/produk-4"
            minLines = 4
        }

        val tvTags = TextView(this).apply {
            text = "Hashtag untuk semua video:"
            textSize = 12f
            setPadding(0, 10, 0, 4)
        }
        val etTags = EditText(this).apply {
            setText(geminiCfg.defaultHashtags)
        }

        val cbAutoPub = CheckBox(this).apply {
            text = "Otomatis tekan Posting saat dijalankan"
            isChecked = true
        }

        container.addView(tvInfo)
        container.addView(tvCount)
        container.addView(btnPickMany)
        container.addView(tvLinks)
        container.addView(etLinks)
        container.addView(tvTags)
        container.addView(etTags)
        container.addView(cbAutoPub)

        val scroll = ScrollView(this).apply { addView(container) }

        AlertDialog.Builder(this)
            .setTitle("Batch AI: Multi-Foto → Multi-Video")
            .setView(scroll)
            .setPositiveButton("Generate Semua Video") { _, _ ->
                if (batchPhotoUris.isEmpty()) {
                    Toast.makeText(this, "Pilih minimal 1 foto produk dulu!", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val latestCfg = DataStore.loadGeminiConfig(this)
                if (latestCfg.apiKey.isBlank()) {
                    Toast.makeText(this, "Isi Gemini API Key dulu di tombol 'AI & Tag'!", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }

                val photosCopy = batchPhotoUris.toList()
                val linkLines = etLinks.text.toString()
                    .split("\n")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                val tags = etTags.text.toString().trim()
                val autoPub = cbAutoPub.isChecked

                Toast.makeText(this, "Memulai Batch Generate ${photosCopy.size} video AI...", Toast.LENGTH_LONG).show()

                Thread {
                    var successCount = 0
                    for ((idx, photoUri) in photosCopy.withIndex()) {
                        val num = idx + 1
                        val rawName = photoUri.lastPathSegment
                            ?.substringAfterLast('/')
                            ?.substringBeforeLast('.')
                            ?.replace('_', ' ')
                            ?.replace('-', ' ')
                            ?.trim()
                            ?.ifEmpty { "Produk #$num" } ?: "Produk #$num"

                        val assignedLinks = when {
                            linkLines.size == photosCopy.size -> listOf(linkLines[idx])
                            linkLines.isNotEmpty() -> linkLines
                            else -> emptyList()
                        }

                        val res = GeminiVideoClient.generateVideoAndCaptionFromPhoto(
                            context = this,
                            imageUriStr = photoUri.toString(),
                            productTitle = rawName,
                            config = latestCfg,
                            onProgress = { stepMsg ->
                                runOnUiThread {
                                    tvLiveStatus.text = "Batch AI [$num/${photosCopy.size}]: $stepMsg"
                                }
                            }
                        )

                        if (!res.videoContentUri.isNullOrBlank()) {
                            val current = DataStore.loadTasks(this)
                            current.add(
                                0,
                                UploadTask(
                                    title = rawName,
                                    videoUri = res.videoContentUri,
                                    productImageUri = photoUri.toString(),
                                    caption = res.generatedCaption ?: "Wajib punya $rawName! Klik keranjang oranye bawah ya!",
                                    hashtags = tags,
                                    productLinks = assignedLinks,
                                    autoTapPublish = autoPub,
                                    status = "SIAP"
                                )
                            )
                            DataStore.saveTasks(this, current)
                            successCount++
                            runOnUiThread { renderTasks() }
                        }
                    }

                    runOnUiThread {
                        tvLiveStatus.text = "Status: Batch selesai! $successCount/${photosCopy.size} video AI siap upload."
                        renderTasks()
                        Toast.makeText(
                            this,
                            "Batch AI selesai: $successCount/${photosCopy.size} video masuk antrean!",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }.start()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showGeminiStudioDialog() {
        val cfg = DataStore.loadGeminiConfig(this)
        pickedCharacterPhotoUri = cfg.characterPhotoUri
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 16)
        }

        fun addField(label: String, initial: String, lines: Int = 1): EditText {
            val tv = TextView(this).apply {
                text = label
                textSize = 12f
                setPadding(0, 12, 0, 2)
            }
            val et = EditText(this).apply {
                setText(initial)
                if (lines > 1) minLines = lines
            }
            container.addView(tv)
            container.addView(et)
            return et
        }

        val etApiKey = addField("Gemini API Key (dari aistudio.google.com/apikey):", cfg.apiKey)
        val etVeoModel = addField("Model Video Veo:", cfg.veoModel)

        val tvCharPhoto = TextView(this).apply {
            text = if (cfg.characterPhotoUri.isNotBlank()) {
                "Foto Karakter: Sudah tersimpan (siap dipakai ke semua video)"
            } else {
                "Foto Karakter Tetap (opsional — pilih 1x dari galeri HP):"
            }
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.parseColor("#EE4D2D"))
            setPadding(0, 14, 0, 6)
        }
        characterPhotoLabel = tvCharPhoto
        container.addView(tvCharPhoto)

        val btnPickCharPhoto = Button(this).apply {
            text = "Pilih Foto Karakter dari Galeri HP"
            setAllCaps(false)
            setBackgroundColor(Color.parseColor("#181A1F"))
            setTextColor(Color.WHITE)
            setOnClickListener { characterPhotoPickerLauncher.launch(arrayOf("image/*")) }
        }
        container.addView(btnPickCharPhoto)

        val etCharacter = addField("Catatan Karakter Tambahan (opsional):", cfg.characterProfile, 2)
        val etPrompt = addField("Master Prompt Video (isi 1x, tersimpan permanen):", cfg.masterPrompt, 4)
        val etHashtags = addField("Setting Hashtag Default (otomatis dipasang):", cfg.defaultHashtags, 2)

        val scroll = ScrollView(this).apply { addView(container) }

        AlertDialog.Builder(this)
            .setTitle("Pengaturan Gemini AI, Karakter & Hashtag")
            .setView(scroll)
            .setPositiveButton("Simpan Permanen") { _, _ ->
                DataStore.saveGeminiConfig(
                    this,
                    GeminiStudioConfig(
                        apiKey = etApiKey.text.toString().trim(),
                        veoModel = etVeoModel.text.toString().trim().ifEmpty { "veo-3.1-generate-preview" },
                        characterPhotoUri = pickedCharacterPhotoUri,
                        characterProfile = etCharacter.text.toString().trim(),
                        masterPrompt = etPrompt.text.toString().trim(),
                        defaultHashtags = etHashtags.text.toString().trim()
                    )
                )
                refreshPermissionStatus()
                Toast.makeText(this, "Foto Karakter, Master Prompt & Hashtag tersimpan!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showSelectorConfigDialog() {
        val cfg = DataStore.loadConfig(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 16)
        }

        fun addField(label: String, initial: String): EditText {
            val tv = TextView(this).apply {
                text = label
                textSize = 12f
                setPadding(0, 12, 0, 2)
            }
            val et = EditText(this).apply { setText(initial) }
            container.addView(tv)
            container.addView(et)
            return et
        }

        val etPkg = addField("Package Shopee:", cfg.shopeePackage)
        val etVideoTab = addField("Teks Tab Video:", cfg.videoTabLabel)
        val etCreate = addField("Teks Tombol Buat/Posting:", cfg.createButtonLabel)
        val etGallery = addField("Teks Tombol Galeri:", cfg.galleryButtonLabel)
        val etCaptionHint = addField("Hint Kolom Caption:", cfg.captionFieldHint)
        val etAddProd = addField("Teks Tambah Produk:", cfg.addProductLabel)
        val etLinkTab = addField("Teks Tab Tambah Link:", cfg.addByLinkTabLabel)
        val etAddItem = addField("Teks Tombol Tambah Item:", cfg.addCartItemLabel)
        val etPublish = addField("Teks Tombol Posting Akhir:", cfg.publishButtonLabel)
        val etDelay = addField("Jeda antar aksi (ms, contoh 2800):", cfg.stepDelayMs.toString())

        val scroll = ScrollView(this).apply { addView(container) }

        AlertDialog.Builder(this)
            .setTitle("Pengaturan Label Tombol Shopee")
            .setView(scroll)
            .setPositiveButton("Simpan") { _, _ ->
                val newCfg = SelectorConfig(
                    shopeePackage = etPkg.text.toString().trim().ifEmpty { "com.shopee.id" },
                    videoTabLabel = etVideoTab.text.toString().trim(),
                    createButtonLabel = etCreate.text.toString().trim(),
                    galleryButtonLabel = etGallery.text.toString().trim(),
                    captionFieldHint = etCaptionHint.text.toString().trim(),
                    addProductLabel = etAddProd.text.toString().trim(),
                    addByLinkTabLabel = etLinkTab.text.toString().trim(),
                    addCartItemLabel = etAddItem.text.toString().trim(),
                    publishButtonLabel = etPublish.text.toString().trim(),
                    stepDelayMs = etDelay.text.toString().toLongOrNull()?.coerceIn(1000L, 10000L) ?: 2800L
                )
                DataStore.saveConfig(this, newCfg)
                Toast.makeText(this, "Pengaturan label disimpan!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }
}
