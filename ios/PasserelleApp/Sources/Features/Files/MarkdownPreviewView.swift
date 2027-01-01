import Foundation
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserellePresentation
import SwiftUI

/// Native SwiftUI Markdown renderer powered by `MarkdownParser`.
struct MarkdownPreviewView: View {
    let markdown: String

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        let blocks = MarkdownParser.parse(markdown)

        ScrollView {
            if blocks.isEmpty {
                Text(PasserelleL10n.string(forKey: "editor_markdown_empty"))
                    .passerelleTypography(PasserelleTypography.bodyMedium)
                    .foregroundStyle(colors.onSurfaceVariant)
                    .frame(maxWidth: .infinity)
                    .padding(PasserelleSpacing.lg)
            } else {
                LazyVStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                    ForEach(Array(blocks.enumerated()), id: \.offset) { _, block in
                        blockView(block)
                    }
                }
                .padding(PasserelleSpacing.md)
                .textSelection(.enabled)
            }
        }
        .background(
            colors.surfaceContainerLow,
            in: RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
        )
    }

    @ViewBuilder
    private func blockView(_ block: MarkdownBlock) -> some View {
        switch block {
        case .heading(let level, let inlines):
            VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
                inlineText(inlines)
                    .passerelleTypography(headingToken(for: level))
                    .foregroundStyle(colors.onSurface)
                if level <= 2 {
                    Divider()
                }
            }

        case .paragraph(let inlines):
            inlineText(inlines)
                .passerelleTypography(PasserelleTypography.bodyMedium)
                .foregroundStyle(colors.onSurface)

        case .codeBlock(let language, let code):
            codeBlockView(language: language, code: code)

        case .mermaidDiagram(let source):
            codeBlockView(language: "mermaid", code: source)

        case .blockQuote(let inlines):
            HStack(spacing: PasserelleSpacing.sm) {
                Rectangle()
                    .fill(colors.primary)
                    .frame(width: 3)
                inlineText(inlines)
                    .passerelleTypography(PasserelleTypography.bodyMedium)
                    .foregroundStyle(colors.onSurfaceVariant)
                    .padding(.vertical, PasserelleSpacing.xs)
            }
            .padding(.horizontal, PasserelleSpacing.sm)
            .background(
                colors.surfaceContainer,
                in: RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.extraSmall), style: .continuous)
            )

        case .bulletList(let items):
            VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
                ForEach(Array(items.enumerated()), id: \.offset) { _, item in
                    HStack(alignment: .top, spacing: PasserelleSpacing.xs) {
                        Text("•")
                            .passerelleTypography(PasserelleTypography.bodyMedium)
                            .foregroundStyle(colors.primary)
                        inlineText(item)
                            .passerelleTypography(PasserelleTypography.bodyMedium)
                            .foregroundStyle(colors.onSurface)
                    }
                }
            }

        case .orderedList(let items):
            VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
                ForEach(Array(items.enumerated()), id: \.offset) { _, item in
                    HStack(alignment: .top, spacing: PasserelleSpacing.xs) {
                        Text("\(item.number).")
                            .passerelleTypography(PasserelleTypography.bodyMedium)
                            .foregroundStyle(colors.primary)
                        inlineText(item.inlines)
                            .passerelleTypography(PasserelleTypography.bodyMedium)
                            .foregroundStyle(colors.onSurface)
                    }
                }
            }

        case .taskList(let items):
            VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
                ForEach(Array(items.enumerated()), id: \.offset) { _, item in
                    HStack(alignment: .top, spacing: PasserelleSpacing.xs) {
                        Image(systemName: item.isChecked ? "checkmark.square.fill" : "square")
                            .font(.system(size: 15))
                            .foregroundStyle(item.isChecked ? colors.primary : colors.onSurfaceVariant)
                        inlineText(item.inlines)
                            .passerelleTypography(PasserelleTypography.bodyMedium)
                            .foregroundStyle(item.isChecked ? colors.onSurfaceVariant : colors.onSurface)
                    }
                }
            }

        case .table(let headers, let rows):
            ScrollView(.horizontal, showsIndicators: true) {
                VStack(alignment: .leading, spacing: 0) {
                    HStack(spacing: PasserelleSpacing.md) {
                        ForEach(Array(headers.enumerated()), id: \.offset) { _, cell in
                            inlineText(cell)
                                .passerelleTypography(PasserelleTypography.labelLarge)
                                .foregroundStyle(colors.onSurface)
                                .frame(minWidth: 96, maxWidth: 240, alignment: .leading)
                        }
                    }
                    .padding(PasserelleSpacing.sm)
                    .background(colors.surfaceContainer)

                    ForEach(Array(rows.enumerated()), id: \.offset) { _, row in
                        Divider()
                        HStack(spacing: PasserelleSpacing.md) {
                            ForEach(Array(row.enumerated()), id: \.offset) { _, cell in
                                inlineText(cell)
                                    .passerelleTypography(PasserelleTypography.bodySmall)
                                    .foregroundStyle(colors.onSurface)
                                    .frame(minWidth: 96, maxWidth: 240, alignment: .leading)
                            }
                        }
                        .padding(PasserelleSpacing.sm)
                    }
                }
                .background(colors.surfaceContainerLowest)
                .clipShape(RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous))
            }

        case .thematicBreak:
            Divider()
                .padding(.vertical, PasserelleSpacing.xs)
        }
    }

    private func codeBlockView(language: String?, code: String) -> some View {
        VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
            if let language, !language.isEmpty {
                Text(language)
                    .passerelleTypography(PasserelleTypography.labelSmall)
                    .foregroundStyle(colors.onSurfaceVariant)
            }
            ScrollView(.horizontal, showsIndicators: true) {
                Text(code)
                    .font(.system(.caption, design: .monospaced))
                    .foregroundStyle(colors.onSurface)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .padding(PasserelleSpacing.sm)
        .background(
            colors.surfaceContainerHigh,
            in: RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
        )
    }

    private func inlineText(_ inlines: [MarkdownInline]) -> Text {
        var attributed = AttributedString()
        for node in inlines {
            switch node {
            case .text(let value):
                attributed.append(AttributedString(value))
            case .bold(let value):
                var part = AttributedString(value)
                part.inlinePresentationIntent = .stronglyEmphasized
                attributed.append(part)
            case .italic(let value):
                var part = AttributedString(value)
                part.inlinePresentationIntent = .emphasized
                attributed.append(part)
            case .strikethrough(let value):
                var part = AttributedString(value)
                part.strikethroughStyle = .single
                attributed.append(part)
            case .code(let value):
                var part = AttributedString(" \(value) ")
                part.inlinePresentationIntent = .code
                attributed.append(part)
            case .link(let label, let url):
                var part = AttributedString(label)
                if let parsed = URL(string: url) {
                    part.link = parsed
                }
                part.foregroundColor = colors.primary
                part.underlineStyle = .single
                attributed.append(part)
            }
        }
        return Text(attributed)
    }

    private func headingToken(for level: Int) -> PasserelleTextStyleToken {
        switch level {
        case 1: return PasserelleTypography.headlineSmall
        case 2: return PasserelleTypography.titleLarge
        case 3: return PasserelleTypography.titleMedium
        default: return PasserelleTypography.titleSmall
        }
    }
}

