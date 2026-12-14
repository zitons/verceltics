#if DEBUG
import SwiftUI

@MainActor
enum AppDebugFixtures {
    static var showsMainNavigation: Bool {
        ProcessInfo.processInfo.arguments.contains("-mainNavigationFixture")
    }

    static var usesIsolatedAccountStores: Bool {
        showsMainNavigation
    }

    static var mainNavigationView: some View {
        MainTabView(
            performsUpdateCheck: false,
            performsAutomaticRefresh: false,
            initialWorkspace: .hosting
        )
    }
}
#endif
