package fr.passerelle.client.core.domain.usecase

import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.CreateFileRequestParams
import fr.passerelle.client.core.domain.model.FileRequest
import fr.passerelle.client.core.domain.model.UpdateFileRequestParams
import fr.passerelle.client.core.domain.repository.FileRequestRepository
import kotlinx.coroutines.flow.StateFlow

class ObserveFileRequestsUseCase(
    private val repository: FileRequestRepository,
) {
    operator fun invoke(): StateFlow<List<FileRequest>> = repository.observeFileRequests()
}

class RefreshFileRequestsUseCase(
    private val repository: FileRequestRepository,
) {
    suspend operator fun invoke(): Resource<List<FileRequest>> = repository.getFileRequests()
}

class CreateFileRequestUseCase(
    private val repository: FileRequestRepository,
) {
    suspend operator fun invoke(params: CreateFileRequestParams): Resource<FileRequest> {
        val trimmedTitle = params.title.trim()
        if (trimmedTitle.isEmpty() || trimmedTitle.length > 120) {
            return Resource.Error(
                AppError.ValidationError("title", "Title must be between 1 and 120 characters")
            )
        }
        val dest = params.destinationPath.trim().trim('/')
        if (dest.isEmpty()) {
            return Resource.Error(
                AppError.ValidationError("destinationPath", "Destination folder is required")
            )
        }
        val normalizedSlug = params.customSlug?.trim()?.takeIf { it.isNotEmpty() }
        if (normalizedSlug != null) {
            if (normalizedSlug.lowercase() in CreateShareUseCase.RESERVED_SLUGS) {
                return Resource.Error(AppError.ReservedSlug)
            }
            if (!SLUG_REGEX.matches(normalizedSlug)) {
                return Resource.Error(AppError.InvalidSlugFormat)
            }
        }
        if (params.expiresInSeconds != null && params.expiresInSeconds <= 0L) {
            return Resource.Error(AppError.ValidationError("expiresInSeconds", "Must be positive"))
        }
        if (params.maxFiles != null && params.maxFiles <= 0L) {
            return Resource.Error(AppError.ValidationError("maxFiles", "Must be positive"))
        }
        if (params.maxFileSizeBytes != null && params.maxFileSizeBytes <= 0L) {
            return Resource.Error(AppError.ValidationError("maxFileSizeBytes", "Must be positive"))
        }
        if (params.maxTotalBytes != null && params.maxTotalBytes <= 0L) {
            return Resource.Error(AppError.ValidationError("maxTotalBytes", "Must be positive"))
        }
        val normalizedExtensions = params.allowedExtensions
            .map { it.trim().trimStart('.').lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
        return repository.createFileRequest(
            params.copy(
                destinationPath = dest,
                title = trimmedTitle,
                description = params.description?.trim()?.takeIf { it.isNotEmpty() },
                customSlug = normalizedSlug,
                password = params.password?.takeIf { it.isNotEmpty() },
                allowedExtensions = normalizedExtensions,
            )
        )
    }

    companion object {
        private val SLUG_REGEX = Regex("^[a-zA-Z0-9_-]{3,64}$")
    }
}

class UpdateFileRequestUseCase(
    private val repository: FileRequestRepository,
) {
    suspend operator fun invoke(params: UpdateFileRequestParams): Resource<FileRequest> =
        repository.updateFileRequest(params)
}

class DeleteFileRequestUseCase(
    private val repository: FileRequestRepository,
) {
    suspend operator fun invoke(id: String): Resource<Unit> = repository.deleteFileRequest(id)
}

class GetFileRequestQrSvgUseCase(
    private val repository: FileRequestRepository,
) {
    suspend operator fun invoke(id: String): Resource<String> = repository.getFileRequestQrSvg(id)
}
