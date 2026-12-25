package com.ejl191.calories

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.ejl191.calories.core.Fragment
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.hypot

/** Reads the text in label photos. This runs on the phone, and photos are never uploaded. */
class LabelPhotos(private val context: Context) {
    private val folder = File(context.cacheDir, "labels")

    /** An empty file for the camera app to fill. Earlier photos have served their purpose and go. */
    fun newPhoto(): Uri {
        folder.deleteRecursively()
        folder.mkdirs()
        return FileProvider.getUriForFile(context, "${context.packageName}.photos", File(folder, "label-${System.currentTimeMillis()}.jpg"))
    }

    /** @throws IOException when the picture cannot be opened or read. */
    suspend fun read(photo: Uri): List<Fragment> {
        val image = InputImage.fromFilePath(context, photo) // Turns the picture upright.
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val text = suspendCancellableCoroutine { wait ->
                recognizer.process(image).addOnSuccessListener { wait.resume(it) }
                    .addOnFailureListener { wait.resumeWithException(IOException("Could not read the photo", it)) }
            }
            return text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                val c = line.cornerPoints ?: return@mapNotNull null // Clockwise from top left, following the text.
                Fragment(
                    line.text, (c[0].x + c[3].x) / 2.0, (c[0].y + c[3].y) / 2.0, (c[1].x + c[2].x) / 2.0, (c[1].y + c[2].y) / 2.0,
                    hypot((c[3].x - c[0].x).toDouble(), (c[3].y - c[0].y).toDouble()),
                )
            }
        } finally {
            recognizer.close()
        }
    }
}
