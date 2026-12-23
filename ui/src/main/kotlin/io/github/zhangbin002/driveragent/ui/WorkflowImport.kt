package io.github.zhangbin002.driveragent.ui

import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream

private const val MAX_WORKFLOW_BYTES = 1024 * 1024

@Composable
internal fun WorkflowImport(importWorkflow: suspend (String) -> String?, scope: CoroutineScope) {
    val resolver = LocalContext.current.contentResolver
    var importing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importing = true
            result = null
            scope.launch {
                try {
                    val error = importDocument(resolver, uri, importWorkflow)
                    failed = error != null
                    result = error ?: "工作流已导入"
                } finally {
                    importing = false
                }
            }
        }
    }
    Column {
        Button(onClick = { picker.launch(arrayOf("application/json", "text/plain")) }, enabled = !importing) {
            Text(if (importing) "正在导入…" else "导入工作流 JSON")
        }
        val color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        result?.let { Text(it, color = color) }
    }
}

private suspend fun importDocument(
    resolver: ContentResolver,
    uri: Uri,
    importWorkflow: suspend (String) -> String?,
): String? {
    val json = try {
        withContext(Dispatchers.IO) { resolver.openInputStream(uri)?.use(::readWorkflowText) }
    } catch (_: WorkflowFileTooLarge) {
        return "工作流文件不能超过 1 MiB"
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    } ?: return "无法读取工作流文件"
    return importWorkflow(json)
}

private fun readWorkflowText(input: InputStream): String {
    val buffer = ByteArray(MAX_WORKFLOW_BYTES + 1)
    var size = 0
    while (size < buffer.size) {
        val count = input.read(buffer, size, buffer.size - size)
        if (count == -1) return String(buffer, 0, size, Charsets.UTF_8)
        size += count
    }
    throw WorkflowFileTooLarge()
}

private class WorkflowFileTooLarge : IOException()
