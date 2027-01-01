#if canImport(CommonCrypto)
import CommonCrypto
#endif
#if canImport(CryptoKit)
import CryptoKit
#endif
import Foundation
import PasserelleDomain
#if canImport(Security)
import Security
#endif

/// `TextCryptoProvider` implementation using Apple `CryptoKit` (`AES-256-GCM`) and PBKDF2-SHA256.
/// On platforms without `CryptoKit` (such as Linux test hosts), throws a clean typed `AppError`.
public final class AppleTextCryptoProvider: TextCryptoProvider, Sendable {
    public init() {}

    public func encryptWithRandomKey(plaintext: String) async throws -> EncryptedPayload {
        #if canImport(CryptoKit)
        let key = SymmetricKey(size: .bits256)
        let nonce = AES.GCM.Nonce()
        let sealed = try AES.GCM.seal(Data(plaintext.utf8), using: key, nonce: nonce)
        let combinedCiphertext = sealed.ciphertext + sealed.tag
        let keyData = key.withUnsafeBytes { Data($0) }
        let ivData = nonce.withUnsafeBytes { Data($0) }

        return EncryptedPayload(
            ciphertextBase64Url: Self.encodeBase64Url(combinedCiphertext),
            ivBase64Url: Self.encodeBase64Url(ivData),
            keyBase64Url: Self.encodeBase64Url(keyData),
            saltBase64Url: nil
        )
        #else
        throw AppError.unexpectedError(details: "CryptoKit is unavailable on this platform.")
        #endif
    }

    public func encryptWithPassphrase(plaintext: String, passphrase: String) async throws -> EncryptedPayload {
        #if canImport(CryptoKit)
        let salt = try Self.randomBytes(count: 16)
        let derivedKey = try Self.deriveKeyFromPassphrase(passphrase: passphrase, salt: salt)
        let key = SymmetricKey(data: derivedKey)
        let nonce = AES.GCM.Nonce()
        let sealed = try AES.GCM.seal(Data(plaintext.utf8), using: key, nonce: nonce)
        let combinedCiphertext = sealed.ciphertext + sealed.tag
        let ivData = nonce.withUnsafeBytes { Data($0) }

        return EncryptedPayload(
            ciphertextBase64Url: Self.encodeBase64Url(combinedCiphertext),
            ivBase64Url: Self.encodeBase64Url(ivData),
            keyBase64Url: nil,
            saltBase64Url: Self.encodeBase64Url(salt)
        )
        #else
        throw AppError.unexpectedError(details: "CryptoKit is unavailable on this platform.")
        #endif
    }

    public func decryptWithKey(
        ciphertextBase64Url: String,
        ivBase64Url: String,
        keyBase64Url: String
    ) async throws -> String {
        #if canImport(CryptoKit)
        guard let combined = Self.decodeBase64Url(ciphertextBase64Url),
              let ivData = Self.decodeBase64Url(ivBase64Url),
              let keyData = Self.decodeBase64Url(keyBase64Url) else {
            throw AppError.validationError(field: "ciphertext", reason: "Invalid base64url payload")
        }
        return try Self.decryptAesGcm(combinedCiphertextAndTag: combined, ivData: ivData, keyData: keyData)
        #else
        throw AppError.unexpectedError(details: "CryptoKit is unavailable on this platform.")
        #endif
    }

    public func decryptWithPassphrase(
        ciphertextBase64Url: String,
        ivBase64Url: String,
        saltBase64Url: String,
        passphrase: String
    ) async throws -> String {
        #if canImport(CryptoKit)
        guard let combined = Self.decodeBase64Url(ciphertextBase64Url),
              let ivData = Self.decodeBase64Url(ivBase64Url),
              let saltData = Self.decodeBase64Url(saltBase64Url) else {
            throw AppError.validationError(field: "ciphertext", reason: "Invalid base64url payload")
        }
        let keyData = try Self.deriveKeyFromPassphrase(passphrase: passphrase, salt: saltData)
        return try Self.decryptAesGcm(combinedCiphertextAndTag: combined, ivData: ivData, keyData: keyData)
        #else
        throw AppError.unexpectedError(details: "CryptoKit is unavailable on this platform.")
        #endif
    }

    #if canImport(CryptoKit)
    private static let gcmTagLength = 16
    private static let pbkdf2Iterations = 100_000
    private static let derivedKeyByteCount = 32

