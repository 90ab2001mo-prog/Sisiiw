package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.util.DisplayMetrics
import android.view.Display
import com.example.model.RequiredTemplates
import com.example.model.ResolutionStatus
import com.example.model.TemplateManifest
import com.example.model.TemplateSpec
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Manages calibrated templates and templates.json.
 * Reads bundled defaults from assets/templates/ first, and persists user-calibrated
 * crops into internal storage (filesDir/templates/) because APK assets are read-only at runtime.
 */
class TemplateStore(private val context: Context) {

    private val templatesDir: File = File(context.filesDir, "templates").apply { mkdirs() }
    private val manifestFile: File = File(templatesDir, "templates.json")
    private val bitmapCache = ConcurrentHashMap<String, Bitmap>()

    private val _manifest = MutableStateFlow(TemplateManifest(templates = RequiredTemplates.defaults))
    val manifest: StateFlow<TemplateManifest> = _manifest.asStateFlow()

    init {
        reload()
    }

    @Synchronized
    fun reload() {
        bitmapCache.clear()
        val parsed = when {
            manifestFile.exists() -> runCatching { parseManifest(manifestFile.readText()) }.getOrNull()
            else -> runCatching {
                context.assets.open("templates/templates.json").bufferedReader().use {
                    parseManifest(it.readText())
                }
            }.getOrNull()
        } ?: TemplateManifest(templates = RequiredTemplates.defaults)

        val merged = mergeWithRequired(parsed)
        _manifest.value = merged
    }

    private fun mergeWithRequired(parsed: TemplateManifest): TemplateManifest {
        val byName = parsed.templates.associateBy { it.name }.toMutableMap()
        val ordered = mutableListOf<TemplateSpec>()

        for (def in RequiredTemplates.defaults) {
            val existing = byName.remove(def.name)
            if (existing != null) {
                val hasFile = getTemplateFile(existing.name).exists() || hasAssetTemplate(existing.name)
                ordered.add(existing.copy(calibrated = existing.calibrated || hasFile))
            } else {
                val hasFile = getTemplateFile(def.name).exists() || hasAssetTemplate(def.name)
                ordered.add(def.copy(calibrated = hasFile))
            }
        }
        // Preserve any calibrated digit or extra templates
        byName.values.sortedBy { it.name }.forEach { spec ->
            val hasFile = getTemplateFile(spec.name).exists() || hasAssetTemplate(spec.name)
            ordered.add(spec.copy(calibrated = spec.calibrated || hasFile))
        }
        return parsed.copy(templates = ordered)
    }

    fun getSpec(name: String): TemplateSpec? =
        _manifest.value.templates.firstOrNull { it.name == name }

