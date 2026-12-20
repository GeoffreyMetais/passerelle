package fr.passerelle.client.feature.files.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.passerelle.client.core.designsystem.component.PasserelleIconBadge
import fr.passerelle.client.core.designsystem.component.PasserelleStatusPill
import fr.passerelle.client.core.designsystem.component.PasserelleStatusTone
import fr.passerelle.client.core.designsystem.component.PasserelleSurfaceCard
import fr.passerelle.client.core.designsystem.component.TooltipIconButton
import fr.passerelle.client.core.designsystem.format.formatFileSize
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.action_delete
import fr.passerelle.client.core.designsystem.resources.action_more_options
import fr.passerelle.client.core.designsystem.resources.action_rename
import fr.passerelle.client.core.designsystem.resources.action_share
import fr.passerelle.client.core.designsystem.resources.copy_to_title
import fr.passerelle.client.core.designsystem.resources.files_active_shares_badge
import fr.passerelle.client.core.designsystem.resources.files_folder_label
import fr.passerelle.client.core.designsystem.resources.files_root_label
import fr.passerelle.client.core.designsystem.resources.move_to_title
import fr.passerelle.client.core.designsystem.resources.settings_root_readonly_label
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.FileItem
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

internal fun formatModifiedTimestamp(
    instant: Instant,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): String {
    val local = instant.toLocalDateTime(timeZone)
    val month = local.month.number.toString().padStart(2, '0')
    val day = local.day.toString().padStart(2, '0')
    val hour = local.hour.toString().padStart(2, '0')
    val minute = local.minute.toString().padStart(2, '0')
    return "${local.year}-$month-$day $hour:$minute"
}

