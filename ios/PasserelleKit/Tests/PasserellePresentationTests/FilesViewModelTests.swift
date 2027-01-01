import Foundation
import Testing
@testable import PasserelleDomain
@testable import PasserellePresentation

@Suite("FilesViewModel")
@MainActor
struct FilesViewModelTests {
    private func sampleFile(
        name: String,
        path: String? = nil,
        isDirectory: Bool = false,
        sizeBytes: Int64? = 128,
        mimeType: String? = "text/plain",
        isWritable: Bool = true
    ) -> FileItem {
        FileItem(
            name: name,
            path: path ?? name,
            isDirectory: isDirectory,
            sizeBytes: sizeBytes,
            modifiedAt: Date(timeIntervalSince1970: 1_766_145_600),
            mimeType: mimeType,
            hasThumbnail: false,
            activeShareCount: 0,
            isWritable: isWritable
        )
    }

    private func makeViewModel(
        fileRepo: PresentationFakeFileRepository = PresentationFakeFileRepository(),
        shareRepo: PresentationFakeShareRepository = PresentationFakeShareRepository(),
        rootRepo: PresentationFakeRootFolderRepository = PresentationFakeRootFolderRepository(),
        fileRequestRepo: PresentationFakeFileRequestRepository = PresentationFakeFileRequestRepository(),
        platformActions: PresentationFakePlatformActions = PresentationFakePlatformActions()
    ) -> FilesViewModel {
        FilesViewModel(
            browseDirectoryUseCase: BrowseDirectoryUseCase(fileRepository: fileRepo),
            searchFilesUseCase: SearchFilesUseCase(fileRepository: fileRepo),
            createShareUseCase: CreateShareUseCase(shareRepository: shareRepo),
            getSharesUseCase: GetSharesUseCase(shareRepository: shareRepo),
            observeSharesUseCase: ObserveSharesUseCase(shareRepository: shareRepo),
            getShareQrSvgUseCase: GetShareQrSvgUseCase(shareRepository: shareRepo),
            fileRepository: fileRepo,
            platformActions: platformActions,
            getCachedRootDirectoryUseCase: GetCachedRootDirectoryUseCase(fileRepository: fileRepo),
            getCachedDirectoryUseCase: GetCachedDirectoryUseCase(fileRepository: fileRepo),
            observeRootFoldersUseCase: ObserveRootFoldersUseCase(rootFolderRepository: rootRepo),
            getRootFoldersUseCase: GetRootFoldersUseCase(rootFolderRepository: rootRepo),
            renameFileUseCase: RenameFileUseCase(fileRepository: fileRepo),
            previewDeleteFilesUseCase: PreviewDeleteFilesUseCase(fileRepository: fileRepo),
            deleteFilesUseCase: DeleteFilesUseCase(fileRepository: fileRepo),
            copyFilesUseCase: CopyFilesUseCase(fileRepository: fileRepo),
            moveFilesUseCase: MoveFilesUseCase(fileRepository: fileRepo),
            createFolderUseCase: CreateFolderUseCase(fileRepository: fileRepo),
            uploadFilesToFolderUseCase: UploadFilesToFolderUseCase(fileRepository: fileRepo),
            readTextFileUseCase: ReadTextFileUseCase(fileRepository: fileRepo),
            saveTextFileUseCase: SaveTextFileUseCase(fileRepository: fileRepo),
            createCollectionShareUseCase: CreateCollectionShareUseCase(shareRepository: shareRepo),
            createFileRequestUseCase: CreateFileRequestUseCase(repository: fileRequestRepo)
        )
    }

