import SwiftUI

@main
struct VercelticsApp: App {
    @State private var authManager: AuthManager
    @State private var appUpdateChecker: AppUpdateChecker
    @State private var appearanceStore: AppAppearanceStore
    @State private var firstLaunchExperience: FirstLaunchExperienceStore
    @State private var developerWelcome: DeveloperWelcomeStore

    init() {
#if DEBUG
        // UI tests reset and seed UserDefaults before any store below reads them.
        UITestEnvironment.prepare()
        let isolatesServices = UITestEnvironment.isolatesExternalServices
        let updateChecker = AppUpdateChecker()
        updateChecker.checksAppStore = !isolatesServices
        _appUpdateChecker = State(initialValue: updateChecker)
#else
        _appUpdateChecker = State(initialValue: AppUpdateChecker())
#endif
        _appearanceStore = State(initialValue: AppAppearanceStore())
        _firstLaunchExperience = State(initialValue: FirstLaunchExperienceStore())
        _developerWelcome = State(initialValue: DeveloperWelcomeStore())

#if DEBUG
        if AppDebugFixtures.usesIsolatedAccountStores || isolatesServices {
            _authManager = State(initialValue: AuthManager(ephemeralAccounts: []))
        } else {
            _authManager = State(initialValue: AuthManager())
        }
#else
        _authManager = State(initialValue: AuthManager())
#endif
    }

    private var hasAnyConnection: Bool {
        !authManager.accounts.isEmpty
    }

    var body: some Scene {
        WindowGroup {
            Group {
#if DEBUG
                if AppDebugFixtures.showsMainNavigation {
                    AppDebugFixtures.mainNavigationView
                } else {
                    appContent
                }
#else
                appContent
#endif
            }
            .environment(authManager)
            .environment(appUpdateChecker)
            .environment(appearanceStore)
            .environment(developerWelcome)
            .preferredColorScheme(appearanceStore.selection.preferredColorScheme)
        }
    }

    @ViewBuilder
    private var appContent: some View {
        if developerWelcome.isPresented {
            // Keep the workspace unmounted until Close is pressed, so its
            // automatic sheets or rating prompts cannot cover the welcome.
            DeveloperWelcomeView()
                .background(AppTheme.canvas)
        } else if !hasAnyConnection {
            FirstConnectionFlow(
                experience: firstLaunchExperience,
                hasAnyConnection: hasAnyConnection
            )
        } else {
            MainTabView()
        }
    }
}
