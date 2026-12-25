package fr.passerelle.client.core.data.mapper

import fr.passerelle.client.core.data.remote.dto.LoginResponseDto
import fr.passerelle.client.core.data.remote.dto.ShareDto
import fr.passerelle.client.core.domain.model.LoginResult
import fr.passerelle.client.core.domain.model.ShareKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class MappersTest {

    private fun shareDto(kind: String): ShareDto = ShareDto(
        id = "share-1",
        slug = "abc123",
        publicUrl = "https://s.domaine.fr/abc123",
        directDownloadUrl = "https://s.domaine.fr/d/abc123",
        targetName = "example.txt",
        relativePath = "docs/example.txt",
        isDirectory = false,
        kind = kind,
        hasPassword = false,
        downloadCount = 0,
        isRevoked = false,
        isActive = true,
        createdAt = "2026-12-01T10:00:00Z",
    )

    @Test
    fun `ShareDto toDomain maps uploaded_file kind to ShareKind UPLOADED_FILE`() {
        val domain = shareDto(kind = "uploaded_file").toDomain()

        assertEquals(ShareKind.UPLOADED_FILE, domain.kind)
    }

    @Test
    fun `ShareDto toDomain maps text kind to ShareKind TEXT`() {
        val domain = shareDto(kind = "text").toDomain()

        assertEquals(ShareKind.TEXT, domain.kind)
    }

    @Test
    fun `LoginResponseDto toDomain maps twoFactorSetupRequired status to TwoFactorSetupRequired`() {
        val dto = LoginResponseDto(
            status = "twoFactorSetupRequired",
            challengeToken = "setup-challenge-token",
        )

        val result = dto.toDomain()

        val setupRequired = assertIs<LoginResult.TwoFactorSetupRequired>(result)
        assertEquals("setup-challenge-token", setupRequired.challengeToken)
    }
}
