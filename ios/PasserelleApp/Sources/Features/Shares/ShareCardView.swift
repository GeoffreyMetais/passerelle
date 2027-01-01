import Foundation
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserelleDomain
import PasserellePresentation
import SwiftUI

/// Clean iOS 26 card presenting a `ShareLink` with status pill, metadata, and Liquid Glass action strip.
struct ShareCardView: View {
    let share: PasserelleDomain.ShareLink
    let onCopyLink: () -> Void
    let onShareLink: () -> Void
    let onOpenQr: () -> Void
    let onEdit: () -> Void
    let onDelete: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 18, style: .continuous)

        VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
            HStack(alignment: .top, spacing: PasserelleSpacing.sm) {
                PasserelleIconBadge(
                    systemName: iconName,
                    containerColor: colors.primaryContainer,
                    contentColor: colors.primary,
                    size: 42,
                    iconSize: 18
                )

                VStack(alignment: .leading, spacing: 2) {
                    Text(share.targetName)
                        .passerelleTypography(PasserelleTypography.titleSmall)
                        .foregroundStyle(colors.onSurface)
                        .lineLimit(1)

                    Text("/d/\(share.slug)")
                        .font(.system(.caption, design: .monospaced))
                        .foregroundStyle(colors.primary)
                        .lineLimit(1)
                }

                Spacer(minLength: 0)

                statusPill
            }

            HStack(spacing: PasserelleSpacing.sm) {
                Text(downloadsLabel)
                    .passerelleTypography(PasserelleTypography.bodySmall)
                    .foregroundStyle(colors.onSurfaceVariant)

                if let expiresAt = share.expiresAt {
                    Text("·")
                        .foregroundStyle(colors.outline)
                    Text(
                        PasserelleL10n.string(
                            forKey: "shares_expires_prefix",
                            arguments: [PasserelleFormat.relativeDate(expiresAt)]
                        )
                    )
                    .passerelleTypography(PasserelleTypography.bodySmall)
                    .foregroundStyle(colors.onSurfaceVariant)
                    .lineLimit(1)
                }
            }

            if hasMetaBadges {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: PasserelleSpacing.xs) {
                        if share.hasPassword {
                            PasserelleStatusPill(
                                label: PasserelleL10n.string(forKey: "shares_protected_password"),
                                tone: .neutral
                            )
                        }
                        if share.isDirectory {
                            PasserelleStatusPill(
                                label: PasserelleL10n.string(forKey: "shares_zip_archive"),
                                tone: .neutral
                            )
                        }
                        if share.kind == .collection {
                            PasserelleStatusPill(
                                label: PasserelleL10n.string(
                                    forKey: "collection_badge",
                                    arguments: [Int64(share.collectionItemCount)]
                                ),
                                tone: .primary
                            )
                        }
                        if share.isEncrypted {
                            PasserelleStatusPill(label: "E2EE", tone: .primary)
                        }
                        if let creator = share.createdByUsername, !creator.isEmpty {
                            PasserelleStatusPill(
                                label: PasserelleL10n.string(forKey: "share_created_by", arguments: [creator]),
                                tone: .neutral
                            )
                        }
                    }
                }
            }

            PasserelleActionStrip {
                stripButton(
                    title: PasserelleL10n.string(forKey: "action_copy_link"),
                    systemName: "doc.on.doc",
                    action: onCopyLink
                )
                Spacer(minLength: 0)
                stripButton(
                    title: PasserelleL10n.string(forKey: "action_share"),
                    systemName: "square.and.arrow.up",
                    action: onShareLink
                )
                Spacer(minLength: 0)
                stripButton(
                    title: PasserelleL10n.string(forKey: "action_qr_code"),
                    systemName: "qrcode",
                    action: onOpenQr
                )
                Spacer(minLength: 0)
                stripButton(
                    title: PasserelleL10n.string(forKey: "action_edit"),
                    systemName: "pencil",
                    action: onEdit
                )
                Spacer(minLength: 0)
                stripButton(
                    title: PasserelleL10n.string(forKey: "action_delete"),
                    systemName: "trash",
                    tint: colors.error,
                    action: onDelete
                )
            }
        }
        .padding(PasserelleSpacing.md)
        .background(colors.secondarySystemGroupedBackground, in: shape)
        .shadow(color: colors.onSurface.opacity(0.05), radius: 8, x: 0, y: 2)
    }

    private var hasMetaBadges: Bool {
        share.hasPassword ||
            share.isDirectory ||
            share.kind == .collection ||
            share.isEncrypted ||
            (share.createdByUsername?.isEmpty == false)
    }

    private var iconName: String {
        switch share.kind {
        case .file:
            return share.isDirectory ? "folder.fill" : "doc.fill"
        case .uploadedFile:
            return "icloud.and.arrow.up.fill"
        case .text:
            return "doc.text.fill"
        case .collection:
            return "rectangle.stack.fill"
        }
    }

    private var statusPill: some View {
        let label: String
        let tone: PasserelleStatusTone
        if share.isActive {
            label = PasserelleL10n.string(forKey: "shares_status_active")
            tone = .active
        } else if share.isRevoked {
            label = PasserelleL10n.string(forKey: "shares_status_revoked")
            tone = .danger
        } else {
            label = PasserelleL10n.string(forKey: "shares_status_expired")
            tone = .neutral
        }
        return PasserelleStatusPill(label: label, tone: tone, leadingDot: true)
    }

    private var downloadsLabel: String {
        if let maxDownloads = share.maxDownloads {
            return PasserelleL10n.string(
                forKey: "shares_downloads_quota",
                arguments: [Int64(share.downloadCount), Int64(maxDownloads)]
            )
        }
        return PasserelleL10n.string(
            forKey: "shares_downloads_unlimited",
            arguments: [Int64(share.downloadCount)]
        )
    }

    private func stripButton(
        title: String,
        systemName: String,
        tint: Color? = nil,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: 14, weight: .medium))
                .foregroundStyle(tint ?? colors.onSurfaceVariant)
                .frame(width: 34, height: 32)
        }
        .buttonStyle(.plain)
        .help(title)
        .accessibilityLabel(title)
    }
}

