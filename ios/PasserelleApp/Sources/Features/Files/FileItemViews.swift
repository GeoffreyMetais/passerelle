import Foundation
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserelleDomain
import PasserellePresentation
import SwiftUI
#if canImport(UIKit)
import UIKit
#endif

/// Shared visual helpers for file icons, thumbnails, and localized metadata formatting.
enum FileItemVisuals {
    static func systemImage(for item: FileItem) -> String {
        if item.isDirectory {
            return "folder.fill"
        }
        let mime = item.mimeType?.lowercased() ?? ""
        if mime.hasPrefix("image/") { return "photo" }
        if mime.hasPrefix("video/") { return "film" }
        if mime.hasPrefix("audio/") { return "waveform" }
        if mime == "application/pdf" { return "doc.richtext" }
        if mime.hasPrefix("text/") || isEditableTextFile(item) { return "doc.text" }

        let ext = (item.name.split(separator: ".").last.map { String($0).lowercased() }) ?? ""
        switch ext {
        case "zip", "tar", "gz", "7z", "rar", "xz":
            return "archivebox"
        case "jpg", "jpeg", "png", "gif", "webp", "heic", "avif":
            return "photo"
        case "mp4", "mov", "mkv", "webm":
            return "film"
        case "mp3", "wav", "flac", "m4a", "ogg":
            return "waveform"
        case "pdf":
            return "doc.richtext"
        default:
            return "doc"
        }
    }

    @MainActor
    @ViewBuilder
    static func thumbnailOrBadge(
        item: FileItem,
        thumbnailData: Data?,
        size: CGFloat = 44,
        colors: PasserelleThemeColors
    ) -> some View {
        let shape = RoundedRectangle(cornerRadius: 10, style: .continuous)
        #if canImport(UIKit)
        if let thumbnailData, let uiImage = UIImage(data: thumbnailData) {
            Image(uiImage: uiImage)
                .resizable()
                .scaledToFill()
                .frame(width: size, height: size)
                .clipShape(shape)
        } else {
            defaultBadge(item: item, size: size, colors: colors)
        }
        #else
        defaultBadge(item: item, size: size, colors: colors)
        #endif
    }

    @MainActor
    private static func defaultBadge(
        item: FileItem,
        size: CGFloat,
        colors: PasserelleThemeColors
    ) -> some View {
        PasserelleIconBadge(
            systemName: systemImage(for: item),
            containerColor: item.isDirectory ? colors.primaryContainer : colors.surfaceContainer,
            contentColor: item.isDirectory ? colors.primary : colors.onSurfaceVariant,
            size: size,
            iconSize: size * 0.44
        )
    }

    static func metadataLine(for item: FileItem) -> String {
        let dateText = PasserelleFormat.modifiedTimestamp(item.modifiedAt)
        if item.isDirectory {
            return "\(PasserelleL10n.string(forKey: "files_folder_label")) · \(dateText)"
        }
        let sizeText = PasserelleFormat.fileSize(item.sizeBytes)
        return sizeText.isEmpty ? dateText : "\(sizeText) · \(dateText)"
    }
}

