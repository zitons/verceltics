import XCTest
@testable import verceltics

@MainActor
final class EphemeralAccountStoreTests: XCTestCase {
    func testAuthFixtureStoreMutatesOnlyItsInMemoryAccounts() {
        let first = VercelAccount(name: "First", token: "fixture-one")
        let second = VercelAccount(name: "Second", token: "fixture-two")
        let store = AuthManager(
            ephemeralAccounts: [first, second],
            activeAccountID: first.id
        )

        store.switchAccount(to: second.id)
        XCTAssertEqual(store.activeAccountId, second.id)

        store.removeAccount(id: second.id)
        XCTAssertEqual(store.accounts.map(\.id), [first.id])
        XCTAssertEqual(store.activeAccountId, first.id)
    }
}
