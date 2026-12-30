package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.content
import kotlinx.coroutines.launch

/** Camera ya gallery ki photo ke baare mein Jarvis se sawal. */
@Composable
fun PhotoAskCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) {
        if (it != null) { photo = it; answer = "" }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        // Badi photo chhoti karke load karo, taaki memory full na ho
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options()
        options.inSampleSize = (maxOf(bounds.outWidth, bounds.outHeight) / 1280).coerceAtLeast(1)
        photo = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        answer = ""
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Photo se poochho", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                try { camera.launch(null) } catch (e: Exception) { answer = "Camera permission Allow karein" }
            }) { Text("Camera") }
            Button(onClick = { gallery.launch("image/*") }) { Text("Photos") }
        }
        photo?.let { picture ->
            Image(picture.asImageBitmap(), "Chuni hui photo", Modifier.fillMaxWidth().height(180.dp))
            OutlinedTextField(question, { question = it }, Modifier.fillMaxWidth(), label = { Text("Sawal") })
            Button(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    answer = try {
                        Firebase.ai.generativeModel("gemini-3.5-flash-lite").generateContent(content {
                            image(picture)
                            text(question.ifBlank { "Is photo mein kya hai?" } + " (Hinglish mein jawab do)")
                        }).text ?: "Is photo par jawab nahi mila"
                    } catch (e: Exception) {
                        "Jawab nahi mil paya: internet check karein ya doosri photo chunein"
                    }
                    busy = false
                }
            }) { Text(if (busy) "Ruko..." else "Poochho") }
        }
        if (answer.isNotBlank()) Text(answer)
    }
}
