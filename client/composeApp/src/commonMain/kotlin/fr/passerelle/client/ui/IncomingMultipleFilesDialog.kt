package fr.passerelle.client.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Upload
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.action_cancel
import fr.passerelle.client.core.designsystem.resources.destination_read_only_hint
import fr.passerelle.client.core.designsystem.resources.incoming_multi_create_shares
import fr.passerelle.client.core.designsystem.resources.incoming_multi_select_folder_title
import fr.passerelle.client.core.designsystem.resources.incoming_multi_subtitle
import fr.passerelle.client.core.designsystem.resources.incoming_multi_title
import fr.passerelle.client.core.designsystem.resources.incoming_multi_upload_folder
import fr.passerelle.client.core.designsystem.resources.incoming_multi_upload_here
import fr.passerelle.client.core.designsystem.resources.upload_progress_label
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.FileItem
import fr.passerelle.client.core.domain.model.RootFolder
import fr.passerelle.client.core.domain.model.UploadFilePayload
import fr.passerelle.client.core.domain.usecase.BrowseDirectoryUseCase
import fr.passerelle.client.core.domain.usecase.UploadAndShareFileUseCase
import fr.passerelle.client.core.domain.usecase.UploadFilesToFolderUseCase
import fr.passerelle.client.core.platform.PickedFile
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private enum class MultiFileMode {
    CHOICE,
    PICK_FOLDER,
    SHARING,
}

@Composable
internal fun IncomingMultipleFilesDialog(
    files: List<PickedFile>,
    roots: List<RootFolder>,
    browseDirectoryUseCase: BrowseDirectoryUseCase,
    uploadFilesToFolderUseCase: UploadFilesToFolderUseCase,
    uploadAndShareFileUseCase: UploadAndShareFileUseCase,
    onUploadedToFolder: (String) -> Unit,
    onSharesCreated: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(MultiFileMode.CHOICE) }
    var currentPath by remember { mutableStateOf("") }
    var parentPath by remember { mutableStateOf<String?>(null) }
    var directories by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var isCurrentWritable by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var completedCount by remember { mutableIntStateOf(0) }
    var currentFileName by remember { mutableStateOf(files.firstOrNull()?.name.orEmpty()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val hasWritableRoot = roots.isEmpty() || roots.any { !it.isReadOnly }

    LaunchedEffect(mode, currentPath) {
        if (mode != MultiFileMode.PICK_FOLDER) return@LaunchedEffect
        isLoading = true
        errorMessage = null
        when (val res = browseDirectoryUseCase(path = currentPath)) {
            is Resource.Success -> {
                parentPath = res.data.parentPath
                isCurrentWritable = res.data.isWritable
                val isVirtualRoot = roots.size > 1 && currentPath.isEmpty()
                directories = res.data.entries.filter { entry ->
                    entry.isDirectory && (!isVirtualRoot || entry.isWritable)
                }
            }
            is Resource.Error -> {
                errorMessage = res.error.message ?: res.error.toString()
            }
        }
        isLoading = false
    }

    when (mode) {
        MultiFileMode.CHOICE -> {
            AlertDialog(
                onDismissRequest = { if (!isSubmitting) onDismiss() },
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                title = {
                    Text(
                        text = stringResource(Res.string.incoming_multi_title, files.size),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        Text(
                            text = stringResource(Res.string.incoming_multi_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = { mode = MultiFileMode.PICK_FOLDER },
                            enabled = hasWritableRoot,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Default.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(Spacing.xs))
                            Text(stringResource(Res.string.incoming_multi_upload_folder))
                        }
                        OutlinedButton(
                            onClick = {
                                mode = MultiFileMode.SHARING
                                isSubmitting = true
                                errorMessage = null
                                completedCount = 0
                                scope.launch {
                                    var failed: String? = null
                                    files.forEachIndexed { idx, file ->
                                        currentFileName = file.name
                                        when (
                                            val res = uploadAndShareFileUseCase(
                                                fileName = file.name,
                                                mimeType = file.mimeType,
                                                fileBytes = file.bytes,
                                            )
                                        ) {
                                            is Resource.Success -> completedCount = idx + 1
                                            is Resource.Error -> {
                                                failed = res.error.message ?: res.error.toString()
                                                return@forEachIndexed
                                            }
                                        }
                                    }
                                    isSubmitting = false
                                    if (failed == null) {
                                        onSharesCreated()
                                    } else {
                                        errorMessage = failed
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(Spacing.xs))
                            Text(stringResource(Res.string.incoming_multi_create_shares))
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(Res.string.action_cancel))
                    }
                },
            )
        }

        MultiFileMode.PICK_FOLDER -> {
            AlertDialog(
                onDismissRequest = { if (!isSubmitting) onDismiss() },
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                title = {
                    Text(
                        text = stringResource(Res.string.incoming_multi_select_folder_title, files.size),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        ) {
                            if (currentPath.isNotEmpty()) {
                                TextButton(
                                    onClick = { currentPath = parentPath.orEmpty() },
                                    enabled = !isSubmitting,
                                ) {
                                    Text("..")
                                }
                            }
                            Text(
                                text = currentPath.ifEmpty { "/" },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (!isCurrentWritable && !isLoading) {
                            Text(
                                text = stringResource(Res.string.destination_read_only_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        errorMessage?.let { msg ->
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(Spacing.sm),
                                )
                            }
                        }

                        if (isLoading) {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(Spacing.md),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
                                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                            ) {
                                items(directories, key = { it.path }) { dir ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !isSubmitting) { currentPath = dir.path }
                                            .padding(horizontal = Spacing.sm, vertical = Spacing.sm),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Folder,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = dir.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            isSubmitting = true
                            errorMessage = null
                            scope.launch {
                                val payloads = files.map { f ->
                                    UploadFilePayload(f.name, f.mimeType, f.bytes)
                                }
                                when (
                                    val res = uploadFilesToFolderUseCase(
                                        destinationDir = currentPath,
                                        files = payloads,
                                    )
                                ) {
                                    is Resource.Success -> {
                                        isSubmitting = false
                                        onUploadedToFolder(currentPath)
                                    }
                                    is Resource.Error -> {
                                        isSubmitting = false
                                        errorMessage = res.error.message ?: res.error.toString()
                                    }
                                }
                            }
                        },
                        enabled = isCurrentWritable && !isLoading && !isSubmitting,
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(Spacing.xs))
                        }
                        Text(stringResource(Res.string.incoming_multi_upload_here))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { mode = MultiFileMode.CHOICE },
                        enabled = !isSubmitting,
                    ) {
                        Text(stringResource(Res.string.action_cancel))
                    }
                },
            )
        }

        MultiFileMode.SHARING -> {
            AlertDialog(
                onDismissRequest = { if (!isSubmitting) onDismiss() },
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                title = {
                    Text(
                        text = stringResource(Res.string.incoming_multi_create_shares),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        Text(
                            text = stringResource(
                                Res.string.upload_progress_label,
                                (completedCount + 1).coerceAtMost(files.size),
                                files.size,
                                currentFileName,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        LinearProgressIndicator(
                            progress = {
                                if (files.isEmpty()) 0f else completedCount.toFloat() / files.size.toFloat()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        errorMessage?.let { msg ->
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
                confirmButton = {
                    if (!isSubmitting) {
                        TextButton(onClick = onDismiss) {
                            Text(stringResource(Res.string.action_cancel))
                        }
                    }
                },
            )
        }
    }
}
