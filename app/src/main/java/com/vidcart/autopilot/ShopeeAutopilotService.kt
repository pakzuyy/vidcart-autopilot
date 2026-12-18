package com.vidcart.autopilot

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

class ShopeeAutopilotService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: ShopeeAutopilotService? = null
            private set

        var onStatusChanged: ((String) -> Unit)? = null
    }

    private enum class Step(val label: String) {
        SEND_OR_LAUNCH_VIDEO("1/6 Mengirim video langsung ke Shopee..."),
        TAP_NEXT_PREVIEW("2/6 Menekan Lanjut/Berikutnya di editor..."),
        FILL_CAPTION("3/6 Mengisi caption & hashtag otomatis..."),
        ADD_PRODUCT("4/6 Membuka menu Tambah Produk..."),
        PASTE_PRODUCT_LINK("5/6 Menempel Link Produk Shopee & klik Tambah..."),
        FINISH_OR_PUBLISH("6/6 Memposting Shopee Video...")
    }

    private val handler = Handler(Looper.getMainLooper())
    private var overlay: FloatingControlManager? = null

    private var currentTask: UploadTask? = null
    private var currentConfig: SelectorConfig = SelectorConfig()
    private var currentStepIndex = 0
    private var currentLinkIndex = 0
    private var isPaused = false
    private var isRunning = false
    private var retryCount = 0

    private val steps = Step.values()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        overlay = FloatingControlManager(
            context = this,
            onTogglePause = { togglePause() },
            onSkipStep = { skipCurrentStep() },
            onStop = { stopTask("Dihentikan oleh pengguna") }
        )
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Driven by safe timed state machine so actions stay human-paced
    }

    override fun onInterrupt() {
        stopTask("Layanan diinterupsi sistem")
    }

    override fun onDestroy() {
        super.onDestroy()
        stopTask("Layanan ditutup")
        instance = null
    }

    fun startTask(task: UploadTask) {
        currentTask = task
        currentConfig = DataStore.loadConfig(this)
        currentStepIndex = 0
        currentLinkIndex = 0
        isPaused = false
        isRunning = true
        retryCount = 0

        copyToClipboard(task.fullCaptionText())
        DataStore.updateTaskStatus(this, task.id, "BERJALAN")
        overlay?.show("Memulai (Tanpa Pause): ${task.title}")
        notifyStatus("Menjalankan: ${task.title}")
        scheduleNextStep(600L)
    }

    fun togglePause() {
        if (!isRunning) return
        isPaused = !isPaused
        if (isPaused) {
            handler.removeCallbacksAndMessages(null)
            overlay?.updateStatus("PAUSE — Tap Lanjut untuk meneruskan", true)
            notifyStatus("Dijeda sementara")
        } else {
            val step = steps.getOrNull(currentStepIndex)
            overlay?.updateStatus("Melanjutkan: ${step?.label ?: ""}", false)
            scheduleNextStep(700L)
        }
    }

    fun skipCurrentStep() {
        if (!isRunning) return
        handler.removeCallbacksAndMessages(null)
        retryCount = 0
        isPaused = false
        currentStepIndex++
        if (currentStepIndex >= steps.size) {
            completeTask()
        } else {
            overlay?.updateStatus("Melompat ke ${steps[currentStepIndex].label}", false)
            scheduleNextStep(700L)
        }
    }

    fun stopTask(reason: String) {
        handler.removeCallbacksAndMessages(null)
        isRunning = false
        isPaused = false
        currentTask?.let {
            if (it.status != "SELESAI") {
                DataStore.updateTaskStatus(this, it.id, "SIAP")
            }
        }
        currentTask = null
        overlay?.hide()
        notifyStatus(reason)
    }

    private fun scheduleNextStep(delayMs: Long) {
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ executeCurrentStep() }, delayMs)
    }

    private fun executeCurrentStep() {
        if (!isRunning || isPaused) return
        val task = currentTask ?: return
        val step = steps.getOrNull(currentStepIndex) ?: run {
            completeTask()
            return
        }

        // Safety: Never bypass CAPTCHA or security verification screens
        if (detectSecurityPrompt()) {
            isPaused = true
            overlay?.updateStatus("PAUSE: Verifikasi/CAPTCHA terdeteksi! Selesaikan manual lalu tap Lanjut.", true)
            notifyStatus("Dijeda: verifikasi keamanan terdeteksi")
            return
        }

        overlay?.updateStatus(step.label, false)

        when (step) {
            Step.SEND_OR_LAUNCH_VIDEO -> {
                if (task.videoUri.isNotBlank()) {
                    val sent = sendVideoDirectlyToShopee(task.videoUri, task.fullCaptionText())
                    if (sent) {
                        advanceStep(currentConfig.stepDelayMs + 1500L)
                        return
                    }
                }
                // Fallback: launch Shopee directly if direct share intent unavailable
                val launchIntent = packageManager.getLaunchIntentForPackage(currentConfig.shopeePackage)
                if (launchIntent == null) {
                    Toast.makeText(this, "Aplikasi Shopee (${currentConfig.shopeePackage}) tidak ditemukan", Toast.LENGTH_LONG).show()
                    stopTask("Aplikasi Shopee tidak ditemukan")
                    return
                }
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launchIntent)
                handler.postDelayed({
                    if (!isRunning || isPaused) return@postDelayed
                    clickNodeByText(currentConfig.videoTabLabel)
                    handler.postDelayed({
                        if (!isRunning || isPaused) return@postDelayed
                        clickNodeByText(currentConfig.createButtonLabel) || clickNodeByText("Buat")
                        handler.postDelayed({
                            if (!isRunning || isPaused) return@postDelayed
                            clickNodeByText(currentConfig.galleryButtonLabel) || clickNodeByText("Unggah")
                            advanceStep(currentConfig.stepDelayMs)
                        }, currentConfig.stepDelayMs)
                    }, currentConfig.stepDelayMs)
                }, currentConfig.stepDelayMs + 1200L)
            }

            Step.TAP_NEXT_PREVIEW -> {
                val tapped = clickNodeByText(currentConfig.nextButtonLabel) ||
                    clickNodeByText("Berikutnya") ||
                    clickNodeByText("Selanjutnya")
                if (tapped) {
                    advanceStep(currentConfig.stepDelayMs)
                } else {
                    // If already on caption page (EditText visible), skip straight to FILL_CAPTION
                    if (findEditText(rootInActiveWindow, "") != null) {
                        advanceStep(1000L)
                    } else {
                        retryOrPause("Tombol '${currentConfig.nextButtonLabel}' belum ketemu")
                    }
                }
            }

            Step.FILL_CAPTION -> {
                val fullText = task.fullCaptionText()
                copyToClipboard(fullText)
                val filled = fillEditTextNode(currentConfig.captionFieldHint, fullText)
                if (filled) {
                    advanceStep(currentConfig.stepDelayMs)
                } else {
                    retryOrPause("Kolom caption belum ketemu (caption + hashtag sudah di clipboard)")
                }
            }

            Step.ADD_PRODUCT -> {
                if (task.productLinks.isEmpty()) {
                    currentStepIndex = Step.FINISH_OR_PUBLISH.ordinal
                    scheduleNextStep(800L)
                    return
                }
                if (clickNodeByText(currentConfig.addProductLabel)) {
                    advanceStep(currentConfig.stepDelayMs)
                } else {
                    retryOrPause("Tombol '${currentConfig.addProductLabel}' belum ketemu")
                }
            }

            Step.PASTE_PRODUCT_LINK -> {
                val links = task.productLinks
                if (currentLinkIndex >= links.size) {
                    advanceStep(1000L)
                    return
                }
                val link = links[currentLinkIndex]
                overlay?.updateStatus(
                    "5/6 Menempel Link Produk ${currentLinkIndex + 1}/${links.size}...",
                    false
                )
                copyToClipboard(link)
                clickNodeByText(currentConfig.addByLinkTabLabel) ||
                    clickNodeByText("Link") ||
                    clickNodeByText("Tautan")

                handler.postDelayed({
                    if (!isRunning || isPaused) return@postDelayed
                    val pasted = fillEditTextNode("link", link) ||
                        fillEditTextNode("tautan", link) ||
                        fillEditTextNode("cari", link)
                    if (!pasted) {
                        retryOrPause("Kolom link produk #${currentLinkIndex + 1} belum ketemu")
                        return@postDelayed
                    }
                    handler.postDelayed({
                        if (!isRunning || isPaused) return@postDelayed
                        clickNodeByText("Impor") ||
                            clickNodeByText("Cari") ||
                            clickNodeByText(currentConfig.addCartItemLabel)
                        handler.postDelayed({
                            if (!isRunning || isPaused) return@postDelayed
                            clickNodeByText(currentConfig.addCartItemLabel)
                            currentLinkIndex++
                            if (currentLinkIndex < links.size) {
                                // Loop back to ADD_PRODUCT for next link
                                currentStepIndex = Step.ADD_PRODUCT.ordinal
                                scheduleNextStep(currentConfig.stepDelayMs)
                            } else {
                                clickNodeByText("Selesai")
                                advanceStep(currentConfig.stepDelayMs)
                            }
                        }, 1800L)
                    }, 1500L)
                }, 1500L)
            }

            Step.FINISH_OR_PUBLISH -> {
                if (task.autoTapPublish) {
                    if (clickNodeByText(currentConfig.publishButtonLabel)) {
                        completeTask()
                    } else {
                        retryOrPause("Tombol '${currentConfig.publishButtonLabel}' belum ketemu")
                    }
                } else {
                    isPaused = true
                    overlay?.updateStatus(
                        "Selesai disiapkan! Cek keranjang & caption lalu tap Posting.",
                        true
                    )
                    DataStore.updateTaskStatus(this, task.id, "SELESAI")
                    notifyStatus("Siap diposting: ${task.title}")
                }
            }
        }
    }

    private fun sendVideoDirectlyToShopee(uriString: String, caption: String): Boolean {
        return try {
            val videoUri = Uri.parse(uriString)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "video/*"
                putExtra(Intent.EXTRA_STREAM, videoUri)
                putExtra(Intent.EXTRA_TEXT, caption)
                setPackage(currentConfig.shopeePackage)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (shareIntent.resolveActivity(packageManager) != null) {
                startActivity(shareIntent)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun advanceStep(delayMs: Long) {
        retryCount = 0
        currentStepIndex++
        scheduleNextStep(delayMs)
    }

    private fun retryOrPause(reason: String) {
        retryCount++
        if (retryCount <= 3) {
            overlay?.updateStatus("$reason (coba ulang $retryCount/3)...", false)
            scheduleNextStep(1800L)
        } else {
            retryCount = 0
            isPaused = true
            overlay?.updateStatus("PAUSE: $reason. Klik manual lalu tap Lewati/Lanjut.", true)
        }
    }

    private fun completeTask() {
        currentTask?.let {
            DataStore.updateTaskStatus(this, it.id, "SELESAI")
            notifyStatus("Selesai diposting: ${it.title}")
        }
        overlay?.updateStatus("Selesai! Video telah diproses penuh.", true)
        handler.postDelayed({ stopTask("Tugas selesai") }, 2500L)
    }

    private fun detectSecurityPrompt(): Boolean {
        val root = rootInActiveWindow ?: return false
        val keywords = listOf("captcha", "verifikasi keamanan", "geser untuk", "puzzle", "bukan robot")
        return containsAnyText(root, keywords)
    }

    private fun containsAnyText(node: AccessibilityNodeInfo?, keywords: List<String>): Boolean {
        if (node == null) return false
        val text = (node.text?.toString() ?: "") + " " + (node.contentDescription?.toString() ?: "")
        val lower = text.lowercase()
        if (keywords.any { lower.contains(it) }) return true
        for (i in 0 until node.childCount) {
            if (containsAnyText(node.getChild(i), keywords)) return true
        }
        return false
    }

    private fun clickNodeByText(query: String): Boolean {
        if (query.isBlank()) return false
        val root = rootInActiveWindow ?: return false
        val target = findNodeByText(root, query.lowercase()) ?: return false
        return performClickUpwards(target)
    }

    private fun findNodeByText(node: AccessibilityNodeInfo?, queryLower: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val t = node.text?.toString()?.lowercase() ?: ""
        val d = node.contentDescription?.toString()?.lowercase() ?: ""
        if (t.contains(queryLower) || d.contains(queryLower)) {
            return node
        }
        for (i in 0 until node.childCount) {
            val found = findNodeByText(node.getChild(i), queryLower)
            if (found != null) return found
        }
        return null
    }

    private fun performClickUpwards(node: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = node
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur.isClickable) {
                return cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            cur = cur.parent
            depth++
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun fillEditTextNode(hintQuery: String, value: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val editNode = findEditText(root, hintQuery.lowercase()) ?: return false
        editNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        return editNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findEditText(node: AccessibilityNodeInfo?, hintLower: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val cls = node.className?.toString() ?: ""
        if (cls.contains("EditText", ignoreCase = true) || node.isEditable) {
            val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                node.hintText?.toString()?.lowercase() ?: ""
            } else {
                ""
            }
            val txt = node.text?.toString()?.lowercase() ?: ""
            if (hintLower.isBlank() || hint.contains(hintLower) || txt.contains(hintLower)) {
                return node
            }
        }
        for (i in 0 until node.childCount) {
            val found = findEditText(node.getChild(i), hintLower)
            if (found != null) return found
        }
        if (hintLower.isNotBlank()) {
            return findEditText(node, "")
        }
        return null
    }

    private fun copyToClipboard(text: String) {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("VidCart Caption", text))
        } catch (_: Exception) {
        }
    }

    private fun notifyStatus(msg: String) {
        onStatusChanged?.invoke(msg)
    }
}
