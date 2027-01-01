import Foundation
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserelleDomain
import PasserellePresentation
import SwiftUI
import UniformTypeIdentifiers

/// Adaptive Apple Files-inspired File Explorer supporting iPhone Compact, iPhone Duo Unfolded
/// (hinge-safe split), and iPad Expanded (`NavigationSplitView` + `.inspector`), with native
/// `.searchable`, Liquid Glass toolbar, `.insetGrouped` list, swipe actions, and upload support.
struct FilesView: View {
    @Bindable var viewModel: FilesViewModel
    let layout: PasserelleAdaptiveLayout
    let searchFocusTrigger: Int

    @Environment(\.passerelleColors) private var colors
    @State private var isSearchPresented = false
    @State private var isImporterPresented = false
    @State private var eventBannerMessage: String?

    var body: some View {
        let state = viewModel.state
        let searchBinding = Binding<String>(
            get: { state.searchQuery },
            set: { viewModel.onSearchQueryChanged($0) }
        )
        let searchPrompt = PasserelleL10n.string(forKey: "files_search_placeholder")

        Group {
            if layout.deviceClass == .iPhoneDuoUnfolded {
                HStack(spacing: CGFloat(layout.duoHingeGutter)) {
                    mainExplorerPane(state: state)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)

                    duoSecondaryPane(state: state)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            } else {
                mainExplorerPane(state: state)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .background(colors.systemGroupedBackground.ignoresSafeArea())
        .navigationTitle(currentNavigationTitle(state: state))
        #if os(iOS)
        .navigationBarTitleDisplayMode(layout.deviceClass == .iPhoneCompact ? .large : .inline)
        #endif
        .searchable(
            text: searchBinding,
            isPresented: $isSearchPresented,
            prompt: searchPrompt
        )
        .toolbar {
            #if os(iOS)
            ToolbarItemGroup(placement: .topBarTrailing) {
                toolbarButtons(state: state)
            }
            #else
            ToolbarItemGroup(placement: .primaryAction) {
                toolbarButtons(state: state)
            }
            #endif
        }
        .onChange(of: searchFocusTrigger) { _, _ in
            isSearchPresented = true
        }
        .onChange(of: isSearchPresented) { _, presented in
            if !presented && state.isSearchActive {
                viewModel.onClearSearch()
            }
        }
        .fileImporter(
            isPresented: $isImporterPresented,
            allowedContentTypes: [.item],
            allowsMultipleSelection: true
        ) { result in
            handleFileImportResult(result)
        }
        .onDrop(
            of: [UTType.fileURL, UTType.data],
            isTargeted: Binding(
                get: { state.isDragOver },
                set: { viewModel.onDragOverChanged($0) }
            )
        ) { providers in
            handleDrop(providers: providers)
        }
        .overlay {
            if state.isDragOver {
                dropOverlay
            }
        }
        .sheet(
            isPresented: Binding(
                get: { layout.deviceClass == .iPhoneCompact && state.selectedItem != nil },
                set: { if !$0 { viewModel.onDismissSelection() } }
            )
        ) {
            if let item = state.selectedItem {
                FileInspectorPanel(
                    item: item,
                    state: state,
                    onClose: { viewModel.onDismissSelection() },
                    onQuickShare: { viewModel.createQuickShareAndTriggerNativeShare(for: item) },
                    onCopyLink: { viewModel.copyLink($0) },
                    onShareLink: { viewModel.shareLink($0) },
                    onOpenQr: { viewModel.openQrModal(for: $0) },
                    onExpiryChanged: { viewModel.onExpiryPresetChanged($0) },
                    onQuotaChanged: { viewModel.onQuotaPresetChanged($0) },
                    onCustomQuotaChanged: { viewModel.onCustomQuotaChanged($0) },
                    onPasswordChanged: { viewModel.onSharePasswordChanged($0) },
                    onCustomSlugChanged: { viewModel.onCustomSlugChanged($0) },
                    onAllowFolderBrowseChanged: { viewModel.onAllowFolderBrowseChanged($0) },
                    onCreateShare: { viewModel.createShare() },
                    onDownload: { viewModel.downloadDirect(item) },
                    onPreview: { viewModel.openFilePreview(for: item) },
                    onOpenEditor: { viewModel.openTextEditor(for: item) },
                    onRename: { viewModel.openRenameDialog(for: item) },
                    onDelete: { viewModel.openDeleteDialog(for: [item]) },
                    onOpenParentFolder: { viewModel.openParentFolder(for: item) },
                    onCreateFileRequest: { viewModel.openFileRequestDialog(for: item) }
                )
            }
        }
        .modifier(FileDialogsModifier(viewModel: viewModel))
        .task(id: ObjectIdentifier(viewModel)) {
            for await event in viewModel.events {
                switch event {
                case .showMessage(let type, let count, let secondaryCount):
                    eventBannerMessage = resolveEventMessage(type: type, count: count, secondaryCount: secondaryCount)
                    try? await Task.sleep(nanoseconds: 2_600_000_000)
                    if !Task.isCancelled {
                        eventBannerMessage = nil
                    }
                case .openUrl(let url):
                    #if canImport(UIKit)
                    if let parsed = URL(string: url) {
                        _ = await UIApplication.shared.open(parsed)
                    }
                    #else
                    _ = url
                    #endif
                }
            }
        }
    }

    private func currentNavigationTitle(state: FilesUiState) -> String {
        if state.isSearchActive {
            return PasserelleL10n.string(forKey: "nav_files")
        }
        if let last = state.breadcrumbs.last, !last.path.isEmpty {
            return last.name
        }
        return PasserelleL10n.string(forKey: "nav_files")
    }

    @ViewBuilder
    private func toolbarButtons(state: FilesUiState) -> some View {
        Button {
            viewModel.onToggleViewMode()
        } label: {
            Image(systemName: state.viewMode == .list ? "square.grid.2x2" : "list.bullet")
        }
        .accessibilityLabel(
            PasserelleL10n.string(forKey: state.viewMode == .list ? "files_view_grid" : "files_view_list")
        )

        Menu {
            sortMenuButton(option: .name, key: "files_sort_name", state: state)
            sortMenuButton(option: .size, key: "files_sort_size", state: state)
            sortMenuButton(option: .modifiedAt, key: "files_sort_date", state: state)
        } label: {
            Image(systemName: "arrow.up.arrow.down")
        }
        .accessibilityLabel(PasserelleL10n.string(forKey: "files_sort_name"))

        Menu {
            if state.isCurrentDirectoryWritable && !state.isSearchActive {
                Button {
                    viewModel.openCreateFolderDialog()
                } label: {
                    Label(PasserelleL10n.string(forKey: "action_new_folder"), systemImage: "folder.badge.plus")
                }

                Button {
                    isImporterPresented = true
                } label: {
                    Label(PasserelleL10n.string(forKey: "action_upload_files"), systemImage: "arrow.up.doc")
                }

                Divider()
            }

            Button {
                viewModel.onToggleShowHidden()
            } label: {
                Label(
                    PasserelleL10n.string(forKey: "files_show_hidden"),
                    systemImage: state.showHidden ? "eye.fill" : "eye.slash"
                )
            }

            Button {
                if state.isSelectionMode {
                    viewModel.clearSelection()
                } else {
                    viewModel.enterSelectionMode()
                }
            } label: {
                Label(
                    PasserelleL10n.string(forKey: state.isSelectionMode ? "action_cancel_selection" : "action_select"),
                    systemImage: state.isSelectionMode ? "xmark.circle" : "checkmark.circle"
                )
            }
        } label: {
            Image(systemName: "ellipsis.circle")
        }
        .accessibilityLabel(PasserelleL10n.string(forKey: "action_more_options"))
    }

    @ViewBuilder
    private func mainExplorerPane(state: FilesUiState) -> some View {
        VStack(spacing: PasserelleSpacing.xs) {
            if state.isSelectionMode {
                selectionActionBar(state: state)
                    .padding(.horizontal, PasserelleSpacing.md)
                    .padding(.top, PasserelleSpacing.xs)
            }

            if state.isSearchActive {
                searchFiltersBar(state: state)
                    .padding(.top, PasserelleSpacing.xs)
            } else if state.breadcrumbs.count > 1 || state.showReadOnlyDirectoryNotice {
                breadcrumbsBar(state: state)
                    .padding(.top, PasserelleSpacing.xs)
            }

            if let upload = state.uploadProgress {
                PasserelleProgressPill(
                    label: PasserelleL10n.string(
                        forKey: "upload_progress_label",
                        arguments: [Int64(upload.completedFiles + 1), Int64(upload.totalFiles), upload.currentFileName]
                    ),
                    progress: upload.fraction
                )
                .padding(.horizontal, PasserelleSpacing.md)
            }

            if let eventBannerMessage {
                PasserelleStatusPill(label: eventBannerMessage, tone: .active, leadingDot: true)
                    .padding(.horizontal, PasserelleSpacing.md)
            }

            if state.isLoadingIndicatorVisible && !state.isPullToRefreshVisible {
                ProgressView()
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, PasserelleSpacing.xs)
            }

            entriesContent(state: state)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    @ViewBuilder
    private func duoSecondaryPane(state: FilesUiState) -> some View {
        if let item = state.selectedItem {
            FileInspectorPanel(
                item: item,
                state: state,
                onClose: { viewModel.onDismissSelection() },
                onQuickShare: { viewModel.createQuickShareAndTriggerNativeShare(for: item) },
                onCopyLink: { viewModel.copyLink($0) },
                onShareLink: { viewModel.shareLink($0) },
                onOpenQr: { viewModel.openQrModal(for: $0) },
                onExpiryChanged: { viewModel.onExpiryPresetChanged($0) },
                onQuotaChanged: { viewModel.onQuotaPresetChanged($0) },
                onCustomQuotaChanged: { viewModel.onCustomQuotaChanged($0) },
                onPasswordChanged: { viewModel.onSharePasswordChanged($0) },
                onCustomSlugChanged: { viewModel.onCustomSlugChanged($0) },
                onAllowFolderBrowseChanged: { viewModel.onAllowFolderBrowseChanged($0) },
                onCreateShare: { viewModel.createShare() },
                onDownload: { viewModel.downloadDirect(item) },
                onPreview: { viewModel.openFilePreview(for: item) },
                onOpenEditor: { viewModel.openTextEditor(for: item) },
                onRename: { viewModel.openRenameDialog(for: item) },
                onDelete: { viewModel.openDeleteDialog(for: [item]) },
                onOpenParentFolder: { viewModel.openParentFolder(for: item) },
                onCreateFileRequest: { viewModel.openFileRequestDialog(for: item) }
            )
        } else {
            PasserelleEmptyStateView(
                systemName: "sidebar.right",
                title: PasserelleL10n.string(forKey: "files_select_hint")
            )
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    private func sortMenuButton(option: SortOption, key: String, state: FilesUiState) -> some View {
        Button {
            viewModel.onSortSelected(option)
        } label: {
            if state.sortOption == option {
                Label(
                    PasserelleL10n.string(forKey: key),
                    systemImage: state.sortDirection == .asc ? "chevron.up" : "chevron.down"
                )
            } else {
                Text(PasserelleL10n.string(forKey: key))
            }
        }
    }

    private func selectionActionBar(state: FilesUiState) -> some View {
        PasserelleGlassContainer(spacing: 8) {
            HStack(spacing: PasserelleSpacing.sm) {
                Text(
                    PasserelleL10n.string(
                        forKey: "selection_count",
                        arguments: [Int64(state.selectedPaths.count)]
                    )
                )
                .passerelleTypography(PasserelleTypography.labelLarge)
                .foregroundStyle(colors.onSurface)

                Spacer()

                Button(PasserelleL10n.string(forKey: "action_select_all")) {
                    viewModel.selectAll()
                }
                .buttonStyle(.borderless)
                .tint(colors.primary)

                if !state.selectedPaths.isEmpty {
                    Button {
                        viewModel.openCollectionShareDialog()
                    } label: {
                        Image(systemName: "square.and.arrow.up")
                    }
                    .accessibilityLabel(PasserelleL10n.string(forKey: "action_share_selection"))
                }

                if state.canCopySelected {
                    Button {
                        viewModel.openCopyPicker(for: state.selectedEntries)
                    } label: {
                        Image(systemName: "doc.on.doc")
                    }
                    .accessibilityLabel(PasserelleL10n.string(forKey: "action_copy"))
                }

                if state.canMoveSelected {
                    Button {
                        viewModel.openMovePicker(for: state.selectedEntries)
                    } label: {
                        Image(systemName: "folder")
                    }
                    .accessibilityLabel(PasserelleL10n.string(forKey: "action_move"))
                }

                if state.canDeleteSelected {
                    Button(role: .destructive) {
                        viewModel.openDeleteDialog(for: state.selectedEntries)
                    } label: {
                        Image(systemName: "trash")
                    }
                    .accessibilityLabel(PasserelleL10n.string(forKey: "action_delete"))
                }

                Button {
                    viewModel.clearSelection()
                } label: {
                    Image(systemName: "xmark")
                }
                .accessibilityLabel(PasserelleL10n.string(forKey: "action_cancel_selection"))
            }
            .padding(.horizontal, PasserelleSpacing.md)
            .padding(.vertical, PasserelleSpacing.sm)
            .passerelleGlassCapsule(prominence: .tintedPrimary)
        }
    }

    private func breadcrumbsBar(state: FilesUiState) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            PasserelleGlassContainer(spacing: 6) {
                HStack(spacing: 6) {
                    if state.breadcrumbs.count > 1 {
                        ForEach(state.breadcrumbs, id: \.path) { crumb in
                            PasserelleFilterPill(
                                label: crumb.path.isEmpty ? PasserelleL10n.string(forKey: "files_root_label") : crumb.name,
                                selected: crumb.path == state.currentPath
                            ) {
                                if state.isSelectionMode {
                                    viewModel.clearSelection()
                                }
                                viewModel.loadDirectory(path: crumb.path)
                            }
                        }
                    }

                    if state.showReadOnlyDirectoryNotice {
                        PasserelleReadOnlyPill(
                            label: PasserelleL10n.string(forKey: "settings_root_readonly_label")
                        )
                    }
                }
                .padding(.horizontal, PasserelleSpacing.md)
                .padding(.vertical, 2)
            }
        }
    }

    private func searchFiltersBar(state: FilesUiState) -> some View {
        VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
            ScrollView(.horizontal, showsIndicators: false) {
                PasserelleGlassContainer(spacing: 6) {
                    HStack(spacing: 6) {
                        PasserelleFilterPill(
                            label: PasserelleL10n.string(
                                forKey: state.searchAllRoots ? "files_search_scope_all" : "files_search_scope_current"
                            ),
                            selected: state.searchAllRoots,
                            leadingSystemImage: "globe"
                        ) {
                            viewModel.onToggleSearchScope()
                        }

                        PasserelleFilterPill(
                            label: PasserelleL10n.string(forKey: "files_search_category_all"),
                            selected: state.searchCategory == nil
                        ) {
                            viewModel.onSearchCategorySelected(nil)
                        }

                        ForEach(FileCategory.allCases, id: \.self) { category in
                            PasserelleFilterPill(
                                label: categoryLabel(category),
                                selected: state.searchCategory == category
                            ) {
                                viewModel.onSearchCategorySelected(category)
                            }
                        }
                    }
                    .padding(.horizontal, PasserelleSpacing.md)
                }
            }

            Text(
                state.searchTruncated
                    ? PasserelleL10n.string(
                        forKey: "files_search_results_truncated",
                        arguments: [Int64(state.entries.count), Int64(state.searchTotalCount)]
                    )
                    : (state.entries.count == 1
                        ? PasserelleL10n.string(forKey: "files_search_results_single")
                        : PasserelleL10n.string(
                            forKey: "files_search_results_count",
                            arguments: [Int64(state.entries.count)]
                        ))
            )
            .passerelleTypography(PasserelleTypography.labelSmall)
            .foregroundStyle(colors.onSurfaceVariant)
            .padding(.horizontal, PasserelleSpacing.md)
        }
    }

    @ViewBuilder
    private func entriesContent(state: FilesUiState) -> some View {
        if let error = state.error, state.entries.isEmpty {
            VStack(spacing: PasserelleSpacing.md) {
                PasserelleErrorBanner(message: error.resolveMessage())
                Button(PasserelleL10n.string(forKey: "action_retry")) {
                    viewModel.refresh()
                }
                .passerelleProminentGlassButton(tint: colors.primary)
            }
            .padding(PasserelleSpacing.lg)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if !state.isLoading && state.entries.isEmpty {
            PasserelleEmptyStateView(
                systemName: state.isSearchActive ? "magnifyingglass" : "folder",
                title: state.isSearchActive
                    ? PasserelleL10n.string(forKey: "files_empty_search", arguments: [state.searchQuery])
                    : PasserelleL10n.string(forKey: "files_empty_folder")
            )
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if state.viewMode == .list {
            List {
                Section {
                    ForEach(state.entries, id: \.path) { item in
                        rowView(for: item, state: state)
                    }
                } footer: {
                    Text(
                        state.entries.count == 1
                            ? PasserelleL10n.string(forKey: "files_item_count_single")
                            : PasserelleL10n.string(forKey: "files_item_count", arguments: [Int64(state.entries.count)])
                    )
                    .passerelleTypography(PasserelleTypography.labelSmall)
                    .foregroundStyle(colors.onSurfaceVariant)
                }
            }
            .listStyle(.insetGrouped)
            .scrollContentBackground(.hidden)
            .background(colors.systemGroupedBackground)
            .refreshable {
                viewModel.refresh(fromPullToRefresh: true)
            }
        } else {
            ScrollView {
                let columns = Array(
                    repeating: GridItem(.flexible(), spacing: PasserelleSpacing.md),
                    count: max(2, layout.fileGridColumns)
                )
                LazyVGrid(columns: columns, spacing: PasserelleSpacing.md) {
                    ForEach(state.entries, id: \.path) { item in
                        gridCardView(for: item, state: state)
                    }
                }
                .padding(.horizontal, PasserelleSpacing.md)
                .padding(.vertical, PasserelleSpacing.sm)
                .padding(.bottom, PasserelleSpacing.xl)
            }
            .refreshable {
                viewModel.refresh(fromPullToRefresh: true)
            }
        }
    }

    private func rowView(for item: FileItem, state: FilesUiState) -> some View {
        FileListRowView(
            item: item,
            thumbnailData: state.thumbnails[item.path],
            isSelected: state.selectedItem?.path == item.path,
            isSelectionMode: state.isSelectionMode,
            isMultiSelected: state.selectedPaths.contains(item.path),
            canRename: state.canRenameItem(item),
            canCopy: state.canCopyItem(item),
            canMove: state.canMoveItem(item),
            canDelete: state.canDeleteItem(item),
            onTap: { viewModel.onItemClicked(item) },
            onLongPressSelect: { viewModel.enterSelectionMode(initialItem: item) },
            onInspect: { viewModel.onInspectItem(item) },
            onQuickShare: { viewModel.createQuickShareAndTriggerNativeShare(for: item) },
            onDownload: { viewModel.downloadDirect(item) },
            onPreview: { viewModel.openFilePreview(for: item) },
            onOpenEditor: { viewModel.openTextEditor(for: item) },
            onRename: { viewModel.openRenameDialog(for: item) },
            onCopy: { viewModel.openCopyPicker(for: [item]) },
            onMove: { viewModel.openMovePicker(for: [item]) },
            onCreateFileRequest: { viewModel.openFileRequestDialog(for: item) },
            onDelete: { viewModel.openDeleteDialog(for: [item]) }
        )
    }

    private func gridCardView(for item: FileItem, state: FilesUiState) -> some View {
        FileGridCardView(
            item: item,
            thumbnailData: state.thumbnails[item.path],
            isSelected: state.selectedItem?.path == item.path,
            isSelectionMode: state.isSelectionMode,
            isMultiSelected: state.selectedPaths.contains(item.path),
            canRename: state.canRenameItem(item),
            canCopy: state.canCopyItem(item),
            canMove: state.canMoveItem(item),
            canDelete: state.canDeleteItem(item),
            onTap: { viewModel.onItemClicked(item) },
            onLongPressSelect: { viewModel.enterSelectionMode(initialItem: item) },
            onInspect: { viewModel.onInspectItem(item) },
            onQuickShare: { viewModel.createQuickShareAndTriggerNativeShare(for: item) },
            onDownload: { viewModel.downloadDirect(item) },
            onPreview: { viewModel.openFilePreview(for: item) },
            onOpenEditor: { viewModel.openTextEditor(for: item) },
            onRename: { viewModel.openRenameDialog(for: item) },
            onCopy: { viewModel.openCopyPicker(for: [item]) },
            onMove: { viewModel.openMovePicker(for: [item]) },
            onCreateFileRequest: { viewModel.openFileRequestDialog(for: item) },
            onDelete: { viewModel.openDeleteDialog(for: [item]) }
        )
    }

    private var dropOverlay: some View {
        VStack(spacing: PasserelleSpacing.md) {
            Image(systemName: "arrow.down.doc.fill")
                .font(.system(size: 36, weight: .medium))
                .foregroundStyle(colors.primary)
            Text(PasserelleL10n.string(forKey: "upload_drop_hint"))
                .passerelleTypography(PasserelleTypography.titleMedium)
                .foregroundStyle(colors.onSurface)
        }
        .padding(PasserelleSpacing.xl)
        .passerelleGlassSurface(prominence: .tintedPrimary, cornerRadius: CGFloat(PasserelleShapes.extraLarge))
    }

    private func categoryLabel(_ category: FileCategory) -> String {
        switch category {
        case .folder: return PasserelleL10n.string(forKey: "files_search_category_folder")
        case .image: return PasserelleL10n.string(forKey: "files_search_category_image")
        case .video: return PasserelleL10n.string(forKey: "files_search_category_video")
        case .audio: return PasserelleL10n.string(forKey: "files_search_category_audio")
        case .document: return PasserelleL10n.string(forKey: "files_search_category_document")
        case .archive: return PasserelleL10n.string(forKey: "files_search_category_archive")
        }
    }

    private func handleFileImportResult(_ result: Result<[URL], Error>) {
        guard case .success(let urls) = result else { return }
        var picked: [PickedFile] = []
        for url in urls {
            let scoped = url.startAccessingSecurityScopedResource()
            defer {
                if scoped { url.stopAccessingSecurityScopedResource() }
            }
            if let data = try? Data(contentsOf: url) {
                let mimeType = UTType(filenameExtension: url.pathExtension)?.preferredMIMEType
                picked.append(PickedFile(name: url.lastPathComponent, mimeType: mimeType, bytes: data))
            }
        }
        if !picked.isEmpty {
            viewModel.uploadFiles(picked)
        }
    }

    private func handleDrop(providers: [NSItemProvider]) -> Bool {
        guard viewModel.state.isCurrentDirectoryWritable, !viewModel.state.isSearchActive else {
            return false
        }
        for provider in providers where provider.hasItemConformingToTypeIdentifier(UTType.fileURL.identifier) {
            provider.loadItem(forTypeIdentifier: UTType.fileURL.identifier, options: nil) { item, _ in
                guard let urlData = item as? Data,
                      let url = URL(dataRepresentation: urlData, relativeTo: nil) else {
                    return
                }
                let scoped = url.startAccessingSecurityScopedResource()
                defer {
                    if scoped { url.stopAccessingSecurityScopedResource() }
                }
                guard let data = try? Data(contentsOf: url) else { return }
                let mime = UTType(filenameExtension: url.pathExtension)?.preferredMIMEType
                let file = PickedFile(name: url.lastPathComponent, mimeType: mime, bytes: data)
                Task { @MainActor in
                    viewModel.uploadFiles([file])
                }
            }
        }
        return !providers.isEmpty
    }

    private func resolveEventMessage(type: FilesEvent.MessageType, count: Int, secondaryCount: Int) -> String {
        switch type {
        case .linkCopied:
            return PasserelleL10n.string(forKey: "snackbar_link_copied")
        case .shareCreated:
            return PasserelleL10n.string(forKey: "snackbar_share_created")
        case .collectionCreated:
            return PasserelleL10n.string(forKey: "snackbar_collection_created")
        case .requestCreated:
            return PasserelleL10n.string(forKey: "snackbar_request_created")
        case .fileRenamed:
            return secondaryCount > 0
                ? PasserelleL10n.string(forKey: "snackbar_file_renamed_shares_updated", arguments: [Int64(secondaryCount)])
                : PasserelleL10n.string(forKey: "snackbar_file_renamed")
        case .filesDeleted:
            if secondaryCount > 0 {
                return PasserelleL10n.string(
                    forKey: "snackbar_files_deleted_shares_revoked",
                    arguments: [Int64(count), Int64(secondaryCount)]
                )
            }
            return count == 1
                ? PasserelleL10n.string(forKey: "snackbar_files_deleted_single")
                : PasserelleL10n.string(forKey: "snackbar_files_deleted_plural", arguments: [Int64(count)])
        case .filesCopied:
            return count == 1
                ? PasserelleL10n.string(forKey: "snackbar_files_copied_single")
                : PasserelleL10n.string(forKey: "snackbar_files_copied_plural", arguments: [Int64(count)])
        case .filesMoved:
            if secondaryCount > 0 {
                return PasserelleL10n.string(
                    forKey: "snackbar_files_moved_shares_updated",
                    arguments: [Int64(count), Int64(secondaryCount)]
                )
            }
            return count == 1
                ? PasserelleL10n.string(forKey: "snackbar_files_moved_single")
                : PasserelleL10n.string(forKey: "snackbar_files_moved_plural", arguments: [Int64(count)])
        case .folderCreated:
            return PasserelleL10n.string(forKey: "snackbar_folder_created")
        case .filesUploaded:
            return count == 1
                ? PasserelleL10n.string(forKey: "snackbar_files_uploaded_single")
                : PasserelleL10n.string(forKey: "snackbar_files_uploaded_plural", arguments: [Int64(count)])
        case .fileSaved:
            return PasserelleL10n.string(forKey: "snackbar_file_saved")
        }
    }
}
