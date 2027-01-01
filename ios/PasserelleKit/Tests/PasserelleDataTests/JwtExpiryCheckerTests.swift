import Foundation
import Testing
@testable import PasserelleData

@Suite("JwtExpiryChecker")
struct JwtExpiryCheckerTests {
    @Test("Valid future JWT beyond leeway is not expired")
    func validFutureTokenIsNotExpired() {
        let now: Int64 = 1_700_000_000
        let token = makeTestJWT(exp: now + 300)
        #expect(JwtExpiryChecker.isExpired(token, nowEpochSeconds: now) == false)
    }

    @Test("JWT expired or within leeway is treated as expired")
    func expiredOrWithinLeewayIsExpired() {
        let now: Int64 = 1_700_000_000
        #expect(JwtExpiryChecker.isExpired(makeTestJWT(exp: now - 10), nowEpochSeconds: now) == true)
        #expect(JwtExpiryChecker.isExpired(makeTestJWT(exp: now + 30), nowEpochSeconds: now) == true)
        #expect(JwtExpiryChecker.isExpired(makeTestJWT(exp: now + 31), nowEpochSeconds: now) == false)
        #expect(JwtExpiryChecker.isExpired(makeTestJWT(exp: now + 5), nowEpochSeconds: now, leewaySeconds: 0) == false)
    }

    @Test("Non-JWT, PAT, and malformed tokens are treated as non-expired")
    func malformedAndPatTokensAreNonExpired() {
        let now: Int64 = 1_700_000_000
        #expect(JwtExpiryChecker.isExpired("pat_a1b2c3d4_secret", nowEpochSeconds: now) == false)
        #expect(JwtExpiryChecker.isExpired("only.two", nowEpochSeconds: now) == false)
        #expect(JwtExpiryChecker.isExpired("a..c", nowEpochSeconds: now) == false)
        #expect(JwtExpiryChecker.isExpired("a.!!!notbase64!!!.c", nowEpochSeconds: now) == false)
        let noExpPayload = Data("{\"sub\":\"u-1\"}".utf8).base64EncodedString()
        #expect(JwtExpiryChecker.isExpired("hdr.\(noExpPayload).sig", nowEpochSeconds: now) == false)
    }
}
