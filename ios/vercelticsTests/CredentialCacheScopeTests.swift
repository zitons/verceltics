import XCTest
@testable import verceltics

final class CredentialCacheScopeTests: XCTestCase {
    func testHostingScopeChangesWhenCredentialRotatesAndNeverContainsCredential() {
        let id = UUID(uuidString: "00000000-0000-0000-0000-000000000001")!
        let original = VercelAccount(
            id: id,
            name: "Example",
            token: "super-secret-token",
            provider: .netlify,
            providerMetadata: ["team": "example"]
        )
        var rotated = original
        rotated.token = "replacement-secret-token"

        let originalScope = CredentialCacheScope.hostingAccount(original)
        let rotatedScope = CredentialCacheScope.hostingAccount(rotated)

        XCTAssertNotEqual(originalScope, rotatedScope)
        XCTAssertFalse(originalScope.contains(original.token))
        XCTAssertFalse(rotatedScope.contains(rotated.token))
        XCTAssertEqual(originalScope.count, 64)
    }

    func testCloudflareScopeNormalizesIdentityAndScopesCredential() {
        let first = CredentialCacheScope.cloudflare(
            authenticationMode: .globalAPIKey,
            email: " User@Example.com ",
            credential: " cloudflare-secret "
        )
        let normalized = CredentialCacheScope.cloudflare(
            authenticationMode: .globalAPIKey,
            email: "user@example.com",
            credential: "cloudflare-secret"
        )
        let rotated = CredentialCacheScope.cloudflare(
            authenticationMode: .globalAPIKey,
            email: "user@example.com",
            credential: "new-cloudflare-secret"
        )

        XCTAssertEqual(first, normalized)
        XCTAssertNotEqual(first, rotated)
        XCTAssertFalse(first.contains("cloudflare-secret"))
    }
}