    fun getTemplateBitmap(name: String): Bitmap? {
        bitmapCache[name]?.let { if (!it.isRecycled) return it }

        val localFile = getTemplateFile(name)
        val decoded: Bitmap? = when {
            localFile.exists() -> BitmapFactory.decodeFile(localFile.absolutePath)
            else -> runCatching {
                context.assets.open("templates/$name.png").use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
        }
        if (decoded != null) {
            bitmapCache[name] = decoded
        }
        return decoded
    }

    fun getTemplateFile(name: String): File = File(templatesDir, "$name.png")

    private fun hasAssetTemplate(name: String): Boolean = runCatching {
        context.assets.open("templates/$name.png").use { true }
    }.getOrDefault(false)

    @Synchronized
    fun saveTemplate(
        name: String,
        label: String,
        crop: Bitmap,
        roi: Rect?,
        threshold: Float,
        screenWidth: Int,
        screenHeight: Int,
        isOptional: Boolean = false,
    ): TemplateSpec {
        val file = getTemplateFile(name)
        FileOutputStream(file).use { out ->
            crop.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmapCache[name] = crop.copy(Bitmap.Config.ARGB_8888, false)

        val updatedSpec = TemplateSpec(
            name = name,
            label = label,
            threshold = threshold.coerceIn(0.45f, 0.98f),
            width = crop.width,
            height = crop.height,
            roi = roi,
            calibrated = true,
            isOptional = isOptional,
        )

        val current = _manifest.value
        val nextList = current.templates.toMutableList()
        val idx = nextList.indexOfFirst { it.name == name }
        if (idx >= 0) nextList[idx] = updatedSpec else nextList.add(updatedSpec)

        val nextManifest = current.copy(
            referenceWidth = if (screenWidth > 0) screenWidth else current.referenceWidth,
            referenceHeight = if (screenHeight > 0) screenHeight else current.referenceHeight,
            templates = nextList,
        )
        writeManifest(nextManifest)
        _manifest.value = nextManifest
        return updatedSpec
    }

    @Synchronized
    fun deleteTemplate(name: String) {
        val file = getTemplateFile(name)
        if (file.exists()) file.delete()
        bitmapCache.remove(name)

        val current = _manifest.value
        val nextList = current.templates.map { spec ->
            if (spec.name == name) spec.copy(calibrated = false, width = 0, height = 0, roi = null)
            else spec
        }
        val nextManifest = current.copy(templates = nextList)
        writeManifest(nextManifest)
        _manifest.value = nextManifest
    }

    fun getCurrentResolution(): Pair<Int, Int> {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val display = dm.getDisplay(Display.DEFAULT_DISPLAY)
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        display?.getRealMetrics(metrics)
        val w = maxOf(metrics.widthPixels, metrics.heightPixels)
        val h = minOf(metrics.widthPixels, metrics.heightPixels)
        return if (w > 0 && h > 0) w to h else 2400 to 1080
    }

    fun getResolutionStatus(): ResolutionStatus {
        val (cw, ch) = getCurrentResolution()
        val m = _manifest.value
        return ResolutionStatus(
            currentWidth = cw,
            currentHeight = ch,
            referenceWidth = m.referenceWidth,
            referenceHeight = m.referenceHeight,
        )
    }

    fun getStoragePath(): String = templatesDir.absolutePath

    private fun writeManifest(manifest: TemplateManifest) {
        val root = JSONObject().apply {
            put("referenceWidth", manifest.referenceWidth)
            put("referenceHeight", manifest.referenceHeight)
            put("version", manifest.version)
            val arr = JSONArray()
            for (spec in manifest.templates) {
                arr.put(
                    JSONObject().apply {
                        put("name", spec.name)
                        put("label", spec.label)
                        put("threshold", spec.threshold.toDouble())
                        put("width", spec.width)
                        put("height", spec.height)
                        put("calibrated", spec.calibrated)
                        put("isOptional", spec.isOptional)
                        if (spec.roi != null) {
                            put(
                                "roi",
                                JSONObject().apply {
                                    put("left", spec.roi.left)
                                    put("top", spec.roi.top)
                                    put("right", spec.roi.right)
                                    put("bottom", spec.roi.bottom)
                                }
                            )
                        } else {
                            put("roi", JSONObject.NULL)
                        }
                    }
                )
            }
            put("templates", arr)
        }
        manifestFile.writeText(root.toString(2))
    }

    private fun parseManifest(raw: String): TemplateManifest {
        val root = JSONObject(raw)
        val refW = root.optInt("referenceWidth", 0)
        val refH = root.optInt("referenceHeight", 0)
        val version = root.optInt("version", 1)
        val arr = root.optJSONArray("templates") ?: JSONArray()
        val list = mutableListOf<TemplateSpec>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val roiObj = obj.optJSONObject("roi")
            val roi = roiObj?.let {
                Rect(it.getInt("left"), it.getInt("top"), it.getInt("right"), it.getInt("bottom"))
            }
            list.add(
                TemplateSpec(
                    name = obj.getString("name"),
                    label = obj.optString("label", obj.getString("name")),
                    threshold = obj.optDouble("threshold", 0.75).toFloat(),
                    width = obj.optInt("width", 0),
                    height = obj.optInt("height", 0),
                    roi = roi,
                    calibrated = obj.optBoolean("calibrated", false),
                    isOptional = obj.optBoolean("isOptional", false),
                )
            )
        }
        return TemplateManifest(refW, refH, version, list)
    }
}