    private static func decryptAesGcm(
        combinedCiphertextAndTag: Data,
        ivData: Data,
        keyData: Data
    ) throws -> String {
        guard combinedCiphertextAndTag.count >= gcmTagLength else {
            throw AppError.validationError(field: "ciphertext", reason: "Ciphertext too short")
        }
        let splitIndex = combinedCiphertextAndTag.count - gcmTagLength
        let ciphertext = combinedCiphertextAndTag.prefix(splitIndex)
        let tag = combinedCiphertextAndTag.suffix(gcmTagLength)
        let nonce = try AES.GCM.Nonce(data: ivData)
        let key = SymmetricKey(data: keyData)
        let sealedBox = try AES.GCM.SealedBox(nonce: nonce, ciphertext: ciphertext, tag: tag)
        let decrypted = try AES.GCM.open(sealedBox, using: key)
        guard let text = String(data: decrypted, encoding: .utf8) else {
            throw AppError.unexpectedError(details: "Decrypted payload is not valid UTF-8")
        }
        return text
    }

    private static func randomBytes(count: Int) throws -> Data {
        var data = Data(count: count)
        #if canImport(Security)
        let status = data.withUnsafeMutableBytes { ptr -> Int32 in
            guard let baseAddress = ptr.baseAddress else { return errSecParam }
            return SecRandomCopyBytes(kSecRandomDefault, count, baseAddress)
        }
        if status == errSecSuccess {
            return data
        }
        #endif
        var generator = SystemRandomNumberGenerator()
        for index in 0..<count {
            data[index] = UInt8.random(in: UInt8.min...UInt8.max, using: &generator)
        }
        return data
    }

    private static func deriveKeyFromPassphrase(passphrase: String, salt: Data) throws -> Data {
        let passwordData = Data(passphrase.utf8)
        #if canImport(CommonCrypto)
        var derived = Data(count: derivedKeyByteCount)
        let status = derived.withUnsafeMutableBytes { derivedPtr in
            salt.withUnsafeBytes { saltPtr in
                passwordData.withUnsafeBytes { passwordPtr in
                    CCKeyDerivationPBKDF(
                        CCPBKDFAlgorithm(kCCPBKDF2),
                        passwordPtr.baseAddress?.assumingMemoryBound(to: Int8.self),
                        passwordData.count,
                        saltPtr.baseAddress?.assumingMemoryBound(to: UInt8.self),
                        salt.count,
                        CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA256),
                        UInt32(pbkdf2Iterations),
                        derivedPtr.baseAddress?.assumingMemoryBound(to: UInt8.self),
                        derivedKeyByteCount
                    )
                }
            }
        }
        guard status == kCCSuccess else {
            throw AppError.unexpectedError(details: "PBKDF2 key derivation failed")
        }
        return derived
        #else
        return pbkdf2HmacSha256(
            password: passwordData,
            salt: salt,
            iterations: pbkdf2Iterations,
            keyLength: derivedKeyByteCount
        )
        #endif
    }

    private static func pbkdf2HmacSha256(
        password: Data,
        salt: Data,
        iterations: Int,
        keyLength: Int
    ) -> Data {
        let key = SymmetricKey(data: password)
        var derived = Data()
        var blockIndex: UInt32 = 1

        while derived.count < keyLength {
            var blockSalt = salt
            var bigEndianIndex = blockIndex.bigEndian
            withUnsafeBytes(of: &bigEndianIndex) { blockSalt.append(contentsOf: $0) }

            var u = Data(HMAC<SHA256>.authenticationCode(for: blockSalt, using: key))
            var t = u
            if iterations > 1 {
                for _ in 2...iterations {
                    u = Data(HMAC<SHA256>.authenticationCode(for: u, using: key))
                    for i in 0..<t.count {
                        t[i] ^= u[i]
                    }
                }
            }
            derived.append(t)
            blockIndex += 1
        }
        return Data(derived.prefix(keyLength))
    }

    private static func encodeBase64Url(_ data: Data) -> String {
        data.base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    private static func decodeBase64Url(_ string: String) -> Data? {
        var base64 = string
            .replacingOccurrences(of: "-", with: "+")
            .replacingOccurrences(of: "_", with: "/")
        let remainder = base64.count % 4
        if remainder != 0 {
            base64 += String(repeating: "=", count: 4 - remainder)
        }
        return Data(base64Encoded: base64)
    }
    #endif
}