    @Test("Browse loads entries and sort toggles option and direction")
    func browseAndSort() async {
        let fileRepo = PresentationFakeFileRepository()
        fileRepo.directoriesByPath[""] = DirectoryContent(
            currentPath: "",
            parentPath: nil,
            breadcrumbs: [Breadcrumb(name: "Racine", path: "")],
            entries: [
                sampleFile(name: "zeta.txt", sizeBytes: 10),
                sampleFile(name: "alpha.txt", sizeBytes: 500),
            ]
        )
        let vm = makeViewModel(fileRepo: fileRepo)
        await awaitCondition { vm.state.entries.count == 2 && !vm.state.isLoading }

        #expect(vm.state.entries.map(\.name) == ["alpha.txt", "zeta.txt"])

        vm.onSortSelected(.size)
        await awaitCondition { vm.state.sortOption == .size && !vm.state.isLoading }
        #expect(vm.state.sortDirection == .asc)
        #expect(vm.state.entries.map(\.name) == ["zeta.txt", "alpha.txt"])

        vm.onSortSelected(.size)
        await awaitCondition { vm.state.sortDirection == .desc && !vm.state.isLoading }
        #expect(vm.state.entries.map(\.name) == ["alpha.txt", "zeta.txt"])
    }

    @Test("Search filters entries and clearSearch returns to directory browse")
    func searchAndClear() async {
        let fileRepo = PresentationFakeFileRepository()
        let report = sampleFile(name: "report.pdf", path: "Docs/report.pdf", mimeType: "application/pdf")
        fileRepo.directoriesByPath[""] = DirectoryContent(
            currentPath: "",
            parentPath: nil,
            breadcrumbs: [Breadcrumb(name: "Racine", path: "")],
            entries: [sampleFile(name: "Docs", isDirectory: true, sizeBytes: nil)]
        )
        fileRepo.searchEntries = [report]
        let vm = makeViewModel(fileRepo: fileRepo)
        await awaitCondition { vm.state.entries.count == 1 && !vm.state.isLoading }

        vm.onSearchQueryChanged("report")
        await awaitCondition { vm.state.isSearchActive && vm.state.entries.count == 1 && vm.state.entries.first?.name == "report.pdf" }
        #expect(vm.state.searchTotalCount == 1)

        vm.onClearSearch()
        await awaitCondition { !vm.state.isSearchActive && vm.state.entries.first?.name == "Docs" }
        #expect(vm.state.searchQuery.isEmpty)
    }

    @Test("Creating share updates inspector shares reactively")
    func createShareUpdatesInspectorReactively() async {
        let fileRepo = PresentationFakeFileRepository()
        let shareRepo = PresentationFakeShareRepository()
        let readme = sampleFile(name: "README.md", path: "README.md", mimeType: "text/markdown")
        fileRepo.directoriesByPath[""] = DirectoryContent(
            currentPath: "",
            parentPath: nil,
            breadcrumbs: [Breadcrumb(name: "Racine", path: "")],
            entries: [readme]
        )
        let vm = makeViewModel(fileRepo: fileRepo, shareRepo: shareRepo)
        await awaitCondition { vm.state.entries.count == 1 && !vm.state.isLoading }

        vm.onInspectItem(readme)
        vm.onCustomSlugChanged("docs-readme")
        vm.createShare()

        await awaitCondition {
            vm.state.lastCreatedShare?.slug == "docs-readme" &&
                vm.state.selectedItemShares.contains(where: { $0.slug == "docs-readme" })
        }
        #expect(vm.state.selectedItem?.activeShareCount == 1)
        #expect(vm.state.entries.first?.activeShareCount == 1)
    }

