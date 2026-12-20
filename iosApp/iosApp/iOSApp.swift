import SwiftUI
import UIKit

final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        DeviceServices.shared.install()
        return true
    }
}
@main
struct iOSApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) var delegate
    @Environment(\.scenePhase) var phase
    private func openFamilyWebsite(_ url: URL) {
        guard url.scheme == "https", url.host == "jibin892.github.io",
              url.path == "/daytether-support/update.html" else { return }
        DeviceServices.shared.session.openFamilyLink(link: url.absoluteString)
    }

    var body: some Scene {
        WindowGroup { ContentView()
            .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                if let url = activity.webpageURL { openFamilyWebsite(url) }
            }
            .onOpenURL { url in
                if url.scheme == "https" { openFamilyWebsite(url); return }
                guard url.scheme == "personalhealth" else { return }
                if url.host == "update" { DeviceServices.shared.session.openFamilyLink(link: url.absoluteString); return }
                guard url.host == "reminder",
                      let key = URLComponents(url:url,resolvingAgainstBaseURL:false)?.queryItems?.first(where:{$0.name=="key"})?.value else { return }
                DeviceServices.shared.session.notificationAction(key:key,action:"review")
            } }
            .onChange(of: phase, initial: true) { _, value in
                let services = DeviceServices.shared
                services.session.setAppActive(active: value == .active)
                if value == .active {
                    services.session.setAppVisible(value: true)
                    services.refreshReminderAccess()
                } else if value == .background {
                    services.session.setAppVisible(value: false)
                }
            }
    }
}
