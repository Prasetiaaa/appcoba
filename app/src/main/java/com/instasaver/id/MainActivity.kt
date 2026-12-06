package com.instasaver.id

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BgDark = Color(0xFF0F172A)
private val CardDark = Color(0xFF1E293B)
private val InputDark = Color(0xFF0B1120)
private val BorderDark = Color(0xFF334155)
private val AccentRose = Color(0xFFE1306C)
private val TextPrimary = Color(0xFFF8FAFC)
private val TextMuted = Color(0xFF94A3B8)
private val SuccessGreen = Color(0xFF22C55E)
private val ErrorRed = Color(0xFFEF4444)
private val WarningAmber = Color(0xFFF59E0B)

enum class QualityOption(val label: String) {
    BEST_MP4("MP4 Terbaik"),
    STANDARD_720P("MP4 720p"),
    AUDIO_MP3("Audio MP3")
}

data class DownloadRecord(
    val title: String,
    val time: String,
    val success: Boolean,
    val detail: String
)

private val ALLOWED_HOSTS = setOf(
    "instagram.com",
    "www.instagram.com",
    "m.instagram.com",
    "instagr.am",
    "www.instagr.am"
)

private fun isValidInstagramUrl(raw: String): Boolean {
    return try {
        val uri = Uri.parse(raw.trim())
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        val host = uri.host?.lowercase(Locale.ROOT)
        val path = uri.path?.trim('/') ?: ""
        (scheme == "http" || scheme == "https") && host in ALLOWED_HOSTS && path.isNotEmpty()
    } catch (_: Exception) {
        false
    }
}

private fun extractFirstUrl(text: String): String {
    val regex = Regex("https?://\\S+")
    return regex.find(text)?.value?.trim() ?: text.trim()
}

class MainActivity : ComponentActivity() {

