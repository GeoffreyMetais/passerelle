import Foundation
import Testing
@testable import PasserelleDomain
@testable import PasserellePresentation

@Suite("SharesViewModel")
@MainActor
struct SharesViewModelTests {
    private func sampleShare(
        id: String,
        slug: String,
        targetName: String,
        isActive: Bool = true,
        isRevoked: Bool = false
    ) -> ShareLink {
        ShareLink(
            id: id,
            slug: slug,
            publicUrl: "https://files.example.com/\(slug)",
            directDownloadUrl: "https://files.example.com/d/\(slug)",
            targetName: targetName,
            relativePath: targetName,
            isDirectory: false,
            hasPassword: false,
            expiresAt: nil,
            maxDownloads: nil,
            downloadCount: 0,
            isRevoked: isRevoked,
            isActive: isActive,
            createdAt: Date(timeIntervalSince1970: 1_766_145_600),
            lastAccessedAt: nil
        )
    }

    private func makeViewModel(
        shareRepo: PresentationFakeShareRepository = PresentationFakeShareRepository(),
        fileRequestRepo: PresentationFakeFileRequestRepository = PresentationFakeFileRequestRepository(),
        textCryptoProvider: PresentationFakeTextCryptoProvider = PresentationFakeTextCryptoProvider(),
        platformActions: PresentationFakePlatformActions = PresentationFakePlatformActions()
    ) -> SharesViewModel {
        SharesViewModel(
            observeSharesUseCase: ObserveSharesUseCase(shareRepository: shareRepo),
            getSharesUseCase: GetSharesUseCase(shareRepository: shareRepo),
            updateShareUseCase: UpdateShareUseCase(shareRepository: shareRepo),
            deleteShareUseCase: DeleteShareUseCase(shareRepository: shareRepo),
            getShareQrSvgUseCase: GetShareQrSvgUseCase(shareRepository: shareRepo),
            createTextShareUseCase: CreateTextShareUseCase(shareRepository: shareRepo),
            uploadAndShareFileUseCase: UploadAndShareFileUseCase(shareRepository: shareRepo),
            textCryptoProvider: textCryptoProvider,
            platformActions: platformActions,
            observeFileRequestsUseCase: ObserveFileRequestsUseCase(repository: fileRequestRepo),
            refreshFileRequestsUseCase: RefreshFileRequestsUseCase(repository: fileRequestRepo),
            updateFileRequestUseCase: UpdateFileRequestUseCase(repository: fileRequestRepo),
            deleteFileRequestUseCase: DeleteFileRequestUseCase(repository: fileRequestRepo),
            getFileRequestQrSvgUseCase: GetFileRequestQrSvgUseCase(repository: fileRequestRepo)
        )
    }

    @Test("Reactive SSOT updates filteredShares when shares are added or removed")
    func reactiveSsotUpdates() async {
        let initial = sampleShare(id: "s-1", slug: "alpha", targetName: "alpha.pdf")
        let shareRepo = PresentationFakeShareRepository(initialShares: [initial])
        let vm = makeViewModel(shareRepo: shareRepo)

        await awaitCondition { vm.state.allShares.count == 1 }
        #expect(vm.state.filteredShares.map(\.id) == ["s-1"])

        let second = sampleShare(id: "s-2", slug: "beta", targetName: "beta.zip")
        shareRepo.setShares([second, initial])
        await awaitCondition { vm.state.allShares.count == 2 }
        #expect(vm.state.filteredShares.map(\.id) == ["s-2", "s-1"])

        shareRepo.setShares([second])
        await awaitCondition { vm.state.allShares.count == 1 }
        #expect(vm.state.filteredShares.map(\.id) == ["s-2"])
    }

    @Test("Filter all/active/inactive and search query narrow filteredShares")
    func filterAndSearch() async {
        let activeShare = sampleShare(id: "s-1", slug: "active-doc", targetName: "Guide.pdf", isActive: true)
        let inactiveShare = sampleShare(id: "s-2", slug: "old-doc", targetName: "Archive.zip", isActive: false, isRevoked: true)
        let shareRepo = PresentationFakeShareRepository(initialShares: [activeShare, inactiveShare])
        let vm = makeViewModel(shareRepo: shareRepo)

        await awaitCondition { vm.state.allShares.count == 2 }
        #expect(vm.state.filteredShares.count == 2)

        vm.onFilterChanged(.active)
        #expect(vm.state.filteredShares.map(\.id) == ["s-1"])

        vm.onFilterChanged(.inactive)
        #expect(vm.state.filteredShares.map(\.id) == ["s-2"])

        vm.onFilterChanged(.all)
        vm.onSearchQueryChanged("guide")
        #expect(vm.state.filteredShares.map(\.id) == ["s-1"])
    }

    @Test("Creating encrypted fragmentKey text share copies secret URL and updates state")
    func createEncryptedTextShare() async {
        let shareRepo = PresentationFakeShareRepository()
        let platformActions = PresentationFakePlatformActions()
        let vm = makeViewModel(shareRepo: shareRepo, platformActions: platformActions)
        await awaitCondition { !vm.state.isLoading }

        vm.openCreateTextDialog()
        vm.updateTextTitle("Secret Note")
        vm.updateTextContent("top secret")
        vm.updateTextMarkdown(true)
        vm.updateTextEncrypted(true)
        vm.updateTextEncryptionMode(.fragmentKey)
        vm.createTextShare()

        await awaitCondition { vm.state.createdSecretUrl != nil && !vm.state.showCreateTextDialog }
        #expect(vm.state.createdSecretUrl?.contains("#key=key-abc") == true)
        #expect(platformActions.copiedTexts.last == vm.state.createdSecretUrl)
        #expect(vm.state.allShares.count == 1)
    }

    @Test("Edit, revoke, delete share and file request update repositories and state")
    func editAndDeleteShareAndFileRequest() async {
        let share = sampleShare(id: "s-1", slug: "doc", targetName: "doc.txt", isActive: true)
        let req = FileRequest(
            id: "req-1",
            slug: "drop",
            publicUrl: "https://files.example.com/r/drop",
            title: "Dropzone",
            destinationPath: "Inbox",
            createdAt: Date(timeIntervalSince1970: 1_766_145_600)
        )
        let shareRepo = PresentationFakeShareRepository(initialShares: [share])
        let reqRepo = PresentationFakeFileRequestRepository(initialRequests: [req])
        let vm = makeViewModel(shareRepo: shareRepo, fileRequestRepo: reqRepo)

        await awaitCondition { vm.state.allShares.count == 1 && vm.state.fileRequests.count == 1 }

        vm.openEditDialog(for: share)
        vm.onEditRevokedChanged(true)
        vm.submitEdit()
        await awaitCondition { vm.state.editingShare == nil && vm.state.allShares.first?.isRevoked == true }

        vm.requestDelete(share)
        vm.confirmDelete()
        await awaitCondition { vm.state.allShares.isEmpty && vm.state.deletingShare == nil }

        vm.onTabSelected(.requests)
        vm.openEditRequestDialog(for: req)
        if var editing = vm.state.editingRequest {
            editing.title = "Updated Dropzone"
            vm.updateEditRequestDialog(editing)
        }
        vm.submitEditRequest()
        await awaitCondition { vm.state.editingRequest == nil && vm.state.fileRequests.first?.title == "Updated Dropzone" }

        vm.requestDeleteFileRequest(req)
        vm.confirmDeleteFileRequest()
        await awaitCondition { vm.state.fileRequests.isEmpty && vm.state.deletingRequest == nil }
    }
}