@Composable
internal fun DetailPanelDivider(
    onDragDelta: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf(false) }
    val currentOnDragDelta by rememberUpdatedState(onDragDelta)
    Box(
        modifier = modifier
            .width(12.dp)
            .fillMaxHeight()
            .pointerHoverIcon(PointerIcon.Hand)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                ) { change, dragAmount ->
                    change.consume()
                    currentOnDragDelta(dragAmount.x.toDp().value)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(if (dragging) 3.dp else 1.dp)
                .fillMaxHeight()
                .background(
                    color = if (dragging) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                    },
                ),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FileListRow(
    item: FileItem,
    thumbnailBytes: ByteArray?,
    isSelected: Boolean,
    isSelectionMode: Boolean = false,
    isMultiSelected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onToggleSelection: () -> Unit = {},
    onShareClick: () -> Unit,
    onQuickShareClick: () -> Unit,
    canRename: Boolean = false,
    canCopy: Boolean = false,
    canMove: Boolean = false,
    canDelete: Boolean = false,
    onRenameClick: () -> Unit = {},
    onCopyClick: () -> Unit = {},
    onMoveClick: () -> Unit = {},
    onDeleteClick: () -> Unit = {},
    isSearchActive: Boolean = false,
    searchQuery: String = "",
) {
    val highlightBg = MaterialTheme.colorScheme.primaryContainer
    val highlightFg = MaterialTheme.colorScheme.onPrimaryContainer
    val rootLabel = stringResource(Res.string.files_root_label)
    val effectiveSelected = if (isSelectionMode) isMultiSelected else isSelected

    PasserelleSurfaceCard(
        selected = effectiveSelected,
        onClick = null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(
                onClick = if (isSelectionMode) onToggleSelection else onClick,
                onLongClick = onLongClick,
            )
            .pointerHoverIcon(PointerIcon.Hand),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .defaultMinSize(minHeight = 60.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (effectiveSelected) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = Spacing.md, vertical = Spacing.sm + 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                if (isSelectionMode) {
                    Checkbox(
                        checked = isMultiSelected,
                        onCheckedChange = { onToggleSelection() },
                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                    )
                }
                FileThumbnailOrIcon(item = item, thumbnailBytes = thumbnailBytes, sizeDp = 40)
                Column(modifier = Modifier.weight(1f)) {
                    if (isSearchActive && searchQuery.isNotBlank()) {
                        val highlighted = remember(item.name, searchQuery, highlightBg, highlightFg) {
                            buildHighlightedText(item.name, searchQuery, highlightBg, highlightFg)
                        }
                        Text(
                            text = highlighted,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (effectiveSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (effectiveSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (isSearchActive) {
                        val parentPath = item.path
                            .trim('/')
                            .substringBeforeLast('/', missingDelimiterValue = "")
                            .ifEmpty { rootLabel }
                        Text(
                            text = parentPath,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        val sizeText = if (item.isDirectory) {
                            stringResource(Res.string.files_folder_label)
                        } else {
                            formatFileSize(item.sizeBytes)
                        }
                        val modifiedText = remember(item.modifiedAt) {
                            formatModifiedTimestamp(item.modifiedAt)
                        }
                        Text(
                            text = "$sizeText · $modifiedText",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (!item.isWritable) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = stringResource(Res.string.settings_root_readonly_label),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                }
                if (!isSelectionMode) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        if (item.activeShareCount > 0) {
                            PasserelleStatusPill(
                                label = item.activeShareCount.toString(),
                                tone = PasserelleStatusTone.PRIMARY,
                            )
                        }
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            } else {
                                Color.Transparent
                            },
                        ) {
                            TooltipIconButton(
                                tooltipText = stringResource(Res.string.action_share),
                                icon = Icons.Default.Share,
                                tint = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                onClick = if (item.isDirectory) onShareClick else onQuickShareClick,
                            )
                        }
                        ItemContextMenuButton(
                            canRename = canRename,
                            canCopy = canCopy,
                            canMove = canMove,
                            canDelete = canDelete,
                            onRenameClick = onRenameClick,
                            onCopyClick = onCopyClick,
                            onMoveClick = onMoveClick,
                            onDeleteClick = onDeleteClick,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FileGridCard(
    item: FileItem,
    thumbnailBytes: ByteArray?,
    isSelected: Boolean,
    isSelectionMode: Boolean = false,
    isMultiSelected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onToggleSelection: () -> Unit = {},
    onShareClick: () -> Unit,
    canRename: Boolean = false,
    canCopy: Boolean = false,
    canMove: Boolean = false,
    canDelete: Boolean = false,
    onRenameClick: () -> Unit = {},
    onCopyClick: () -> Unit = {},
    onMoveClick: () -> Unit = {},
    onDeleteClick: () -> Unit = {},
    isSearchActive: Boolean = false,
    searchQuery: String = "",
) {
    val highlightBg = MaterialTheme.colorScheme.primaryContainer
    val highlightFg = MaterialTheme.colorScheme.onPrimaryContainer
    val rootLabel = stringResource(Res.string.files_root_label)
    val effectiveSelected = if (isSelectionMode) isMultiSelected else isSelected

    PasserelleSurfaceCard(
        selected = effectiveSelected,
        onClick = null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(
                onClick = if (isSelectionMode) onToggleSelection else onClick,
                onLongClick = onLongClick,
            )
            .pointerHoverIcon(PointerIcon.Hand),
    ) {
        Column(
            modifier = Modifier.padding(Spacing.sm + Spacing.xs),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(108.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
                contentAlignment = Alignment.Center,
            ) {
                FileThumbnailOrIcon(item = item, thumbnailBytes = thumbnailBytes, sizeDp = 96)
                if (isSelectionMode) {
                    Checkbox(
                        checked = isMultiSelected,
                        onCheckedChange = { onToggleSelection() },
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .pointerHoverIcon(PointerIcon.Hand),
                    )
                }
                if (item.activeShareCount > 0) {
                    PasserelleStatusPill(
                        label = stringResource(Res.string.files_active_shares_badge, item.activeShareCount),
                        tone = PasserelleStatusTone.PRIMARY,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(Spacing.xs + 2.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    if (isSearchActive && searchQuery.isNotBlank()) {
                        val highlighted = remember(item.name, searchQuery, highlightBg, highlightFg) {
                            buildHighlightedText(item.name, searchQuery, highlightBg, highlightFg)
                        }
                        Text(
                            text = highlighted,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (effectiveSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (effectiveSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (isSearchActive) {
                        val parentPath = item.path
                            .trim('/')
                            .substringBeforeLast('/', missingDelimiterValue = "")
                            .ifEmpty { rootLabel }
                        Text(
                            text = parentPath,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        Text(
                            text = if (item.isDirectory) {
                                stringResource(Res.string.files_folder_label)
                            } else {
                                formatFileSize(item.sizeBytes)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (!item.isWritable) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = stringResource(Res.string.settings_root_readonly_label),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                    val modifiedText = remember(item.modifiedAt) {
                        formatModifiedTimestamp(item.modifiedAt)
                    }
                    Text(
                        text = modifiedText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!isSelectionMode) {
                    IconButton(
                        onClick = onShareClick,
                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = stringResource(Res.string.action_share),
                            tint = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    ItemContextMenuButton(
                        canRename = canRename,
                        canCopy = canCopy,
                        canMove = canMove,
                        canDelete = canDelete,
                        onRenameClick = onRenameClick,
                        onCopyClick = onCopyClick,
                        onMoveClick = onMoveClick,
                        onDeleteClick = onDeleteClick,
                    )
                }
            }
        }
    }
}

@Composable
private fun ItemContextMenuButton(
    canRename: Boolean,
    canCopy: Boolean,
    canMove: Boolean,
    canDelete: Boolean,
    onRenameClick: () -> Unit,
    onCopyClick: () -> Unit,
    onMoveClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    if (!canRename && !canCopy && !canMove && !canDelete) return

    var menuExpanded by remember { mutableStateOf(false) }

    Box {
        TooltipIconButton(
            tooltipText = stringResource(Res.string.action_more_options),
            icon = Icons.Default.MoreVert,
            onClick = { menuExpanded = true },
        )
        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ) {
            if (canRename) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.action_rename)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = null,
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onRenameClick()
                    },
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                )
            }
            if (canCopy) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.copy_to_title)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = null,
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onCopyClick()
                    },
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                )
            }
            if (canMove) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.move_to_title)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.DriveFileMove,
                            contentDescription = null,
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onMoveClick()
                    },
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                )
            }
            if (canDelete) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(Res.string.action_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onDeleteClick()
                    },
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                )
            }
        }
    }
}

@OptIn(ExperimentalResourceApi::class)
@Composable
internal fun FileThumbnailOrIcon(
    item: FileItem,
    thumbnailBytes: ByteArray?,
    sizeDp: Int,
) {
    val bitmap: ImageBitmap? = remember(thumbnailBytes) {
        thumbnailBytes?.let { bytes ->
            runCatching { bytes.decodeToImageBitmap() }.getOrNull()
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(MaterialTheme.shapes.small),
        )
    } else {
        val (containerColor, contentColor) = fileBadgeColors(item)
        PasserelleIconBadge(
            icon = iconForFileItem(item),
            containerColor = containerColor,
            contentColor = contentColor,
            size = sizeDp.dp,
            iconSize = (sizeDp * 0.52f).dp,
        )
    }
}

@Composable
internal fun fileBadgeColors(item: FileItem): Pair<Color, Color> {
    if (item.isDirectory) {
        return MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
    }
    val mime = item.mimeType.orEmpty().lowercase()
    return when {
        mime == "application/pdf" ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        mime.startsWith("image/") || mime.startsWith("video/") || mime.startsWith("audio/") ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        else ->
            MaterialTheme.colorScheme.surfaceContainer to MaterialTheme.colorScheme.onSurfaceVariant
    }
}

internal fun iconForFileItem(item: FileItem): ImageVector {
    if (item.isDirectory) return Icons.Default.Folder
    val mime = item.mimeType.orEmpty().lowercase()
    return when {
        mime.startsWith("image/") -> Icons.Default.Image
        mime.startsWith("video/") -> Icons.Default.VideoFile
        mime.startsWith("audio/") -> Icons.Default.AudioFile
        mime == "application/pdf" -> Icons.Default.PictureAsPdf
        mime.contains("zip") || mime.contains("tar") || mime.contains("rar") || mime.contains("7z") ->
            Icons.Default.Archive
        else -> Icons.AutoMirrored.Filled.InsertDriveFile
    }
}
