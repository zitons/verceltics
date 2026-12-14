import Foundation
import Security

enum KeychainHelper {
    private static let service = "com.apoorvdarshan.verceltics"
    private static let accountsKey = "vercel_accounts"
    private static let activeAccountIdKey = "active_account_id"
    private static let longAnalyticsHistoryAccountIdsKey = "long_analytics_history_account_ids"

    static func saveAccounts(_ accounts: [VercelAccount]) throws {
        let data: Data
        do {
            data = try JSONEncoder().encode(accounts)
        } catch {
            throw ConnectedAccountPersistenceError.encoding(.hosting, error)
        }
        do {
            try writeKeychainData(data, account: accountsKey)
        } catch let error as KeychainDataError {
            throw error.persistenceError(for: .hosting)
        }
    }

    static func getAccounts() throws -> [VercelAccount] {
        let data: Data?
        do {
            data = try readKeychainDataWithStatus(account: accountsKey)
        } catch let error as KeychainDataError {
            throw error.persistenceError(for: .hosting)
        }
        guard let data else { return [] }
        do {
            return try JSONDecoder().decode([VercelAccount].self, from: data)
        } catch {
            throw ConnectedAccountPersistenceError.decoding(.hosting, error)
        }
    }

    static func saveActiveAccountId(_ id: UUID?) {
        guard let id = id else {
            UserDefaults.standard.removeObject(forKey: activeAccountIdKey)
            return
        }
        UserDefaults.standard.set(id.uuidString, forKey: activeAccountIdKey)
    }

    static func getActiveAccountId() -> UUID? {
        guard let string = UserDefaults.standard.string(forKey: activeAccountIdKey) else { return nil }
        return UUID(uuidString: string)
    }

    static func saveLongAnalyticsHistoryAccountIds(_ ids: Set<UUID>) {
        UserDefaults.standard.set(ids.map(\.uuidString), forKey: longAnalyticsHistoryAccountIdsKey)
    }

    static func getLongAnalyticsHistoryAccountIds() -> Set<UUID> {
        let strings = UserDefaults.standard.stringArray(forKey: longAnalyticsHistoryAccountIdsKey) ?? []
        return Set(strings.compactMap(UUID.init(uuidString:)))
    }

    private static func writeKeychainData(_ data: Data, account: String) throws {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account
        ]
        let attributes: [String: Any] = [
            kSecValueData as String: data,
            kSecAttrAccessible as String: kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        ]
        let status = SecItemUpdate(query as CFDictionary, attributes as CFDictionary)
        if status == errSecItemNotFound {
            var addQuery = query
            attributes.forEach { addQuery[$0.key] = $0.value }
            let addStatus = SecItemAdd(addQuery as CFDictionary, nil)
            guard addStatus == errSecSuccess else {
                throw KeychainDataError.write(addStatus)
            }
        } else if status != errSecSuccess {
            throw KeychainDataError.write(status)
        }
    }

    private static func readKeychainDataWithStatus(account: String) throws -> Data? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne
        ]
        var result: AnyObject?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        if status == errSecItemNotFound { return nil }
        guard status == errSecSuccess, let data = result as? Data else {
            throw KeychainDataError.read(status)
        }
        return data
    }
}

enum ConnectedAccountPersistenceScope {
    case hosting
    case registrar

    var displayName: String {
        switch self {
        case .hosting: "hosting"
        case .registrar: "registrar"
        }
    }
}

enum ConnectedAccountPersistenceError: LocalizedError {
    case encoding(ConnectedAccountPersistenceScope, Error)
    case decoding(ConnectedAccountPersistenceScope, Error)
    case keychainRead(ConnectedAccountPersistenceScope, OSStatus)
    case keychainWrite(ConnectedAccountPersistenceScope, OSStatus)

    var errorDescription: String? {
        switch self {
        case .encoding(let scope, _):
            "The connected \(scope.displayName) account could not be encoded."
        case .decoding(let scope, _):
            "The connected \(scope.displayName) accounts could not be read securely. Your saved credentials were left unchanged."
        case .keychainRead(let scope, let status):
            if let message = SecCopyErrorMessageString(status, nil) as String? {
                "The connected \(scope.displayName) accounts could not be read securely: \(message)"
            } else {
                "The connected \(scope.displayName) accounts could not be read securely (Keychain error \(status))."
            }
        case .keychainWrite(let scope, let status):
            if let message = SecCopyErrorMessageString(status, nil) as String? {
                "The connected \(scope.displayName) accounts could not be saved securely: \(message)"
            } else {
                "The connected \(scope.displayName) accounts could not be saved securely (Keychain error \(status))."
            }
        }
    }
}

private enum KeychainDataError: Error {
    case read(OSStatus)
    case write(OSStatus)

    func persistenceError(for scope: ConnectedAccountPersistenceScope) -> ConnectedAccountPersistenceError {
        switch self {
        case .read(let status): .keychainRead(scope, status)
        case .write(let status): .keychainWrite(scope, status)
        }
    }
}