    private var sharedUrlState = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = AccentRose,
                    background = BgDark,
                    surface = CardDark,
                    onPrimary = TextPrimary,
                    onBackground = TextPrimary,
                    onSurface = TextPrimary
                )
            ) {
                InstaSaverScreen(
                    initialSharedUrl = sharedUrlState.value,
                    onConsumedSharedUrl = { sharedUrlState.value = "" }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            val extracted = extractFirstUrl(sharedText)
            if (extracted.isNotBlank()) {
                sharedUrlState.value = extracted
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstaSaverScreen(
    initialSharedUrl: String,
    onConsumedSharedUrl: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val engineState by InstaSaverApplication.engineState.collectAsState()

    var urlText by remember { mutableStateOf("") }
    var selectedQuality by remember { mutableStateOf(QualityOption.BEST_MP4) }
    var isDownloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var statusText by remember {
        mutableStateOf("Siap — tempel tautan Reels atau video Instagram publik.")
    }
    var statusColor by remember { mutableStateOf(TextMuted) }
    val history = remember { mutableStateListOf<DownloadRecord>() }

    // Jika menerima tautan dari tombol "Bagikan" Instagram
    LaunchedEffect(initialSharedUrl) {
        if (initialSharedUrl.isNotBlank()) {
            urlText = initialSharedUrl
            statusText = "Tautan diterima dari Instagram. Ketuk Unduh Video."
            statusColor = TextPrimary
            onConsumedSharedUrl()
        }
    }

    // Izin penyimpanan untuk Android 9 (API 28) ke bawah
    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            statusText = "Izin penyimpanan diperlukan untuk menyimpan video di perangkat ini."
            statusColor = WarningAmber
        }
    }

    fun startDownload() {
        if (isDownloading) return

        when (val state = engineState) {
            is InstaSaverApplication.EngineState.Loading -> {
                statusText = "Menyiapkan komponen pengunduh, tunggu sebentar…"
                statusColor = WarningAmber
                return
            }
            is InstaSaverApplication.EngineState.Error -> {
                statusText = "Komponen gagal dimuat: ${state.message}"
                statusColor = ErrorRed
                return
            }
            is InstaSaverApplication.EngineState.Ready -> Unit
        }

        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            val hasPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasPerm) {
                storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                return
            }
        }

        val cleanUrl = extractFirstUrl(urlText)
        if (cleanUrl.isBlank()) {
            statusText = "Tempel tautan video atau Reels Instagram terlebih dahulu."
            statusColor = WarningAmber
            return
        }
        if (!isValidInstagramUrl(cleanUrl)) {
            statusText = "Tautan tidak valid. Pastikan tautan berasal dari instagram.com."
            statusColor = ErrorRed
            return
        }

        isDownloading = true
        progress = 0f
        statusText = "Mengambil informasi video dari Instagram…"
        statusColor = TextPrimary

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val baseDir = if (selectedQuality == QualityOption.AUDIO_MP3) {
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
                    } else {
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
                    }
                    val targetDir = File(baseDir, "InstaSaver").apply { mkdirs() }

                    val request = YoutubeDLRequest(cleanUrl).apply {
                        addOption("-o", "${targetDir.absolutePath}/%(uploader|instagram)s_%(id)s.%(ext)s")
                        addOption("--no-playlist")
                        when (selectedQuality) {
                            QualityOption.BEST_MP4 -> {
                                addOption(
                                    "-f",
                                    "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best"
                                )
                                addOption("--merge-output-format", "mp4")
                            }
                            QualityOption.STANDARD_720P -> {
                                addOption(
                                    "-f",
                                    "bestvideo[height<=720][ext=mp4]+bestaudio[ext=m4a]/best[height<=720][ext=mp4]/best[height<=720]"
                                )
                                addOption("--merge-output-format", "mp4")
                            }
                            QualityOption.AUDIO_MP3 -> {
                                addOption("-x")
                                addOption("--audio-format", "mp3")
                                addOption("--audio-quality", "192K")
                            }
                        }
                    }

                    val response = YoutubeDL.getInstance().execute(request) { pct, eta, _ ->
                        scope.launch(Dispatchers.Main) {
                            if (pct >= 0f) {
                                progress = (pct / 100f).coerceIn(0f, 1f)
                                val etaText = if (eta > 0) " • Sisa ${eta}d" else ""
                                statusText = "Mengunduh… ${pct.toInt()}%$etaText"
                            }
                        }
                    }

                    // Pindai folder agar file baru langsung muncul di Galeri / Pemutar Musik
                    targetDir.listFiles()
                        ?.maxByOrNull { it.lastModified() }
                        ?.let { latestFile ->
                            MediaScannerConnection.scanFile(
                                context,
                                arrayOf(latestFile.absolutePath),
                                null,
                                null
                            )
                            latestFile.name
                        } ?: response.out.lineSequence().lastOrNull().orEmpty()
                }
            }

            val timeNow = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            isDownloading = false

            result.onSuccess { savedName ->
                progress = 1f
                val folderLabel = if (selectedQuality == QualityOption.AUDIO_MP3) {
                    "Music/InstaSaver"
                } else {
                    "Movies/InstaSaver"
                }
                val displayName = savedName.ifBlank { "Video Instagram" }
                statusText = "Berhasil disimpan di $folderLabel/$displayName"
                statusColor = SuccessGreen
                history.add(
                    0,
                    DownloadRecord(
                        title = displayName,
                        time = timeNow,
                        success = true,
                        detail = "Tersimpan di $folderLabel"
                    )
                )
            }.onFailure { err ->
                progress = 0f
                val rawMsg = err.localizedMessage.orEmpty()
                val friendly = if (
                    rawMsg.contains("login", ignoreCase = true) ||
                    rawMsg.contains("private", ignoreCase = true) ||
                    rawMsg.contains("cookies", ignoreCase = true)
                ) {
                    "Gagal: postingan ini kemungkinan bersifat privat atau memerlukan login Instagram."
                } else {
                    "Gagal mengunduh: ${rawMsg.lineSequence().firstOrNull() ?: "Kesalahan tidak diketahui"}"
                }
                statusText = friendly
                statusColor = ErrorRed
                history.add(
                    0,
                    DownloadRecord(
                        title = cleanUrl.take(42),
                        time = timeNow,
                        success = false,
                        detail = friendly
                    )
                )
            }
        }
    }

    Scaffold(
        containerColor = BgDark
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "InstaSaver",
                        color = TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Unduh Reels & video Instagram publik",
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                }

                val badgeLabel = when (engineState) {
                    is InstaSaverApplication.EngineState.Loading -> "Memuat…"
                    is InstaSaverApplication.EngineState.Ready -> "Siap"
                    is InstaSaverApplication.EngineState.Error -> "Galat"
                }
                Surface(
                    color = CardDark,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.border(1.dp, BorderDark, RoundedCornerShape(20.dp))
                ) {
                    Text(
                        text = badgeLabel,
                        color = if (engineState is InstaSaverApplication.EngineState.Ready) SuccessGreen else TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Kartu Input URL
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(CardDark)
                    .border(1.dp, BorderDark, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Tautan Video Instagram",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )

                OutlinedTextField(
                    value = urlText,
                    onValueChange = { urlText = it },
                    placeholder = {
                        Text(
                            "https://www.instagram.com/reel/...",
                            color = TextMuted,
                            fontSize = 13.sp
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = InputDark,
                        unfocusedContainerColor = InputDark,
                        focusedBorderColor = AccentRose,
                        unfocusedBorderColor = BorderDark,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = AccentRose
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val clipText = clipboard.getText()?.text.orEmpty()
                            if (clipText.isNotBlank()) {
                                urlText = extractFirstUrl(clipText)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Tempel", fontSize = 13.sp)
                    }

                    OutlinedButton(
                        onClick = { urlText = "" },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextMuted)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Hapus", fontSize = 13.sp)
                    }
                }
            }

            // Kartu Pilihan Kualitas & Tombol Unduh
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(CardDark)
                    .border(1.dp, BorderDark, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Format & Kualitas",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QualityOption.entries.forEach { option ->
                        val selected = selectedQuality == option
                        FilterChip(
                            selected = selected,
                            onClick = { selectedQuality = option },
                            label = {
                                Text(
                                    text = option.label,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentRose,
                                selectedLabelColor = TextPrimary,
                                containerColor = InputDark,
                                labelColor = TextMuted
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { startDownload() },
                        enabled = !isDownloading,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentRose,
                            contentColor = TextPrimary,
                            disabledContainerColor = BorderDark
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        if (isDownloading) {
                            CircularProgressIndicator(
                                color = TextPrimary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Mengunduh…", fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Unduh Video", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    FilledTonalIconButton(
                        onClick = {
                            val galleryIntent = Intent(Intent.ACTION_VIEW).apply {
                                type = "video/*"
                            }
                            runCatching { context.startActivity(galleryIntent) }
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = BorderDark,
                            contentColor = TextPrimary
                        ),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = "Buka Galeri"
                        )
                    }
                }
            }

            // Kartu Progress & Status
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(CardDark)
                    .border(1.dp, BorderDark, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = statusText,
                    color = statusColor,
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (isDownloading && progress <= 0f) {
                    LinearProgressIndicator(
                        color = AccentRose,
                        trackColor = InputDark,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { progress },
                        color = if (progress >= 1f) SuccessGreen else AccentRose,
                        trackColor = InputDark,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }
            }

            // Riwayat Unduhan
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(CardDark)
                    .border(1.dp, BorderDark, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Riwayat Unduhan",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )

                if (history.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Belum ada unduhan di sesi ini.",
                            color = TextMuted,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(history) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(InputDark)
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (item.success) {
                                        Icons.Rounded.CheckCircle
                                    } else {
                                        Icons.Rounded.ErrorOutline
                                    },
                                    contentDescription = null,
                                    tint = if (item.success) SuccessGreen else ErrorRed,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.time} • ${item.detail}",
                                        color = TextMuted,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Catatan Kaki
            Text(
                text = "Hanya untuk video Instagram publik. Hormati hak cipta kreator dan Ketentuan Layanan Instagram.",
                color = TextMuted,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
    }
}
