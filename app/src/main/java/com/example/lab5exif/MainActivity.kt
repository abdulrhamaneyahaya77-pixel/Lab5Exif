package com.example.lab5exif

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Size
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ЛР5 : éditeur de balises Exif.
// Tout est dans ce fichier pour que ce soit simple à lire.

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    App()
                }
            }
        }
    }
}

// Une photo trouvée dans la MediaStore
data class Photo(val uri: Uri, val name: String)

// Les 5 balises que l'on doit pouvoir modifier
data class Tags(
    val date: String = "",
    val latitude: String = "",
    val longitude: String = "",
    val make: String = "",
    val model: String = "",
)

// Écran principal : on choisit quel écran afficher

@Composable
fun App() {
    val context = LocalContext.current

    var hasPermission by remember { mutableStateOf(canReadImages(context)) }
    var photos by remember { mutableStateOf(listOf<Photo>()) }
    var selectedPhoto by remember { mutableStateOf<Photo?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    // on augmente ce nombre après un enregistrement pour relire le fichier
    var reloadCount by remember { mutableIntStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasPermission = canReadImages(context)
    }

    // quand on a la permission, on charge la liste des photos
    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            photos = withContext(Dispatchers.IO) { loadPhotos(context) }
        }
    }

    // le bouton "retour" du téléphone
    BackHandler(enabled = selectedPhoto != null) {
        if (editorOpen) editorOpen = false else selectedPhoto = null
    }

    val photo = selectedPhoto
    if (!hasPermission) {
        PermissionScreen(onAsk = { permissionLauncher.launch(permissionsToAsk()) })
    } else if (photo == null) {
        PhotoListScreen(photos = photos, onClick = { selectedPhoto = it })
    } else if (editorOpen) {
        EditorScreen(
            photo = photo,
            onSaved = {
                // 1) l'éditeur se ferme  2) on revient à l'écran de la photo  3) on relit le fichier
                editorOpen = false
                reloadCount++
            },
            onCancel = { editorOpen = false },
        )
    } else {
        ViewerScreen(
            photo = photo,
            reloadCount = reloadCount,
            onEdit = { editorOpen = true },
            onBack = { selectedPhoto = null },
        )
    }
}

// Écran 1 : demander la permission


@Composable
fun PermissionScreen(onAsk: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("L'application a besoin d'accéder à vos photos.")
        Spacer(Modifier.height(16.dp))
        Button(onClick = onAsk) { Text("Autoriser") }
    }
}

// Écran 2 : liste des photos de la MediaStore

@Composable
fun PhotoListScreen(photos: List<Photo>, onClick: (Photo) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Choisissez une photo", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        if (photos.isEmpty()) {
            Text("Aucune photo JPEG trouvée.")
        }
        LazyColumn {
            items(photos) { photo ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onClick(photo) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Thumbnail(photo.uri)
                    Spacer(Modifier.width(12.dp))
                    Text(photo.name)
                }
            }
        }
    }
}

@Composable
fun Thumbnail(uri: Uri) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, uri) {
        value = withContext(Dispatchers.IO) {
            try {
                context.contentResolver.loadThumbnail(uri, Size(150, 150), null)
            } catch (e: Exception) {
                null
            }
        }
    }
    val b = bitmap
    if (b != null) {
        Image(
            bitmap = b.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(64.dp),
        )
    } else {
        Spacer(Modifier.size(64.dp))
    }
}

// Écran 3 : la photo + ses métadonnées Exif

@Composable
fun ViewerScreen(photo: Photo, reloadCount: Int, onEdit: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current

    // reloadCount change après un enregistrement -> on relit l'image et les balises
    val bitmap by produceState<Bitmap?>(initialValue = null, photo.uri, reloadCount) {
        value = withContext(Dispatchers.IO) { loadBitmap(context, photo.uri) }
    }
    val exifLines by produceState(initialValue = listOf<String>(), photo.uri, reloadCount) {
        value = withContext(Dispatchers.IO) { readAllExif(context, photo.uri) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text(photo.name, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))

        val b = bitmap
        if (b != null) {
            Image(
                bitmap = b.asImageBitmap(),
                contentDescription = photo.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().height(300.dp),
            )
        }

        Spacer(Modifier.height(12.dp))
        Text("Métadonnées Exif", style = MaterialTheme.typography.titleMedium)
        for (line in exifLines) {
            Text(line)
        }

        Spacer(Modifier.height(16.dp))
        Button(onClick = onEdit, modifier = Modifier.fillMaxWidth()) {
            Text("Modifier les balises")
        }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
            Text("Choisir une autre photo")
        }
    }
}

