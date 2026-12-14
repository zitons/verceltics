import SwiftUI

@Observable
@MainActor
final class DeploymentDetailViewModel {
    private struct CacheEntry {
        let events: [DeploymentEvent]
        let updatedAt: Date
    }

    @ResettableMemoryCache private static var cache: [String: CacheEntry] = [:]
    private static let cacheLifetime: TimeInterval = 120

    var events: [DeploymentEvent] = []
    var isLoadingEvents = true
    var error: String?
    var isMutating = false
    var actionError: String?
    var actionSuccessMessage: String?
    private(set) var hasLoadedEvents = false
    private var loadGeneration = 0

    init(
        token: String? = nil,
        deployment: RecentDeployment? = nil,
        teamId: String? = nil
    ) {
        guard let token,
              let deployment,
              let idOrUrl = deployment.uid ?? deployment.url,
              let cached = Self.cache[Self.cacheKey(token: token, teamId: teamId, idOrUrl: idOrUrl)] else {
            return
        }
        events = cached.events
        hasLoadedEvents = true
        isLoadingEvents = false
    }

    func load(
        token: String,
        deployment: RecentDeployment,
        teamId: String?,
        forceRefresh: Bool = false
    ) async {
        guard let idOrUrl = deployment.uid ?? deployment.url else {
            isLoadingEvents = false
            error = "This deployment does not include an event identifier."
            return
        }

        let cacheKey = Self.cacheKey(token: token, teamId: teamId, idOrUrl: idOrUrl)
        if let cached = Self.cache[cacheKey] {
            events = cached.events
            hasLoadedEvents = true
            isLoadingEvents = false
            error = nil
            if !forceRefresh,
               Date.now.timeIntervalSince(cached.updatedAt) < Self.cacheLifetime {
                return
            }
        }

        loadGeneration += 1
        let generation = loadGeneration
        isLoadingEvents = !hasLoadedEvents
        error = nil

        do {
            let loaded = try await VercelAPI(token: token)
                .fetchDeploymentEvents(idOrUrl: idOrUrl, teamId: teamId)
            guard generation == loadGeneration else { return }
            events = loaded
            hasLoadedEvents = true
            Self.cache[cacheKey] = CacheEntry(events: loaded, updatedAt: .now)
        } catch is CancellationError {
            return
        } catch {
            guard generation == loadGeneration else { return }
            self.error = error.localizedDescription
        }

        if generation == loadGeneration { isLoadingEvents = false }
    }

    func redeploy(
        token: String,
        projectName: String,
        deployment: RecentDeployment,
        teamId: String?
    ) async -> Bool {
        guard let deploymentId = deployment.uid?.trimmingCharacters(in: .whitespacesAndNewlines),
              !deploymentId.isEmpty else {
            actionError = "This deployment does not include a deployment identifier."
            return false
        }
        isMutating = true
        actionError = nil
        actionSuccessMessage = nil
        defer { isMutating = false }

        do {
            try await VercelAPI(token: token).redeployDeployment(
                projectName: projectName,
                deploymentId: deploymentId,
                target: deployment.target,
                teamId: teamId
            )
            actionSuccessMessage = "Redeployment queued for \(projectName)."
            return true
        } catch is CancellationError {
            return false
        } catch {
            actionError = error.localizedDescription
            return false
        }
    }

    func cancel(
        token: String,
        deployment: RecentDeployment,
        teamId: String?
    ) async -> Bool {
        guard let deploymentId = deployment.uid?.trimmingCharacters(in: .whitespacesAndNewlines),
              !deploymentId.isEmpty else {
            actionError = "This deployment does not include a deployment identifier."
            return false
        }
        isMutating = true
        actionError = nil
        actionSuccessMessage = nil
        defer { isMutating = false }

        do {
            try await VercelAPI(token: token).cancelDeployment(id: deploymentId, teamId: teamId)
            actionSuccessMessage = "Deployment cancellation requested."
            return true
        } catch is CancellationError {
            return false
        } catch {
            actionError = error.localizedDescription
            return false
        }
    }

