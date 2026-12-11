package com.myphone.dialer.ui.components

import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.BuildConfig
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.domain.feedback.AttachedIssueScreenshot
import com.myphone.dialer.domain.feedback.GitHubIssueHelper
import com.myphone.dialer.domain.feedback.GitHubIssueType
import com.myphone.dialer.domain.feedback.NormalizedRedactionRect
import com.myphone.dialer.domain.telecom.WorkspaceActionsHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import com.myphone.dialer.system.runCatchingLogged

/**
 * 100% offline GitHub Issues composer (zero `INTERNET` permission): lets the user compose a bug
 * report or feature request, optionally pick existing screenshots, redact sensitive info with a
 * built-in finger-drag blackout brush, and launch the pre-filled GitHub `issues/new` form in the
 * browser against [BuildConfig.GITHUB_REPO_URL].
 */
@Composable
fun ReportGitHubIssueDialog(
    isDefaultDialer: Boolean,
    isCallScreeningHeld: Boolean,
    onDismiss: () -> Unit,
    voiceDictationLanguageTag: String = AppSettings.DEFAULT_VOICE_DICTATION_LANGUAGE,
    repoUrl: String = BuildConfig.GITHUB_REPO_URL,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var issueType by remember { mutableStateOf(GitHubIssueType.BUG) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var includeDiagnostics by remember { mutableStateOf(true) }
    val screenshots = remember { mutableStateListOf<AttachedIssueScreenshot>() }
    var redactingTarget by remember { mutableStateOf<AttachedIssueScreenshot?>(null) }

    val repoShortName = remember(repoUrl) {
        GitHubIssueHelper.normalizeRepoBaseUrl(repoUrl)
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(
            maxItems = GitHubIssueHelper.MAX_ATTACHED_SCREENSHOTS,
        ),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val existingSources = screenshots.map { it.sourceUri }.toSet()
        val remaining = (GitHubIssueHelper.MAX_ATTACHED_SCREENSHOTS - screenshots.size).coerceAtLeast(0)
        uris.filter { it !in existingSources }
            .take(remaining)
            .forEach { uri ->
                screenshots.add(
                    AttachedIssueScreenshot(
                        id = UUID.randomUUID().toString(),
                        sourceUri = uri,
                        displayUri = uri,
                    ),
                )
            }
    }

    val fallbackDocPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val existingSources = screenshots.map { it.sourceUri }.toSet()
        val remaining = (GitHubIssueHelper.MAX_ATTACHED_SCREENSHOTS - screenshots.size).coerceAtLeast(0)
        uris.filter { it !in existingSources }
            .take(remaining)
            .forEach { uri ->
                screenshots.add(
                    AttachedIssueScreenshot(
                        id = UUID.randomUUID().toString(),
                        sourceUri = uri,
                        displayUri = uri,
                    ),
                )
            }
    }

    val dictateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val spoken = WorkspaceActionsHelper.extractDictatedText(result.data)
        if (!spoken.isNullOrBlank()) {
            description = WorkspaceActionsHelper.appendDictatedNote(description, spoken)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        icon = {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.BugReport,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp),
                )
            }
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Report an issue")
                Text(
                    text = repoShortName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Issue Type selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GitHubIssueType.entries.forEach { type ->
                        FilterChip(
                            selected = issueType == type,
                            onClick = { issueType = type },
                            label = {
                                Text(
                                    text = type.displayLabel,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    softWrap = false,
                                )
                            },
                            modifier = Modifier.testTag("issue_type_${type.githubLabel}"),
                        )
                    }
                }

                // Title
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(140) },
                    label = { Text("Issue title") },
                    placeholder = { Text(issueType.titlePlaceholder) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("issue_title_input"),
                )

                // Description + Dictate button
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Details / steps to reproduce") },
                    placeholder = { Text("What happened, and what did you expect?") },
                    minLines = 3,
                    maxLines = 5,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("issue_description_input"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    OutlinedButton(
                        onClick = {
                            runCatchingLogged {
                                dictateLauncher.launch(
                                    WorkspaceActionsHelper.buildDictateNoteIntent(
                                        prompt = "Describe the issue",
                                        languageTag = voiceDictationLanguageTag,
                                    ),
                                )
                            }.onFailure {
                                Toast.makeText(
                                    context,
                                    "Voice typing unavailable on this device",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("issue_dictate_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Dictate", maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false)
                    }
                }

                // Privacy reminder banner for screenshots
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("issue_privacy_reminder"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PrivacyTip,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Always redact phone numbers, names, or personal details on screenshots before uploading to a public GitHub issue. Tap Redact on any photo below to black them out offline.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }

                // Optional screenshot picker button
                FilledTonalButton(
                    onClick = {
                        if (screenshots.size >= GitHubIssueHelper.MAX_ATTACHED_SCREENSHOTS) {
                            Toast.makeText(
                                context,
                                "Up to ${GitHubIssueHelper.MAX_ATTACHED_SCREENSHOTS} screenshots per report",
                                Toast.LENGTH_SHORT,
                            ).show()
                            return@FilledTonalButton
                        }
                        val launched = runCatchingLogged {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                            true
                        }.getOrDefault(false)
                        if (!launched) {
                            runCatchingLogged {
                                fallbackDocPickerLauncher.launch(arrayOf("image/*"))
                            }.onFailure {
                                Toast.makeText(context, "No gallery picker available", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    enabled = screenshots.size < GitHubIssueHelper.MAX_ATTACHED_SCREENSHOTS,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("issue_add_screenshots_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddPhotoAlternate,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (screenshots.isEmpty()) {
                            "Attach screenshots (optional)"
                        } else {
                            "Add more screenshots (${screenshots.size}/${GitHubIssueHelper.MAX_ATTACHED_SCREENSHOTS})"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false,
                    )
                }

                // Thumbnail strip with Redact + Remove controls
                if (screenshots.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .testTag("issue_screenshots_strip"),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        screenshots.forEach { item ->
                            IssueScreenshotThumbnailCard(
                                item = item,
                                onRedact = { redactingTarget = item },
                                onRemove = { screenshots.remove(item) },
                            )
                        }
                    }
                }

                // Safe Device Diagnostics toggle
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { includeDiagnostics = !includeDiagnostics },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Include safe device diagnostics",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "v${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}, device model & role status — zero PII",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = includeDiagnostics,
                            onCheckedChange = { includeDiagnostics = it },
                            modifier = Modifier.testTag("issue_include_diagnostics_switch"),
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("issue_cancel_button"),
            ) {
                Text("Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val diagnostics = if (includeDiagnostics) {
                        GitHubIssueHelper.collectSafeDiagnostics(
                            context = context,
                            isDefaultDialer = isDefaultDialer,
                            isCallScreeningHeld = isCallScreeningHeld,
                        )
                    } else {
                        null
                    }
                    val result = GitHubIssueHelper.launchGitHubIssue(
                        context = context,
                        type = issueType,
                        title = title,
                        description = description,
                        diagnostics = diagnostics,
                        screenshots = screenshots.toList(),
                        repoUrl = repoUrl,
                    )
                    Toast.makeText(context, result.feedbackMessage, Toast.LENGTH_LONG).show()
                    onDismiss()
                },
                enabled = title.trim().isNotEmpty(),
                modifier = Modifier.testTag("issue_submit_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Open GitHub")
            }
        },
    )

    redactingTarget?.let { target ->
        ScreenshotRedactionDialog(
            screenshot = target,
            onSaved = { result ->
                val idx = screenshots.indexOfFirst { it.id == target.id }
                if (idx >= 0) {
                    screenshots[idx] = target.copy(
                        displayUri = result.fileProviderUri,
                        isRedacted = true,
                        redactedFileUri = result.fileProviderUri,
                        gallerySavedUri = result.galleryUri,
                    )
                }
                Toast.makeText(
                    context,
                    "Redacted copy saved (original photo untouched)",
                    Toast.LENGTH_SHORT,
                ).show()
                redactingTarget = null
            },
            onDismiss = { redactingTarget = null },
            onSaveAsync = { rects ->
                withContext(Dispatchers.IO) {
                    GitHubIssueHelper.saveRedactedScreenshot(
                        context = context,
                        sourceUri = target.sourceUri,
                        normalizedRects = rects,
                    )
                }
            },
            coroutineScope = scope,
        )
    }
}

@Composable
private fun IssueScreenshotThumbnailCard(
    item: AttachedIssueScreenshot,
    onRedact: () -> Unit,
    onRemove: () -> Unit,
) {
    val context = LocalContext.current
    var previewBitmap by remember(item.displayUri) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(item.displayUri) {
        previewBitmap = withContext(Dispatchers.IO) {
            GitHubIssueHelper.decodeScaledBitmap(context, item.displayUri, maxDimensionPx = 360)
        }
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier
            .width(104.dp)
            .border(
                width = 1.dp,
                color = if (item.isRedacted) {
                    Color(0xFF1E8E3E).copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                },
                shape = RoundedCornerShape(12.dp),
            ),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(86.dp)
                    .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                val bmp = previewBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Attached screenshot",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f)),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Remove screenshot",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp),
                    )
                }
                if (item.isRedacted) {
                    Surface(
                        color = Color(0xFF1E8E3E),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(10.dp),
                            )
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text = "Redacted",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            TextButton(
                onClick = onRedact,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Draw,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (item.isRedacted) "Edit" else "Redact",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun ScreenshotRedactionDialog(
    screenshot: AttachedIssueScreenshot,
    onSaved: (com.myphone.dialer.domain.feedback.RedactedScreenshotResult) -> Unit,
    onDismiss: () -> Unit,
    onSaveAsync: suspend (List<NormalizedRedactionRect>) -> com.myphone.dialer.domain.feedback.RedactedScreenshotResult?,
    coroutineScope: kotlinx.coroutines.CoroutineScope,
) {
    val context = LocalContext.current
    var sourceBitmap by remember(screenshot.sourceUri) { mutableStateOf<Bitmap?>(null) }
    val committedRects = remember(screenshot.id) { mutableStateListOf<NormalizedRedactionRect>() }
    var activeDragStart by remember { mutableStateOf<Offset?>(null) }
    var activeDragCurrent by remember { mutableStateOf<Offset?>(null) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(screenshot.sourceUri) {
        sourceBitmap = withContext(Dispatchers.IO) {
            GitHubIssueHelper.decodeScaledBitmap(context, screenshot.sourceUri, maxDimensionPx = 1440)
        }
    }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .testTag("screenshot_redaction_dialog"),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Redact screenshot",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Drag across phone numbers or names to black them out",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { if (!saving) onDismiss() }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }

                val bmp = sourceBitmap
                if (bmp != null) {
                    val aspect = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat())
                        .coerceIn(0.35f, 2.5f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .aspectRatio(aspect)
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                                .onSizeChanged { canvasSize = it }
                                .pointerInput(canvasSize) {
                                    detectDragGestures(
                                        onDragStart = { start ->
                                            activeDragStart = start
                                            activeDragCurrent = start
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            activeDragCurrent = change.position
                                        },
                                        onDragEnd = {
                                            val s = activeDragStart
                                            val e = activeDragCurrent
                                            if (s != null && e != null && canvasSize.width > 0 && canvasSize.height > 0) {
                                                val rect = NormalizedRedactionRect(
                                                    left = s.x / canvasSize.width.toFloat(),
                                                    top = s.y / canvasSize.height.toFloat(),
                                                    right = e.x / canvasSize.width.toFloat(),
                                                    bottom = e.y / canvasSize.height.toFloat(),
                                                ).normalized()
                                                if (rect.isMeaningful) {
                                                    committedRects.add(rect)
                                                }
                                            }
                                            activeDragStart = null
                                            activeDragCurrent = null
                                        },
                                        onDragCancel = {
                                            activeDragStart = null
                                            activeDragCurrent = null
                                        },
                                    )
                                },
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Screenshot to redact",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                committedRects.forEach { rect ->
                                    val n = rect.normalized()
                                    drawRect(
                                        color = Color.Black,
                                        topLeft = Offset(n.left * size.width, n.top * size.height),
                                        size = Size(
                                            (n.right - n.left) * size.width,
                                            (n.bottom - n.top) * size.height,
                                        ),
                                    )
                                }
                                val s = activeDragStart
                                val e = activeDragCurrent
                                if (s != null && e != null) {
                                    val left = minOf(s.x, e.x).coerceIn(0f, size.width)
                                    val top = minOf(s.y, e.y).coerceIn(0f, size.height)
                                    val right = maxOf(s.x, e.x).coerceIn(0f, size.width)
                                    val bottom = maxOf(s.y, e.y).coerceIn(0f, size.height)
                                    drawRect(
                                        color = Color.Black.copy(alpha = 0.72f),
                                        topLeft = Offset(left, top),
                                        size = Size(right - left, bottom - top),
                                    )
                                    drawRect(
                                        color = Color.White,
                                        topLeft = Offset(left, top),
                                        size = Size(right - left, bottom - top),
                                        style = Stroke(width = 2.dp.toPx()),
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Loading screenshot...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Undo / Reset row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { if (committedRects.isNotEmpty()) committedRects.removeAt(committedRects.lastIndex) },
                        enabled = committedRects.isNotEmpty() && !saving,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Undo", maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = { committedRects.clear() },
                        enabled = committedRects.isNotEmpty() && !saving,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reset", maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false)
                    }
                }

                // Cancel / Save Redacted row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss, enabled = !saving) {
                        Text("Cancel")
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            saving = true
                            coroutineScope.launch {
                                val res = onSaveAsync(committedRects.toList())
                                saving = false
                                if (res != null) {
                                    onSaved(res)
                                } else {
                                    Toast.makeText(
                                        context,
                                        "Could not save redacted screenshot",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        },
                        enabled = committedRects.isNotEmpty() && !saving,
                        modifier = Modifier.testTag("screenshot_redaction_save"),
                    ) {
                        Text(if (saving) "Saving..." else "Save redacted")
                    }
                }
            }
        }
    }
}
