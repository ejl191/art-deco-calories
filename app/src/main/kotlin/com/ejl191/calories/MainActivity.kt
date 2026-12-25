package com.ejl191.calories

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.ejl191.calories.core.OpenFoodFacts
import com.ejl191.calories.core.Units
import com.ejl191.calories.ui.DecoTheme
import com.ejl191.calories.ui.HomeScreen
import com.ejl191.calories.ui.matchBars
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val model: CaloriesViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by model.settings.collectAsStateWithLifecycle()
            var time by remember { mutableStateOf(LocalTime.now()) }
            LifecycleResumeEffect(Unit) {
                val ticking = lifecycleScope.launch {
                    while (true) {
                        time = LocalTime.now()
                        model.today.value = LocalDate.now()
                        delay(60_000)
                    }
                }
                onPauseOrDispose { ticking.cancel() }
            }
            val palette = settings.look.palette(time)
            LaunchedEffect(palette) { window.matchBars(palette) }
            DecoTheme(palette) {
                var photo by rememberSaveable { mutableStateOf<Uri?>(null) }
                val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken -> photo?.takeIf { taken }?.let(model::readLabel) }
                val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(model::readLabel) }
                var scanProblem by remember { mutableStateOf<String?>(null) }
                val actions = remember {
                    object : Actions by model {
                        override fun takePhoto() {
                            val target = model.newPhoto()
                            photo = target
                            // Throws when the phone has no camera app.
                            runCatching { camera.launch(target) }.onFailure { scanProblem = "No camera app found. Choose a photo instead." }
                        }

                        override fun pickPhoto() = gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

                        override fun scan() {
                            val options = GmsBarcodeScannerOptions.Builder()
                                .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E)
                                .enableAutoZoom().build()
                            GmsBarcodeScanning.getClient(this@MainActivity, options).startScan()
                                .addOnSuccessListener { found -> found.rawValue?.let { model.barcode(if (found.format == Barcode.FORMAT_UPC_E) OpenFoodFacts.expand(it) else it) } }
                                .addOnFailureListener { scanProblem = "The barcode scanner is not ready. Google Play services may still be downloading it. You can type the barcode number into the search box." }
                        }
                    }
                }
                HomeScreen(
                    settings = settings, units = remember(settings.units) { Units(settings.units, Locale.getDefault()) },
                    today = model.today.collectAsStateWithLifecycle().value, hour = time.hour,
                    pages = model.pages.collectAsStateWithLifecycle().value, day = model.day.collectAsStateWithLifecycle().value,
                    trends = model.trends.collectAsStateWithLifecycle().value, weight = model.weight.collectAsStateWithLifecycle().value,
                    finds = model.finds.collectAsStateWithLifecycle().value, online = model.packaged.collectAsStateWithLifecycle().value,
                    label = model.label.collectAsStateWithLifecycle().value,
                    notice = scanProblem?.let { Notice(it) } ?: model.notice.collectAsStateWithLifecycle().value,
                    onNoticeShown = { if (scanProblem != null) scanProblem = null else model.noticeShown(it) },
                    actions = actions,
                )
            }
        }
    }
}