// Écran 4 : l'éditeur de balises

@Composable
fun EditorScreen(photo: Photo, onSaved: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var date by remember { mutableStateOf("") }
    var latitude by remember { mutableStateOf("") }
    var longitude by remember { mutableStateOf("") }
    var make by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }

    // on remplit les champs avec les valeurs actuelles du fichier
    LaunchedEffect(photo.uri) {
        val tags = withContext(Dispatchers.IO) { readTags(context, photo.uri) }
        date = tags.date
        latitude = tags.latitude
        longitude = tags.longitude
        make = tags.make
        model = tags.model
    }

    // Écriture du fichier (appelée après l'accord de l'utilisateur)
    fun saveNow() {
        val tags = Tags(date.trim(), latitude.trim(), longitude.trim(), make.trim(), model.trim())
        scope.launch {
            val ok = withContext(Dispatchers.IO) { writeTags(context, photo.uri, tags) }
            if (ok) {
                Toast.makeText(context, "Balises enregistrées", Toast.LENGTH_SHORT).show()
                onSaved()
            } else {
                Toast.makeText(context, "Erreur : impossible d'écrire le fichier", Toast.LENGTH_LONG).show()
            }
        }
    }

    // La photo n'appartient pas à notre application :
    // Android demande à l'utilisateur l'autorisation de la modifier.
    val writeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            saveNow()
        } else {
            Toast.makeText(context, "Modification refusée", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Éditeur de balises", style = MaterialTheme.typography.titleLarge)

        OutlinedTextField(
            value = date,
            onValueChange = { date = it },
            label = { Text("Date de création (AAAA:MM:JJ HH:MM:SS)") },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = latitude,
            onValueChange = { latitude = it },
            label = { Text("Latitude (ex : 48.8566)") },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = longitude,
            onValueChange = { longitude = it },
            label = { Text("Longitude (ex : 2.3522)") },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = make,
            onValueChange = { make = it },
            label = { Text("Fabricant de l'appareil") },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = model,
            onValueChange = { model = it },
            label = { Text("Modèle de l'appareil") },
            modifier = Modifier.fillMaxWidth(),
        )

        Button(
            onClick = {
                val error = checkTags(date.trim(), latitude.trim(), longitude.trim())
                if (error != null) {
                    Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                } else {
                    // on demande le droit d'écrire dans ce fichier de la MediaStore
                    val pendingIntent = MediaStore.createWriteRequest(context.contentResolver, listOf(photo.uri))
                    writeLauncher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Enregistrer")
        }
        OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
            Text("Annuler")
        }
    }
}

// Fonctions utiles (permissions, MediaStore, Exif)

fun permissionsToAsk(): Array<String> {
    return if (Build.VERSION.SDK_INT >= 34) {
        arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            Manifest.permission.ACCESS_MEDIA_LOCATION,
        )
    } else if (Build.VERSION.SDK_INT >= 33) {
        arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.ACCESS_MEDIA_LOCATION)
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.ACCESS_MEDIA_LOCATION)
    }
}

fun isGranted(context: Context, permission: String): Boolean {
    return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

fun canReadImages(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= 34 && isGranted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)) {
        return true // l'utilisateur a choisi "Sélectionner des photos"
    }
    return if (Build.VERSION.SDK_INT >= 33) {
        isGranted(context, Manifest.permission.READ_MEDIA_IMAGES)
    } else {
        isGranted(context, Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}

// Liste des photos JPEG de la MediaStore (les plus récentes d'abord).
// On garde seulement le JPEG car ExifInterface sait bien y écrire.
fun loadPhotos(context: Context): List<Photo> {
    val result = mutableListOf<Photo>()
    val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME)
    val selection = MediaStore.Images.Media.MIME_TYPE + " = ?"
    val selectionArgs = arrayOf("image/jpeg")
    val sortOrder = MediaStore.Images.Media.DATE_ADDED + " DESC"

    val cursor = context.contentResolver.query(collection, projection, selection, selectionArgs, sortOrder)
    cursor?.use {
        val idColumn = it.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
        val nameColumn = it.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
        while (it.moveToNext()) {
            val id = it.getLong(idColumn)
            val name = it.getString(nameColumn) ?: "photo"
            result.add(Photo(ContentUris.withAppendedId(collection, id), name))
        }
    }
    return result
}

// Charge l'image en plus petit (1/4) pour ne pas remplir la mémoire
fun loadBitmap(context: Context, uri: Uri): Bitmap? {
    return try {
        val options = BitmapFactory.Options()
        options.inSampleSize = 4
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    } catch (e: Exception) {
        null
    }
}