    func delete(
        token: String,
        deployment: RecentDeployment,
        teamId: String?
    ) async -> Bool {
        guard let deploymentId = deployment.uid?.trimmingCharacters(in: .whitespacesAndNewlines),
              !deploymentId.isEmpty else {
            actionError = "This deployment does not include a deployment identifier."
            return false
        }
        isMutating = true
        actionError = nil
        actionSuccessMessage = nil
        defer { isMutating = false }

        do {
            try await VercelAPI(token: token).deleteDeployment(id: deploymentId, teamId: teamId)
            return true
        } catch is CancellationError {
            return false
        } catch {
            actionError = error.localizedDescription
            return false
        }
    }

    private static func cacheKey(token: String, teamId: String?, idOrUrl: String) -> String {
        CredentialCacheScope.fingerprint(fields: [
            "vercel-deployment-events", token, teamId ?? "", idOrUrl
        ])
    }
}

private enum DeploymentPendingAction {
    case redeploy
    case cancel
    case delete
}

struct DeploymentDetailView: View {
    let project: Project
    let deployment: RecentDeployment

    @Environment(AuthManager.self) private var authManager
    @Environment(\.horizontalSizeClass) private var hSize
    @Environment(\.dismiss) private var dismiss
    @State private var vm: DeploymentDetailViewModel
    @State private var pendingAction: DeploymentPendingAction?

    init(project: Project, deployment: RecentDeployment, initialToken: String? = nil) {
        self.project = project
        self.deployment = deployment
        _vm = State(initialValue: DeploymentDetailViewModel(
            token: initialToken,
            deployment: deployment,
            teamId: project.teamId
        ))
    }

