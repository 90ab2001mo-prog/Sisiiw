package com.example.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.ClanPilotApp
import com.example.R
import com.example.model.BotState
import com.example.model.LogLevel
import com.example.model.RequiredTemplates
import com.example.model.TemplateMatch
import com.example.model.TemplateSpec
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.ClashGold
import com.example.ui.theme.CrimsonStop
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.ClanPilotTheme
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CalibrationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        setContent {
            ClanPilotTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    CalibrationScreen(onClose = { finish() })
                }
            }
        }
    }
}

@Composable
private fun CalibrationScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val app = ClanPilotApp.instance
    val scope = rememberCoroutineScope()

    val allOptions = remember {
        RequiredTemplates.defaults + RequiredTemplates.digitNames.mapIndexed { idx, name ->
            TemplateSpec(name = name, label = "رقم OCR ($idx)", threshold = 0.78f, isOptional = true)
        }
    }

    var currentFrame by remember { mutableStateOf<Bitmap?>(app.frameBuffer.snapshot()) }
    var selectedSpec by remember { mutableStateOf(allOptions.first()) }
    var threshold by remember(selectedSpec.name) {
        val existing = app.templateStore.getSpec(selectedSpec.name)
        mutableFloatStateOf(existing?.threshold ?: selectedSpec.threshold)
    }
    var saveWithRoi by remember { mutableStateOf(true) }
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragEnd by remember { mutableStateOf<Offset?>(null) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var testMatch by remember { mutableStateOf<TemplateMatch?>(null) }
    var statusMessage by remember { mutableStateOf("اسحب بإصبعك حول الزر على الصورة لتحديد القالب") }
    var manifestVersion by remember { mutableStateOf(0) }

    val resolutionStatus = remember(manifestVersion, currentFrame) {
        app.templateStore.getResolutionStatus()
    }

    // Zero-permission Photo Picker for loading screenshots without storage permissions
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val decoded = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    }
                }.getOrNull()
                withContext(Dispatchers.Main) {
                    if (decoded != null) {
                        currentFrame = decoded
                        dragStart = null
                        dragEnd = null
                        testMatch = null
                        statusMessage = "تم تحميل لقطة (${decoded.width}x${decoded.height})"
                    } else {
                        statusMessage = "تعذر قراءة الصورة المختارة"
                    }
                }
            }
        }
    }

    fun computeFitRect(frameW: Int, frameH: Int, viewW: Int, viewH: Int): FitTransform {
        if (frameW <= 0 || frameH <= 0 || viewW <= 0 || viewH <= 0) {
            return FitTransform(0f, 0f, 1f, 0f, 0f)
        }
        val scale = min(viewW.toFloat() / frameW.toFloat(), viewH.toFloat() / frameH.toFloat())
        val drawW = frameW * scale
        val drawH = frameH * scale
        val offsetX = (viewW - drawW) / 2f
        val offsetY = (viewH - drawH) / 2f
        return FitTransform(offsetX, offsetY, scale, drawW, drawH)
    }

    fun getSelectionBitmapRect(frame: Bitmap): Rect? {
        val s = dragStart ?: return null
        val e = dragEnd ?: return null
        val fit = computeFitRect(frame.width, frame.height, canvasSize.width, canvasSize.height)
        val x1 = ((min(s.x, e.x) - fit.offsetX) / fit.scale).toInt().coerceIn(0, frame.width - 1)
        val y1 = ((min(s.y, e.y) - fit.offsetY) / fit.scale).toInt().coerceIn(0, frame.height - 1)
        val x2 = ((max(s.x, e.x) - fit.offsetX) / fit.scale).toInt().coerceIn(x1 + 1, frame.width)
        val y2 = ((max(s.y, e.y) - fit.offsetY) / fit.scale).toInt().coerceIn(y1 + 1, frame.height)
        return if (x2 - x1 >= 8 && y2 - y1 >= 8) Rect(x1, y1, x2, y2) else null
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("calibration_back_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "رجوع")
                    }
                    Text(
                        text = stringResource(R.string.calibration_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(
                        onClick = {
                            val snap = app.frameBuffer.snapshot()
                            if (snap != null) {
                                currentFrame = snap
                                testMatch = null
                                statusMessage = "تم تحديث اللقطة الحية (${snap.width}x${snap.height})"
                            } else {
                                statusMessage = "لا توجد لقطة حية — امنح تصوير الشاشة أو استورد صورة"
                            }
                        },
                        modifier = Modifier.height(48.dp).testTag("refresh_frame_button"),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "تحديث", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.btn_refresh_frame))
                    }
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.height(48.dp).testTag("import_screenshot_button"),
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = "استيراد صورة", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("استيراد لقطة")
                    }
                }
            }

            if (resolutionStatus.isMismatch) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, CrimsonStop.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth().testTag("calibration_resolution_warning"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = AmberWarn, modifier = Modifier.size(18.dp))
                        Text(
                            text = stringResource(
                                R.string.resolution_warning,
                                resolutionStatus.currentWidth,
                                resolutionStatus.currentHeight,
                                resolutionStatus.referenceWidth,
                                resolutionStatus.referenceHeight,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }

            // Main landscape split: Interactive Crop Canvas + Template Control Sidebar
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // Canvas area
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(8.dp)
                        .background(Color.Black, RoundedCornerShape(12.dp))
                        .onSizeChanged { canvasSize = it }
                        .pointerInput(currentFrame) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    dragStart = start
                                    dragEnd = start
                                    testMatch = null
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    dragEnd = change.position
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val frame = currentFrame
                    if (frame == null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(24.dp),
                        ) {
                            Icon(
                                Icons.Rounded.PhotoLibrary,
                                contentDescription = null,
                                tint = ClashGold,
                                modifier = Modifier.size(36.dp),
                            )
                            Text(
                                "لا توجد لقطة شاشة حية الآن",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                "فعّل تصوير الشاشة من الشاشة الرئيسية ثم اضغط \"تحديث اللقطة\" أو اضغط \"استيراد لقطة\" لاختيار صورة من اللعبة.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        val imageBitmap = remember(frame) { frame.asImageBitmap() }
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val fit = computeFitRect(frame.width, frame.height, size.width.toInt(), size.height.toInt())
                            drawImage(
                                image = imageBitmap,
                                dstOffset = IntOffset(fit.offsetX.toInt(), fit.offsetY.toInt()),
                                dstSize = IntSize(fit.drawW.toInt(), fit.drawH.toInt()),
                            )

                            // Draw saved crop rectangle
                            val s = dragStart
                            val e = dragEnd
                            if (s != null && e != null) {
                                val topLeft = Offset(min(s.x, e.x), min(s.y, e.y))
                                val boxSize = Size(kotlin.math.abs(e.x - s.x), kotlin.math.abs(e.y - s.y))
                                drawRect(
                                    color = ClashGold.copy(alpha = 0.2f),
                                    topLeft = topLeft,
                                    size = boxSize,
                                )
                                drawRect(
                                    color = ClashGold,
                                    topLeft = topLeft,
                                    size = boxSize,
                                    style = Stroke(width = 3f),
                                )
                            }

                            // Draw test match result box
                            val match = testMatch
                            if (match != null) {
                                val left = fit.offsetX + match.bounds.left * fit.scale
                                val top = fit.offsetY + match.bounds.top * fit.scale
                                val w = match.bounds.width() * fit.scale
                                val h = match.bounds.height() * fit.scale
                                drawRect(
                                    color = EmeraldLive,
                                    topLeft = Offset(left, top),
                                    size = Size(w, h),
                                    style = Stroke(width = 4f),
                                )
                            }
                        }
                    }

                    // Bottom status overlay
                    Surface(
                        color = Color.Black.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(8.dp),
                    ) {
                        Text(
                            text = statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }

                // Right control sidebar
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .width(275.dp)
                        .fillMaxHeight(),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("اختر القالب", style = MaterialTheme.typography.titleMedium)

                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(allOptions, key = { it.name }) { opt ->
                                val isSelected = selectedSpec.name == opt.name
                                val isSaved = remember(manifestVersion, opt.name) {
                                    app.templateStore.getSpec(opt.name)?.calibrated == true
                                }
                                Surface(
                                    onClick = {
                                        selectedSpec = opt
                                        testMatch = null
                                        statusMessage = "القالب النشط: ${opt.label}"
                                    },
                                    color = if (isSelected) ClashGold.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) ClashGold else MaterialTheme.colorScheme.outline,
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("select_template_${opt.name}"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = opt.label,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isSelected) ClashGold else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (isSaved) {
                                            Icon(
                                                Icons.Rounded.CheckCircle,
                                                contentDescription = "محفوظ",
                                                tint = EmeraldLive,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("عتبة المطابقة", style = MaterialTheme.typography.bodySmall)
                                Text("${(threshold * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = ClashGold)
                            }
                            Slider(
                                value = threshold,
                                onValueChange = { threshold = it },
                                valueRange = 0.50f..0.95f,
                                colors = SliderDefaults.colors(thumbColor = ClashGold, activeTrackColor = ClashGold),
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = saveWithRoi, onCheckedChange = { saveWithRoi = it })
                            Text("حفظ منطقة بحث (ROI)", style = MaterialTheme.typography.bodySmall)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val frame = currentFrame
                                    if (frame == null) {
                                        statusMessage = "حمّل لقطة شاشة أولاً"
                                        return@OutlinedButton
                                    }
                                    scope.launch(Dispatchers.Default) {
                                        val match = app.visionEngine.findTemplate(
                                            frame = frame,
                                            name = selectedSpec.name,
                                            threshold = threshold,
                                        )
                                        withContext(Dispatchers.Main) {
                                            testMatch = match
                                            statusMessage = if (match != null) {
                                                "تمت المطابقة بنسبة ${(match.confidence * 100).toInt()}% عند (${match.center.x}, ${match.center.y})"
                                            } else {
                                                "لم يُعثر على القالب أعلى من ${(threshold * 100).toInt()}%"
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f).height(48.dp).testTag("test_match_button"),
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("اختبار")
                            }

                            Button(
                                onClick = {
                                    val frame = currentFrame
                                    if (frame == null) {
                                        statusMessage = "لا توجد لقطة للقص منها"
                                        return@Button
                                    }
                                    val cropRect = getSelectionBitmapRect(frame)
                                    if (cropRect == null) {
                                        statusMessage = "اسحب مستطيلاً أكبر حول العنصر أولاً"
                                        return@Button
                                    }
                                    val crop = Bitmap.createBitmap(
                                        frame,
                                        cropRect.left,
                                        cropRect.top,
                                        cropRect.width(),
                                        cropRect.height(),
                                    )
                                    val pad = 80
                                    val roi = if (saveWithRoi) {
                                        Rect(
                                            (cropRect.left - pad).coerceAtLeast(0),
                                            (cropRect.top - pad).coerceAtLeast(0),
                                            (cropRect.right + pad).coerceAtMost(frame.width),
                                            (cropRect.bottom + pad).coerceAtMost(frame.height),
                                        )
                                    } else null

                                    app.templateStore.saveTemplate(
                                        name = selectedSpec.name,
                                        label = selectedSpec.label,
                                        crop = crop,
                                        roi = roi,
                                        threshold = threshold,
                                        screenWidth = max(frame.width, frame.height),
                                        screenHeight = min(frame.width, frame.height),
                                        isOptional = selectedSpec.isOptional,
                                    )
                                    app.logger.log(
                                        BotState.IDLE,
                                        "تم حفظ قالب ${selectedSpec.name}.png (${crop.width}×${crop.height})",
                                        LogLevel.SUCCESS,
                                    )
                                    manifestVersion++
                                    statusMessage = "تم حفظ ${selectedSpec.name}.png (${crop.width}×${crop.height})"
                                    Toast.makeText(context, "تم حفظ القالب بنجاح", Toast.LENGTH_SHORT).show()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ClashGold,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("save_template_button"),
                            ) {
                                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("حفظ")
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class FitTransform(
    val offsetX: Float,
    val offsetY: Float,
    val scale: Float,
    val drawW: Float,
    val drawH: Float,
)
