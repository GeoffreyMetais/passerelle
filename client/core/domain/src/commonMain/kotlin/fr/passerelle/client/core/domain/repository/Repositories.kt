package fr.passerelle.client.core.domain.repository

import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.AuthSession
import fr.passerelle.client.core.domain.model.CreateShareParams
import fr.passerelle.client.core.domain.model.DirectoryContent
import fr.passerelle.client.core.domain.model.FileItem
import fr.passerelle.client.core.domain.model.ShareLink
import fr.passerelle.client.core.domain.model.SortDirection
import fr.passerelle.client.core.domain.model.SortOption
import fr.passerelle.client.core.domain.model.UpdateShareParams
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface AuthRepository {
    fun observeIsAuthenticated(): StateFlow<Boolean>
    suspend fun login(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
    ): Resource<AuthSession>

    suspend fun logout(): Resource<Unit>
}

interface FileRepository {
    fun getCachedRootDirectory(): DirectoryContent? = null

    fun getCachedDirectory(
        path: String = "",
        sortBy: SortOption = SortOption.NAME,
        sortOrder: SortDirection = SortDirection.ASC,
        showHidden: Boolean = false,
    ): DirectoryContent? = if (
        path.isEmpty() &&
        sortBy == SortOption.NAME &&
        sortOrder == SortDirection.ASC &&
        !showHidden
    ) {
        getCachedRootDirectory()
    } else {
        null
    }

    suspend fun browse(
        path: String = "",
        sortBy: SortOption = SortOption.NAME,
        sortOrder: SortDirection = SortDirection.ASC,
        showHidden: Boolean = false,
    ): Resource<DirectoryContent>

    suspend fun search(
        query: String,
        path: String = "",
        showHidden: Boolean = false,
        category: fr.passerelle.client.core.domain.model.FileCategory? = null,
        sortBy: SortOption = SortOption.NAME,
        sortOrder: SortDirection = SortDirection.ASC,
        limit: Int? = null,
        refresh: Boolean = false,
    ): Resource<fr.passerelle.client.core.domain.model.SearchResult>

    suspend fun getThumbnail(path: String): Resource<ByteArray>

    suspend fun getDirectDownloadUrl(path: String, inline: Boolean = false): Resource<String>
}

interface ShareRepository {
    fun observeShares(): Flow<List<ShareLink>>

    suspend fun createShare(params: CreateShareParams): Resource<ShareLink>

    suspend fun getShares(
        path: String? = null,
        activeOnly: Boolean = false,
    ): Resource<List<ShareLink>>

    suspend fun updateShare(params: UpdateShareParams): Resource<ShareLink>

    suspend fun deleteShare(id: String): Resource<Unit>

    suspend fun getShareQrSvg(id: String): Resource<String>
}

interface RootFolderRepository {
    fun observeRoots(): StateFlow<List<fr.passerelle.client.core.domain.model.RootFolder>>

    suspend fun getRoots(): Resource<List<fr.passerelle.client.core.domain.model.RootFolder>>

    suspend fun addRoot(
        name: String? = null,
        path: String,
    ): Resource<fr.passerelle.client.core.domain.model.RootFolder>

    suspend fun deleteRoot(id: String): Resource<Unit>
}

