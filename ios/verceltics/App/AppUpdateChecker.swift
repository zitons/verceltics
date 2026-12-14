import Foundation
import Observation

@Observable
@MainActor
final class AppUpdateChecker {
    private static let releasesAPIURL = URL(string: "https://api.github.com/repos/zitons/verceltics/releases?per_page=10")
        ?? URL(fileURLWithPath: "/")
    private static let fallbackReleasesURL = URL(string: "https://github.com/zitons/verceltics/releases")
        ?? URL(fileURLWithPath: "/")
    private static let previewTagPrefix = "preview-"

    var latestVersion: String?
    var appStoreURL = fallbackReleasesURL
    var isChecking = false
    var hasChecked = false
    var errorMessage: String?

    private var lastCheckedAt: Date?

#if DEBUG
    /// UI tests and hosted unit tests never contact GitHub Releases.
    var checksAppStore = true
#endif

    var currentVersion: String {
        let shortVersion = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0.1"
        if !currentCommitSHA.isEmpty {
            return "\(shortVersion) (\(currentCommitSHA))"
        }
        return shortVersion
    }

    private var currentCommitSHA: String {
        (Bundle.main.infoDictionary?["VercelticsGitCommitSHA"] as? String)?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
    }

    var isUpdateAvailable: Bool {
        guard let latestVersion, !currentCommitSHA.isEmpty else { return false }
        return latestVersion.lowercased() != "\(Self.previewTagPrefix)\(currentCommitSHA.lowercased())"
    }

    func checkForUpdates(force: Bool = false) async {
#if DEBUG
        guard checksAppStore else { return }
#endif
        guard !isChecking else { return }

        if !force, let lastCheckedAt, Date().timeIntervalSince(lastCheckedAt) < 60 * 60 {
            return
        }

        isChecking = true
        errorMessage = nil

        defer {
            isChecking = false
            hasChecked = true
            lastCheckedAt = Date()
        }

        do {
            var request = URLRequest(url: Self.releasesAPIURL)
            request.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
            request.setValue("Verceltics-iOS", forHTTPHeaderField: "User-Agent")

            let (data, response) = try await ProviderRequestSecurity.data(
                for: request,
                maximumResponseBytes: 1_000_000
            )
            guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
                throw URLError(.badServerResponse)
            }

            let releases = try JSONDecoder().decode([GitHubReleaseEntry].self, from: data)
            guard let latestPreview = releases.first(where: {
                !($0.draft ?? false) && $0.tagName.lowercased().hasPrefix(Self.previewTagPrefix)
            }) else {
                latestVersion = nil
                appStoreURL = Self.fallbackReleasesURL
                return
            }

            latestVersion = latestPreview.tagName
            appStoreURL = URL(string: latestPreview.htmlURL) ?? Self.fallbackReleasesURL
        } catch {
            errorMessage = "Unable to check right now"
        }
    }
}

private struct GitHubReleaseEntry: Decodable {
    let tagName: String
    let htmlURL: String
    let draft: Bool?

    enum CodingKeys: String, CodingKey {
        case tagName = "tag_name"
        case htmlURL = "html_url"
        case draft
    }
}