/// Native iOS inset-grouped list row for files and folders with swipe actions and context menu.
struct FileListRowView: View {
    let item: FileItem
    let thumbnailData: Data?
    let isSelected: Bool
    let isSelectionMode: Bool
    let isMultiSelected: Bool
    let canRename: Bool
    let canCopy: Bool
    let canMove: Bool
    let canDelete: Bool
    let onTap: () -> Void
    let onLongPressSelect: () -> Void
    let onInspect: () -> Void
    let onQuickShare: () -> Void
    let onDownload: () -> Void
    let onPreview: () -> Void
    let onOpenEditor: () -> Void
    let onRename: () -> Void
    let onCopy: () -> Void
    let onMove: () -> Void
    let onCreateFileRequest: () -> Void
    let onDelete: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        Button(action: onTap) {
            HStack(spacing: PasserelleSpacing.md) {
                if isSelectionMode {
                    Image(systemName: isMultiSelected ? "checkmark.circle.fill" : "circle")
                        .font(.system(size: 20))
                        .foregroundStyle(isMultiSelected ? colors.primary : colors.outline)
                }

                FileItemVisuals.thumbnailOrBadge(
                    item: item,
                    thumbnailData: thumbnailData,
                    size: 44,
                    colors: colors
                )

                VStack(alignment: .leading, spacing: 2) {
                    Text(item.name)
                        .passerelleTypography(PasserelleTypography.bodyLarge)
                        .fontWeight(.semibold)
                        .foregroundStyle(colors.onSurface)
                        .lineLimit(1)

                    Text(FileItemVisuals.metadataLine(for: item))
                        .passerelleTypography(PasserelleTypography.bodySmall)
                        .foregroundStyle(colors.onSurfaceVariant)
                        .lineLimit(1)
                }

                Spacer(minLength: 0)

                if item.activeShareCount > 0 {
                    PasserelleStatusPill(
                        label: PasserelleL10n.string(
                            forKey: "files_active_shares_badge",
                            arguments: [Int64(item.activeShareCount)]
                        ),
                        tone: .active,
                        leadingDot: true
                    )
                }

                if !item.isWritable {
                    Image(systemName: "lock.fill")
                        .font(.system(size: 12))
                        .foregroundStyle(colors.onSurfaceVariant)
                }

                if !isSelectionMode {
                    Menu {
                        fileContextMenuItems
                    } label: {
                        Image(systemName: "ellipsis.circle")
                            .font(.system(size: 18))
                            .foregroundStyle(colors.onSurfaceVariant)
                            .frame(width: 30, height: 30)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(PasserelleL10n.string(forKey: "action_more_options"))
                }
            }
            .contentShape(Rectangle())
            .padding(.vertical, 2)
        }
        .buttonStyle(.plain)
        .listRowBackground(
            (isSelected || isMultiSelected)
                ? colors.primaryContainer.opacity(0.38)
                : colors.secondarySystemGroupedBackground
        )
        .swipeActions(edge: .leading, allowsFullSwipe: true) {
            Button(action: onQuickShare) {
                Label(PasserelleL10n.string(forKey: "action_share"), systemImage: "link.badge.plus")
            }
            .tint(colors.primary)
        }
        .swipeActions(edge: .trailing, allowsFullSwipe: false) {
            if canDelete {
                Button(role: .destructive, action: onDelete) {
                    Label(PasserelleL10n.string(forKey: "action_delete"), systemImage: "trash")
                }
            }
        }
        .contextMenu {
            fileContextMenuItems
        }
    }

    @ViewBuilder
    private var fileContextMenuItems: some View {
        Button(action: onInspect) {
            Label(PasserelleL10n.string(forKey: "action_more_options"), systemImage: "info.circle")
        }
        Button(action: onQuickShare) {
            Label(PasserelleL10n.string(forKey: "files_share_action_quick"), systemImage: "link.badge.plus")
        }
        if isPreviewableFile(item) {
            Button(action: onPreview) {
                Label(PasserelleL10n.string(forKey: "action_preview"), systemImage: "eye")
            }
        }
        if isEditableTextFile(item) {
            Button(action: onOpenEditor) {
                Label(PasserelleL10n.string(forKey: "action_open_editor"), systemImage: "doc.text")
            }
        }
        if !item.isDirectory {
            Button(action: onDownload) {
                Label(PasserelleL10n.string(forKey: "action_download"), systemImage: "arrow.down.circle")
            }
        }
        if item.isDirectory && item.isWritable {
            Button(action: onCreateFileRequest) {
                Label(PasserelleL10n.string(forKey: "requests_create_action"), systemImage: "tray.and.arrow.down")
            }
        }
        Button(action: onLongPressSelect) {
            Label(PasserelleL10n.string(forKey: "action_select"), systemImage: "checkmark.circle")
        }
        Divider()
        if canRename {
            Button(action: onRename) {
                Label(PasserelleL10n.string(forKey: "action_rename"), systemImage: "pencil")
            }
        }
        if canCopy {
            Button(action: onCopy) {
                Label(PasserelleL10n.string(forKey: "action_copy"), systemImage: "doc.on.doc")
            }
        }
        if canMove {
            Button(action: onMove) {
                Label(PasserelleL10n.string(forKey: "action_move"), systemImage: "folder")
            }
        }
        if canDelete {
            Divider()
            Button(role: .destructive, action: onDelete) {
                Label(PasserelleL10n.string(forKey: "action_delete"), systemImage: "trash")
            }
        }
    }
}