    @Test("Rename, create folder, and delete invoke use cases and clear dialogs")
    func renameCreateFolderAndDelete() async {
        let fileRepo = PresentationFakeFileRepository()
        let note = sampleFile(name: "note.txt", path: "note.txt")
        fileRepo.directoriesByPath[""] = DirectoryContent(
            currentPath: "",
            parentPath: nil,
            breadcrumbs: [Breadcrumb(name: "Racine", path: "")],
            entries: [note]
        )
        let vm = makeViewModel(fileRepo: fileRepo)
        await awaitCondition { vm.state.entries.count == 1 && !vm.state.isLoading }

        vm.openCreateFolderDialog()
        vm.onCreateFolderNameChanged("Archive")
        vm.confirmCreateFolder()
        await awaitCondition { vm.state.createFolderDialog == nil && fileRepo.lastCreateDirCall != nil }
        #expect(fileRepo.lastCreateDirCall?.name == "Archive")

        vm.openRenameDialog(for: note)
        vm.onRenameNameChanged("renamed.txt")
        vm.confirmRename()
        await awaitCondition { vm.state.renameDialog == nil && fileRepo.lastRenameCall != nil }
        #expect(fileRepo.lastRenameCall?.newName == "renamed.txt")

        vm.openDeleteDialog(for: [note])
        await awaitCondition { vm.state.deleteDialog?.isLoadingPreview == false }
        #expect(vm.state.deleteDialog?.affectedShareCount == 1)

        vm.confirmDelete()
        await awaitCondition { vm.state.deleteDialog == nil && fileRepo.lastDeletePaths == ["note.txt"] }
        #expect(fileRepo.lastDeletePaths == ["note.txt"])
    }

    @Test("Text editor tracks dirty state, saves, and flags conflicts")
    func textEditorDirtySaveAndConflict() async {
        let fileRepo = PresentationFakeFileRepository()
        let md = sampleFile(name: "guide.md", path: "guide.md", mimeType: "text/markdown")
        let vm = makeViewModel(fileRepo: fileRepo)
        await awaitCondition { !vm.state.isLoading }

        vm.openTextEditor(for: md)
        await awaitCondition { vm.state.textEditor?.isLoading == false }
        #expect(vm.state.textEditor?.isMarkdown == true)
        #expect(vm.state.textEditor?.viewMode == .preview)
        #expect(vm.state.textEditor?.isDirty == false)

        vm.setTextEditorViewMode(.edit)
        vm.onTextEditorContentChanged("updated content")
        #expect(vm.state.textEditor?.isDirty == true)

        vm.requestCloseTextEditor()
        #expect(vm.state.textEditor?.showDiscardConfirm == true)
        vm.dismissDiscardTextEditorConfirm()
        #expect(vm.state.textEditor?.showDiscardConfirm == false)

        fileRepo.nextWriteTextError = .conflict(message: "Modified remotely")
        vm.saveTextEditor()
        await awaitCondition { vm.state.textEditor?.isSaving == false && vm.state.textEditor?.hasConflict == true }
        #expect(vm.state.textEditor?.error == UiError(key: .conflict))

        fileRepo.nextWriteTextError = nil
        vm.saveTextEditor(forceOverwrite: true)
        await awaitCondition { vm.state.textEditor?.isSaving == false && vm.state.textEditor?.hasConflict == false }
        #expect(vm.state.textEditor?.isDirty == false)
    }

    @Test("File helper functions classify text, markdown, previewable files, and parent paths")
    func helperFunctions() {
        let md = sampleFile(name: "README.md", mimeType: nil)
        let swiftFile = sampleFile(name: "App.swift", mimeType: nil)
        let img = sampleFile(name: "photo.webp", mimeType: "image/webp")
        let dir = sampleFile(name: "folder", isDirectory: true, sizeBytes: nil, mimeType: nil)

        #expect(isMarkdownFile(md) == true)
        #expect(isEditableTextFile(md) == true)
        #expect(isEditableTextFile(swiftFile) == true)
        #expect(isEditableTextFile(img) == false)
        #expect(isEditableTextFile(dir) == false)

        #expect(isPreviewableFile(img) == true)
        #expect(isPreviewableFile(swiftFile) == false)
        #expect(isPreviewableFile(dir) == false)

        #expect(resolveParentPath(currentPath: "", parentPath: nil, breadcrumbs: []) == nil)
        #expect(resolveParentPath(currentPath: "a/b/c", parentPath: nil, breadcrumbs: []) == "a/b")
        #expect(
            resolveParentPath(
                currentPath: "a/b",
                parentPath: nil,
                breadcrumbs: [Breadcrumb(name: "Racine", path: ""), Breadcrumb(name: "a", path: "a"), Breadcrumb(name: "b", path: "a/b")]
            ) == "a"
        )
    }
}