    var body: some View {
        ZStack {
            AppTheme.canvas.ignoresSafeArea()

            ScrollView {
                VStack(spacing: 16) {
                    headerCard
                    detailWorkspace
                }
                .padding()
                .frame(maxWidth: hSize == .regular ? AppLayout.detailMaxWidth : .infinity)
                .frame(maxWidth: .infinity)
            }
        }
        .navigationTitle("Deployment")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            await loadEvents()
        }
        .refreshable {
            await loadEvents(forceRefresh: true)
        }
        .confirmationDialog(
            confirmationTitle,
            isPresented: Binding(
                get: { pendingAction != nil },
                set: { if !$0 { pendingAction = nil } }
            ),
            titleVisibility: .visible
        ) {
            if let action = pendingAction {
                switch action {
                case .redeploy:
                    Button("Redeploy") {
                        pendingAction = nil
                        Task { await performRedeploy() }
                    }
                case .cancel:
                    Button("Cancel Deployment", role: .destructive) {
                        pendingAction = nil
                        Task { await performCancel() }
                    }
                case .delete:
                    Button("Delete Deployment", role: .destructive) {
                        pendingAction = nil
                        Task { await performDelete() }
                    }
                }
                Button("Keep Deployment", role: .cancel) {
                    pendingAction = nil
                }
            }
        } message: {
            Text(confirmationMessage)
        }
    }

    @ViewBuilder
    private var detailWorkspace: some View {
        if hSize == .regular {
            ViewThatFits(in: .horizontal) {
                HStack(alignment: .top, spacing: 16) {
                    metadataCard
                        .frame(width: 300)
                    eventsCard
                        .frame(minWidth: 420, maxWidth: .infinity)
                }

                compactDetailWorkspace
            }
        } else {
            compactDetailWorkspace
        }
    }

    private var compactDetailWorkspace: some View {
        VStack(spacing: 16) {
            metadataCard
            eventsCard
        }
    }

    private var headerCard: some View {
        VStack(alignment: .leading, spacing: 18) {
            HStack(alignment: .top, spacing: 12) {
                ProjectIcon(domain: project.primaryDomain, name: project.name)

                VStack(alignment: .leading, spacing: 5) {
                    Text(project.name)
                        .font(.title2.weight(.semibold))
                        .foregroundStyle(AppTheme.textPrimary)
                        .lineLimit(1)

                    Text(deployment.url ?? project.primaryDomain ?? "Deployment")
                        .font(.footnote)
                        .foregroundStyle(AppTheme.textSecondary)
                        .lineLimit(1)
                        .truncationMode(.middle)
                }

                Spacer(minLength: 8)

                statusPill(deployment.displayState)
            }

            HStack(spacing: 10) {
                if let url = deployment.url.flatMap({ URL(string: "https://\($0)") }) {
                    openButton("Open", icon: "arrow.up.right", url: url)
                }

                if let inspectorURL = deployment.inspectorUrl.flatMap(URL.init(string:)) {
                    openButton("Inspect", icon: "magnifyingglass", url: inspectorURL)
                }
            }

            if canMutateDeployment {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 10) {
                        actionButton("Redeploy", icon: "arrow.clockwise", tint: AppTheme.textPrimary) {
                            pendingAction = .redeploy
                        }

                        if isCancellableDeployment {
                            actionButton("Cancel", icon: "xmark.circle", tint: AppTheme.warning) {
                                pendingAction = .cancel
                            }
                        }

                        actionButton("Delete", icon: "trash", tint: AppTheme.danger) {
                            pendingAction = .delete
                        }
                    }
                }
            }

            if let actionError = vm.actionError {
                AppFeedbackBanner(
                    title: "Action failed",
                    message: actionError,
                    tint: AppTheme.danger
                )
            } else if let actionSuccessMessage = vm.actionSuccessMessage {
                AppFeedbackBanner(
                    title: "Done",
                    message: actionSuccessMessage,
                    icon: "checkmark.circle.fill",
                    tint: AppTheme.success
                )
            }
        }
        .padding(18)
        .deploymentPanel()
    }

    private var metadataCard: some View {
        infoPanel(title: "Details", icon: "shippingbox.fill") {
            VStack(spacing: 0) {
                detailRow(icon: "scope", title: "Target", value: deployment.displayTarget)

                detailRow(
                    icon: "clock.fill",
                    title: "Created",
                    value: deployment.date?.formatted(.relative(presentation: .named)) ?? "Unknown"
                )

                if let creator = deployment.creator?.username ?? deployment.creator?.email {
                    detailRow(icon: "person.fill", title: "Creator", value: creator)
                }

                if let repo = repositoryName {
                    detailRow(icon: "chevron.left.forwardslash.chevron.right", title: "Repository", value: repo)
                }

                if let branch = deployment.meta?.githubCommitRef {
                    detailRow(icon: "arrow.triangle.branch", title: "Branch", value: branch)
                }

                if let sha = deployment.meta?.githubCommitSha {
                    detailRow(icon: "number", title: "Commit", value: String(sha.prefix(12)))
                }

                if let message = deployment.meta?.githubCommitMessage {
                    detailRow(icon: "text.bubble.fill", title: "Message", value: message)
                }
            }
        }
    }

    private var eventsCard: some View {
        infoPanel(title: "Build Events", icon: "terminal.fill") {
            if vm.isLoadingEvents && !vm.hasLoadedEvents {
                VStack(spacing: 12) {
                    ProgressView()
                        .tint(AppTheme.textSecondary)
                    Text("Loading events")
                        .font(.footnote)
                        .foregroundStyle(AppTheme.textSecondary)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 32)
            } else if let error = vm.error, !vm.hasLoadedEvents {
                VStack(spacing: 10) {
                    Image(systemName: "exclamationmark.triangle.fill")
                        .font(.system(size: 18, weight: .bold))
                        .foregroundStyle(AppTheme.warning)
                    Text(error)
                        .font(.footnote)
                        .foregroundStyle(AppTheme.textSecondary)
                        .multilineTextAlignment(.center)
                }
                .frame(maxWidth: .infinity)
                .padding(.horizontal, 22)
                .padding(.vertical, 28)
            } else if vm.events.isEmpty {
                if let error = vm.error {
                    AppFeedbackBanner(
                        title: "Event refresh failed",
                        message: "\(error) Showing the last successful result.",
                        tint: AppTheme.warning,
                        actionTitle: "Retry"
                    ) {
                        Task { await loadEvents(forceRefresh: true) }
                    }
                    .padding(12)
                }
                Text("No build events returned")
                    .font(.footnote)
                    .foregroundStyle(AppTheme.textSecondary)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 30)
            } else {
                VStack(spacing: 0) {
                    if let error = vm.error {
                        AppFeedbackBanner(
                            title: "Event refresh failed",
                            message: "\(error) Showing the last successful result.",
                            tint: AppTheme.warning,
                            actionTitle: "Retry"
                        ) {
                            Task { await loadEvents(forceRefresh: true) }
                        }
                        .padding(12)
                    }
                    LazyVStack(spacing: 0) {
                        ForEach(vm.events.prefix(80)) { event in
                            eventRow(event)
                        }
                    }
                }
            }
        }
    }

    private var canMutateDeployment: Bool {
        !(deployment.uid?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ?? true)
    }

    private var isCancellableDeployment: Bool {
        ["BUILDING", "INITIALIZING", "QUEUED"].contains(deployment.displayState.uppercased())
    }

    private var confirmationTitle: String {
        switch pendingAction {
        case .redeploy:
            return String(localized: "Redeploy \(project.name)?")
        case .cancel:
            return String(localized: "Cancel this deployment?")
        case .delete:
            return String(localized: "Delete this deployment?")
        case nil:
            return ""
        }
    }

    private var confirmationMessage: String {
        switch pendingAction {
        case .redeploy:
            return String(localized: "Creates a new deployment from this deployment's source and configuration.")
        case .cancel:
            return String(localized: "Stops the in-progress build for this deployment.")
        case .delete:
            return String(localized: "Permanently removes this deployment from Vercel.")
        case nil:
            return ""
        }
    }

    private var repositoryName: String? {
        guard let org = deployment.meta?.githubOrg,
              let repo = deployment.meta?.githubRepo else { return nil }
        return "\(org)/\(repo)"
    }

    private func performRedeploy() async {
        guard let token = authManager.token else { return }
        let ok = await vm.redeploy(
            token: token,
            projectName: project.name,
            deployment: deployment,
            teamId: project.teamId
        )
        if ok {
            await loadEvents(forceRefresh: true)
        }
    }

    private func performCancel() async {
        guard let token = authManager.token else { return }
        let ok = await vm.cancel(
            token: token,
            deployment: deployment,
            teamId: project.teamId
        )
        if ok {
            await loadEvents(forceRefresh: true)
        }
    }

    private func performDelete() async {
        guard let token = authManager.token else { return }
        let ok = await vm.delete(
            token: token,
            deployment: deployment,
            teamId: project.teamId
        )
        if ok {
            dismiss()
        }
    }

    private func loadEvents(forceRefresh: Bool = false) async {
        guard let token = authManager.token else { return }
        await vm.load(
            token: token,
            deployment: deployment,
            teamId: project.teamId,
            forceRefresh: forceRefresh
        )
    }

    private func infoPanel<Content: View>(
        title: String,
        icon: String,
        @ViewBuilder content: () -> Content
    ) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 8) {
                AppIconTile(icon: icon, tint: AppTheme.signal, size: 28)

                Text(LocalizedStringKey(title))
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(AppTheme.textPrimary)

                Spacer()
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 14)

            Divider().overlay(AppTheme.divider)

            content()
        }
        .deploymentPanel()
    }

    private func detailRow(icon: String, title: String, value: String) -> some View {
        HStack(spacing: 10) {
            Image(systemName: icon)
                .font(.caption.weight(.semibold))
                .foregroundStyle(AppTheme.textTertiary)
                .frame(width: 18)

            VStack(alignment: .leading, spacing: 2) {
                Text(LocalizedStringKey(title))
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(AppTheme.textSecondary)
                    .textCase(.uppercase)
                    .tracking(0.7)

                Text(value)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(AppTheme.textPrimary)
                    .lineLimit(2)
                    .truncationMode(.middle)
            }

            Spacer(minLength: 8)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 11)
    }

    private func eventRow(_ event: DeploymentEvent) -> some View {
        HStack(alignment: .top, spacing: 10) {
            Circle()
                .fill(eventColor(event))
                .frame(width: 7, height: 7)
                .padding(.top, 7)

            VStack(alignment: .leading, spacing: 5) {
                HStack(spacing: 7) {
                    Text(event.type)
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(eventColor(event))
                        .textCase(.uppercase)
                        .lineLimit(1)

                    Text(event.date.formatted(.dateTime.hour().minute().second()))
                        .font(.caption2.weight(.semibold).monospacedDigit())
                        .foregroundStyle(AppTheme.textSecondary)
                }

                Text(event.message)
                    .font(.footnote.monospaced())
                    .foregroundStyle(AppTheme.textPrimary)
                    .lineLimit(4)
                    .textSelection(.enabled)
            }

            Spacer(minLength: 0)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 11)
    }

    private func openButton(_ title: String, icon: String, url: URL) -> some View {
        Button {
            UIApplication.shared.open(url)
        } label: {
            HStack(spacing: 7) {
                Image(systemName: icon)
                    .font(.system(size: 10, weight: .semibold))
                Text(LocalizedStringKey(title))
                    .font(.system(size: 13, weight: .bold))
            }
            .foregroundStyle(AppTheme.textPrimary)
            .padding(.horizontal, 13)
            .padding(.vertical, 9)
            .background(AppTheme.surfaceRaised)
            .clipShape(Capsule())
            .overlay(Capsule().strokeBorder(AppTheme.stroke, lineWidth: 0.5))
        }
        .buttonStyle(PressScaleButtonStyle())
    }

    private func actionButton(
        _ title: String,
        icon: String,
        tint: Color,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack(spacing: 7) {
                if vm.isMutating {
                    ProgressView()
                        .controlSize(.mini)
                } else {
                    Image(systemName: icon)
                        .font(.system(size: 10, weight: .semibold))
                }
                Text(LocalizedStringKey(title))
                    .font(.system(size: 13, weight: .bold))
            }
            .foregroundStyle(tint)
            .padding(.horizontal, 13)
            .padding(.vertical, 9)
            .background(AppTheme.surfaceRaised)
            .clipShape(Capsule())
            .overlay(Capsule().strokeBorder(AppTheme.stroke, lineWidth: 0.5))
        }
        .buttonStyle(PressScaleButtonStyle())
        .disabled(vm.isMutating)
    }

    private func statusPill(_ state: String) -> some View {
        AppStatusBadge(text: state.capitalized, tone: .status(state))
    }

    private func eventColor(_ event: DeploymentEvent) -> Color {
        if let statusCode = event.statusCode, statusCode.hasPrefix("5") {
            return AppTheme.danger
        }

        switch event.type.uppercased() {
        case "ERROR", "FATAL", "WARNING":
            return AppTheme.danger
        case "READY", "DONE", "COMPLETE":
            return AppTheme.success
        case "BUILDING", "INITIALIZING", "COMMAND":
            return AppTheme.signal
        default:
            return AppTheme.textSecondary
        }
    }

    private func statusColor(_ state: String) -> Color {
        AppStatusTone.status(state).color
    }
}

private extension View {
    func deploymentPanel() -> some View {
        appSurface()
    }
}
