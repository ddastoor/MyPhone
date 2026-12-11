package com.myphone.dialer.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.export.CallLogCsvExporter
import com.myphone.dialer.domain.export.CallLogExportFilter
import com.myphone.dialer.domain.export.CsvDateRangeFilter
import com.myphone.dialer.domain.export.DocumentShareHelper
import com.myphone.dialer.ui.theme.withTabularNumerals
import kotlinx.coroutines.launch
import com.myphone.dialer.system.runCatchingLogged

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CallLogCsvExportDialog(
    callLogs: List<CallLogEntry>,
    onDismiss: () -> Unit,
    onSaveCsvToUri: (suspend (Uri, CallLogExportFilter) -> Result<Int>)? = null,
    onFeedback: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var dateRange by remember { mutableStateOf(CsvDateRangeFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }

    val filter = remember(dateRange, searchQuery) {
        CallLogExportFilter(
            dateRange = dateRange,
            query = searchQuery,
        )
    }
    val matchingCount = remember(callLogs, filter) {
        CallLogCsvExporter.filterEntries(callLogs, filter).size
    }

    val saveCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            if (onSaveCsvToUri != null) {
                onSaveCsvToUri(uri, filter).fold(
                    onSuccess = { count ->
                        onFeedback?.invoke("Saved $count call rows to CSV")
                        onDismiss()
                    },
                    onFailure = { error ->
                        onFeedback?.invoke("CSV save failed: ${error.message ?: "Unable to write file"}")
                    },
                )
            } else {
                val csv = CallLogCsvExporter.exportCsv(callLogs, filter)
                DocumentShareHelper.writeTextToUri(context.contentResolver, uri, csv).fold(
                    onSuccess = {
                        onFeedback?.invoke("Saved $matchingCount call rows to CSV")
                        onDismiss()
                    },
                    onFailure = { error ->
                        onFeedback?.invoke("CSV save failed: ${error.message ?: "Unable to write file"}")
                    },
                )
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text("Export Call Log (Sheets / CSV)") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("csv_export_dialog"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "$matchingCount matching calls ready to export",
                    style = MaterialTheme.typography.bodyMedium.withTabularNumerals(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    RefinedFilterChip(
                        selected = dateRange == CsvDateRangeFilter.ALL,
                        onClick = { dateRange = CsvDateRangeFilter.ALL },
                        label = "All",
                        modifier = Modifier.testTag("csv_export_range_all"),
                    )
                    RefinedFilterChip(
                        selected = dateRange == CsvDateRangeFilter.LAST_7_DAYS,
                        onClick = { dateRange = CsvDateRangeFilter.LAST_7_DAYS },
                        label = "Last 7d",
                        modifier = Modifier.testTag("csv_export_range_7d"),
                    )
                    RefinedFilterChip(
                        selected = dateRange == CsvDateRangeFilter.LAST_30_DAYS,
                        onClick = { dateRange = CsvDateRangeFilter.LAST_30_DAYS },
                        label = "Last 30d",
                        modifier = Modifier.testTag("csv_export_range_30d"),
                    )
                }
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Filter by contact, number, or note") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        val csv = CallLogCsvExporter.exportCsv(callLogs, filter)
                        DocumentShareHelper.launchOpenInSheets(
                            context = context,
                            csvContent = csv,
                            onFeedback = onFeedback,
                        )
                        onDismiss()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("csv_export_open_sheets"),
                ) {
                    Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open in Google Sheets")
                }
                OutlinedButton(
                    onClick = {
                        runCatchingLogged {
                            saveCsvLauncher.launch("myphone-call-log.csv")
                        }.onFailure {
                            onFeedback?.invoke("No file manager app available on this device")
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("csv_export_save_file"),
                ) {
                    Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save CSV to Drive / Files")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}