/// Clean iOS 26 card presenting a `FileRequest` with status pill, destination folder, and action strip.
struct FileRequestCardView: View {
    let request: FileRequest
    let onCopyLink: () -> Void
    let onShareLink: () -> Void
    let onOpenQr: () -> Void
    let onEdit: () -> Void
    let onDelete: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 18, style: .continuous)

        VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
            HStack(alignment: .top, spacing: PasserelleSpacing.sm) {
                PasserelleIconBadge(
                    systemName: "tray.and.arrow.down.fill",
                    containerColor: colors.primaryContainer,
                    contentColor: colors.primary,
                    size: 42,
                    iconSize: 18
                )

                VStack(alignment: .leading, spacing: 2) {
                    Text(request.title)
                        .passerelleTypography(PasserelleTypography.titleSmall)
                        .foregroundStyle(colors.onSurface)
                        .lineLimit(1)

                    Text(
                        PasserelleL10n.string(
                            forKey: "requests_destination_label",
                            arguments: [request.destinationPath]
                        )
                    )
                    .passerelleTypography(PasserelleTypography.bodySmall)
                    .foregroundStyle(colors.onSurfaceVariant)
                    .lineLimit(1)
                }

                Spacer(minLength: 0)

                statusPill
            }

            Text(filesCountLabel)
                .passerelleTypography(PasserelleTypography.bodySmall)
                .foregroundStyle(colors.onSurfaceVariant)

            if !request.allowedExtensions.isEmpty {
                Text(request.allowedExtensions.joined(separator: ", "))
                    .font(.system(.caption2, design: .monospaced))
                    .foregroundStyle(colors.onSurfaceVariant)
            }

            PasserelleActionStrip {
                stripButton(
                    title: PasserelleL10n.string(forKey: "action_copy_link"),
                    systemName: "doc.on.doc",
                    action: onCopyLink
                )
                Spacer(minLength: 0)
                stripButton(
                    title: PasserelleL10n.string(forKey: "action_share"),
                    systemName: "square.and.arrow.up",
                    action: onShareLink
                )
                Spacer(minLength: 0)
                stripButton(
                    title: PasserelleL10n.string(forKey: "action_qr_code"),
                    systemName: "qrcode",
                    action: onOpenQr
                )
                Spacer(minLength: 0)
                stripButton(
                    title: PasserelleL10n.string(forKey: "action_edit"),
                    systemName: "pencil",
                    action: onEdit
                )
                Spacer(minLength: 0)
                stripButton(
                    title: PasserelleL10n.string(forKey: "action_delete"),
                    systemName: "trash",
                    tint: colors.error,
                    action: onDelete
                )
            }
        }
        .padding(PasserelleSpacing.md)
        .background(colors.secondarySystemGroupedBackground, in: shape)
        .shadow(color: colors.onSurface.opacity(0.05), radius: 8, x: 0, y: 2)
    }

    private var statusPill: some View {
        let label: String
        let tone: PasserelleStatusTone
        if request.isActive {
            label = PasserelleL10n.string(forKey: "requests_status_active")
            tone = .active
        } else if request.isRevoked {
            label = PasserelleL10n.string(forKey: "requests_status_revoked")
            tone = .danger
        } else {
            label = PasserelleL10n.string(forKey: "requests_status_inactive")
            tone = .neutral
        }
        return PasserelleStatusPill(label: label, tone: tone, leadingDot: true)
    }

    private var filesCountLabel: String {
        if let maxFiles = request.maxFiles {
            return PasserelleL10n.string(
                forKey: "requests_files_count",
                arguments: [request.uploadedFilesCount, maxFiles]
            )
        }
        return PasserelleL10n.string(
            forKey: "requests_files_count_unlimited",
            arguments: [request.uploadedFilesCount]
        )
    }

    private func stripButton(
        title: String,
        systemName: String,
        tint: Color? = nil,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: 14, weight: .medium))
                .foregroundStyle(tint ?? colors.onSurfaceVariant)
                .frame(width: 34, height: 32)
        }
        .buttonStyle(.plain)
        .help(title)
        .accessibilityLabel(title)
    }
}