/// Modal text and Markdown viewer/editor sheet with Preview/Edit toggle and optimistic conflict handling.
struct TextEditorSheetView: View {
    let editor: TextEditorState
    let onSetViewMode: (TextEditorViewMode) -> Unit
    let onContentChanged: (String) -> Unit
    let onSave: (Bool) -> Unit
    let onReload: () -> Unit
    let onRequestClose: () -> Unit
    let onDismissDiscard: () -> Unit
    let onForceClose: () -> Unit

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        NavigationStack {
            VStack(spacing: PasserelleSpacing.sm) {
                HStack(spacing: PasserelleSpacing.sm) {
                    if editor.isDirty {
                        PasserelleStatusPill(
                            label: PasserelleL10n.string(forKey: "editor_unsaved_badge"),
                            tone: .primary
                        )
                    }
                    if !editor.isWritable {
                        PasserelleStatusPill(
                            label: PasserelleL10n.string(forKey: "editor_readonly_badge"),
                            tone: .neutral
                        )
                    }
                    Spacer()
                    Text(
                        PasserelleL10n.string(
                            forKey: "editor_character_count",
                            arguments: [Int64(editor.content.count)]
                        )
                    )
                    .passerelleTypography(PasserelleTypography.labelSmall)
                    .foregroundStyle(colors.onSurfaceVariant)
                }

                if editor.isMarkdown && !editor.isLoading {
                    Picker(
                        PasserelleL10n.string(forKey: "editor_mode_preview"),
                        selection: Binding(
                            get: { editor.viewMode },
                            set: onSetViewMode
                        )
                    ) {
                        Text(PasserelleL10n.string(forKey: "editor_mode_preview")).tag(TextEditorViewMode.preview)
                        Text(
                            PasserelleL10n.string(forKey: editor.isWritable ? "editor_mode_edit" : "editor_mode_source")
                        )
                        .tag(TextEditorViewMode.edit)
                    }
                    .pickerStyle(.segmented)
                }

                if editor.hasConflict {
                    VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
                        PasserelleErrorBanner(message: PasserelleL10n.string(forKey: "editor_conflict_banner"))
                        HStack(spacing: PasserelleSpacing.sm) {
                            Button(PasserelleL10n.string(forKey: "action_reload"), action: onReload)
                                .buttonStyle(.bordered)
                            Button(PasserelleL10n.string(forKey: "action_force_overwrite")) {
                                onSave(true)
                            }
                            .buttonStyle(.borderedProminent)
                        }
                    }
                } else if let error = editor.error {
                    PasserelleErrorBanner(message: error.resolveMessage())
                }

                if editor.isLoading {
                    Spacer()
                    ProgressView(PasserelleL10n.string(forKey: "editor_loading"))
                    Spacer()
                } else if editor.isMarkdown && editor.viewMode == .preview {
                    MarkdownPreviewView(markdown: editor.content)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    TextEditor(
                        text: Binding(
                            get: { editor.content },
                            set: onContentChanged
                        )
                    )
                    .font(.system(.body, design: .monospaced))
                    .disabled(!editor.isWritable || editor.isSaving)
                    .scrollContentBackground(.hidden)
                    .padding(PasserelleSpacing.xs)
                    .background(
                        colors.surfaceContainerLowest,
                        in: RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
                    )
                    .overlay {
                        RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
                            .strokeBorder(colors.outlineVariant, lineWidth: 1)
                    }
                }
            }
            .padding(PasserelleSpacing.md)
            .background(colors.background.ignoresSafeArea())
            .navigationTitle(editor.item.name)
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_close"), action: onRequestClose)
                }
                if editor.isWritable {
                    ToolbarItem(placement: .confirmationAction) {
                        Button(PasserelleL10n.string(forKey: "action_save")) {
                            onSave(false)
                        }
                        .disabled(!editor.isDirty || editor.isSaving || editor.isLoading)
                    }
                }
            }
            .alert(
                PasserelleL10n.string(forKey: "editor_discard_title"),
                isPresented: Binding(
                    get: { editor.showDiscardConfirm },
                    set: { isPresented in
                        if !isPresented { onDismissDiscard() }
                    }
                )
            ) {
                Button(PasserelleL10n.string(forKey: "action_discard"), role: .destructive, action: onForceClose)
                Button(PasserelleL10n.string(forKey: "action_cancel"), role: .cancel, action: onDismissDiscard)
            } message: {
                Text(PasserelleL10n.string(forKey: "editor_discard_message"))
            }
        }
    }
}