/// Clean Apple Files icon grid card displaying thumbnail previews and active share pills.
struct FileGridCardView: View {
    let item: FileItem
    let thumbnailData: Data?
    let isSelected: Bool
    let isSelectionMode: Bool
    let isMultiSelected: Bool
    let canRename: Bool
    let canCopy: Bool
    let canMove: Bool
    let canDelete: Bool
    let onTap: () -> Void
    let onLongPressSelect: () -> Void
    let onInspect: () -> Void
    let onQuickShare: () -> Void
    let onDownload: () -> Void
    let onPreview: () -> Void
    let onOpenEditor: () -> Void
    let onRename: () -> Void
    let onCopy: () -> Void
    let onMove: () -> Void
    let onCreateFileRequest: () -> Void
    let onDelete: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 16, style: .continuous)
        let highlighted = isSelected || isMultiSelected

        Button(action: onTap) {
            VStack(spacing: PasserelleSpacing.sm) {
                ZStack(alignment: .topTrailing) {
                    FileItemVisuals.thumbnailOrBadge(
                        item: item,
                        thumbnailData: thumbnailData,
                        size: 64,
                        colors: colors
                    )
                    .frame(maxWidth: .infinity, minHeight: 78)

                    if isSelectionMode {
                        Image(systemName: isMultiSelected ? "checkmark.circle.fill" : "circle")
                            .font(.system(size: 18))
                            .foregroundStyle(isMultiSelected ? colors.primary : colors.outline)
                    } else if item.activeShareCount > 0 {
                        PasserelleStatusPill(
                            label: String(item.activeShareCount),
                            tone: .active,
                            leadingDot: true
                        )
                    }
                }

                VStack(spacing: 2) {
                    Text(item.name)
                        .passerelleTypography(PasserelleTypography.titleSmall)
                        .foregroundStyle(colors.onSurface)
                        .multilineTextAlignment(.center)
                        .lineLimit(2)

                    Text(FileItemVisuals.metadataLine(for: item))
                        .passerelleTypography(PasserelleTypography.labelSmall)
                        .foregroundStyle(colors.onSurfaceVariant)
                        .lineLimit(1)
                }
            }
            .padding(PasserelleSpacing.sm + 4)
            .frame(maxWidth: .infinity, minHeight: 146, alignment: .top)
            .background(
                highlighted
                    ? colors.primaryContainer.opacity(0.32)
                    : colors.secondarySystemGroupedBackground,
                in: shape
            )
            .overlay {
                if highlighted {
                    shape.strokeBorder(colors.primary, lineWidth: 1.5)
                }
            }
            .shadow(color: colors.onSurface.opacity(0.05), radius: 6, x: 0, y: 2)
        }
        .buttonStyle(.plain)
        .contextMenu {
            Button(action: onInspect) {
                Label(PasserelleL10n.string(forKey: "action_more_options"), systemImage: "info.circle")
            }
            Button(action: onQuickShare) {
                Label(PasserelleL10n.string(forKey: "files_share_action_quick"), systemImage: "link.badge.plus")
            }
            if isPreviewableFile(item) {
                Button(action: onPreview) {
                    Label(PasserelleL10n.string(forKey: "action_preview"), systemImage: "eye")
                }
            }
            if isEditableTextFile(item) {
                Button(action: onOpenEditor) {
                    Label(PasserelleL10n.string(forKey: "action_open_editor"), systemImage: "doc.text")
                }
            }
            if !item.isDirectory {
                Button(action: onDownload) {
                    Label(PasserelleL10n.string(forKey: "action_download"), systemImage: "arrow.down.circle")
                }
            }
            if item.isDirectory && item.isWritable {
                Button(action: onCreateFileRequest) {
                    Label(PasserelleL10n.string(forKey: "requests_create_action"), systemImage: "tray.and.arrow.down")
                }
            }
            Button(action: onLongPressSelect) {
                Label(PasserelleL10n.string(forKey: "action_select"), systemImage: "checkmark.circle")
            }
            if canRename {
                Button(action: onRename) {
                    Label(PasserelleL10n.string(forKey: "action_rename"), systemImage: "pencil")
                }
            }
            if canCopy {
                Button(action: onCopy) {
                    Label(PasserelleL10n.string(forKey: "action_copy"), systemImage: "doc.on.doc")
                }
            }
            if canMove {
                Button(action: onMove) {
                    Label(PasserelleL10n.string(forKey: "action_move"), systemImage: "folder")
                }
            }
            if canDelete {
                Button(role: .destructive, action: onDelete) {
                    Label(PasserelleL10n.string(forKey: "action_delete"), systemImage: "trash")
                }
            }
        }
        .simultaneousGesture(
            LongPressGesture(minimumDuration: 0.45).onEnded { _ in
                onLongPressSelect()
            }
        )
    }
}