// Sans ACCESS_MEDIA_LOCATION, Android cache le GPS de la photo.
// Avec la permission, on demande le fichier original pour lire la vraie position.
@RequiresApi(Build.VERSION_CODES.Q)
fun uriForReading(context: Context, uri: Uri): Uri {
    return if (isGranted(context, Manifest.permission.ACCESS_MEDIA_LOCATION)) {
        MediaStore.setRequireOriginal(uri)
    } else {
        uri
    }
}

fun openExif(context: Context, uri: Uri): ExifInterface? {
    return try {
        context.contentResolver.openInputStream(uriForReading(context, uri))?.use { ExifInterface(it) }
    } catch (e: Exception) {
        null
    }
}

// Les 5 balises modifiables
fun readTags(context: Context, uri: Uri): Tags {
    val exif = openExif(context, uri) ?: return Tags()
    val latLong = exif.latLong // null si la photo n'a pas de GPS
    return Tags(
        date = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
            ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
            ?: "",
        latitude = latLong?.get(0)?.toString() ?: "",
        longitude = latLong?.get(1)?.toString() ?: "",
        make = exif.getAttribute(ExifInterface.TAG_MAKE) ?: "",
        model = exif.getAttribute(ExifInterface.TAG_MODEL) ?: "",
    )
}

// Toutes les lignes affichées sur l'écran de la photo
fun readAllExif(context: Context, uri: Uri): List<String> {
    val exif = openExif(context, uri) ?: return listOf("Impossible de lire les métadonnées")
    val tags = readTags(context, uri)

    fun show(value: String?): String = if (value.isNullOrEmpty()) "—" else value

    return listOf(
        "Date de création : " + show(tags.date),
        "Latitude : " + show(tags.latitude),
        "Longitude : " + show(tags.longitude),
        "Fabricant : " + show(tags.make),
        "Modèle : " + show(tags.model),
        "Largeur : " + show(exif.getAttribute(ExifInterface.TAG_IMAGE_WIDTH)),
        "Hauteur : " + show(exif.getAttribute(ExifInterface.TAG_IMAGE_LENGTH)),
        "Orientation : " + show(exif.getAttribute(ExifInterface.TAG_ORIENTATION)),
        "ISO : " + show(exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)),
        "Flash : " + show(exif.getAttribute(ExifInterface.TAG_FLASH)),
    )
}

// Vérification simple des valeurs saisies. Retourne un message d'erreur ou null.
fun checkTags(date: String, latitude: String, longitude: String): String? {
    if (date.isNotEmpty() && !Regex("\\d{4}:\\d{2}:\\d{2} \\d{2}:\\d{2}:\\d{2}").matches(date)) {
        return "La date doit avoir le format AAAA:MM:JJ HH:MM:SS"
    }
    if (latitude.isEmpty() != longitude.isEmpty()) {
        return "Remplissez la latitude ET la longitude (ou aucune des deux)"
    }
    if (latitude.isNotEmpty()) {
        val lat = latitude.toDoubleOrNull()
        val lon = longitude.toDoubleOrNull()
        if (lat == null || lat < -90 || lat > 90) return "Latitude entre -90 et 90"
        if (lon == null || lon < -180 || lon > 180) return "Longitude entre -180 et 180"
    }
    return null
}

// Écrit les balises dans le fichier. Retourne true si tout s'est bien passé.
fun writeTags(context: Context, uri: Uri, tags: Tags): Boolean {
    return try {
        // "rw" = lecture + écriture ; possible grâce à createWriteRequest
        context.contentResolver.openFileDescriptor(uri, "rw")?.use { pfd ->
            val exif = ExifInterface(pfd.fileDescriptor)

            // un champ vide supprime la balise (setAttribute avec null)
            val date = tags.date.ifEmpty { null }
            exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, date)
            exif.setAttribute(ExifInterface.TAG_DATETIME, date)

            if (tags.latitude.isNotEmpty()) {
                exif.setLatLong(tags.latitude.toDouble(), tags.longitude.toDouble())
            } else {
                exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, null)
                exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, null)
                exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, null)
                exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, null)
            }

            exif.setAttribute(ExifInterface.TAG_MAKE, tags.make.ifEmpty { null })
            exif.setAttribute(ExifInterface.TAG_MODEL, tags.model.ifEmpty { null })

            exif.saveAttributes() // enregistre dans le fichier
            true
        } ?: false
    } catch (e: Exception) {
        e.printStackTrace()
        false
    }
}