import ActivityKit
import UIKit

@MainActor
enum RoutineCountdown {
    private static var pendingStart: Task<Void, Never>?

    static func refresh(_ next: PlannedAlert?) async {
        let activities = Activity<RoutineActivityAttributes>.activities.filter {
            $0.activityState != .ended && $0.activityState != .dismissed
        }
        guard let item = next, ActivityAuthorizationInfo().areActivitiesEnabled else {
            pendingStart?.cancel()
            pendingStart = nil
            for activity in activities { await activity.end(nil, dismissalPolicy: .immediate) }
            return
        }

        let state = RoutineActivityAttributes.ContentState(
            key: item.key,
            title: item.title,
            due: item.date,
            detail: item.body,
            category: item.category,
            language: item.language ?? "en"
        )
        let content = ActivityContent(state: state, staleDate: item.date)
        let start = max(Date(), item.date.addingTimeInterval(-2 * 60))

        if let current = activities.first, current.content.state.key == item.key,
           current.content.state.due == item.date {
            for extra in activities.dropFirst() { await extra.end(nil, dismissalPolicy: .immediate) }
            pendingStart?.cancel()
            pendingStart = nil
            if current.content.state != state { await current.update(content) }
            return
        }

        pendingStart?.cancel()
        pendingStart = nil
        for activity in activities { await activity.end(nil, dismissalPolicy: .immediate) }

        if #available(iOS 26.0, *), start > Date().addingTimeInterval(1) {
            let message = startMessage(item.language ?? "en")
            let alert = AlertConfiguration(
                title: LocalizedStringResource(stringLiteral: item.title),
                body: LocalizedStringResource(stringLiteral: message),
                sound: .default
            )
            do {
                _ = try Activity.request(
                    attributes: RoutineActivityAttributes(),
                    content: content,
                    pushType: nil,
                    style: .standard,
                    alertConfiguration: alert,
                    start: start
                )
            } catch {
                NSLog("Could not schedule a reminder Live Activity")
            }
        } else if #available(iOS 26.0, *) {
            _ = try? Activity.request(attributes: RoutineActivityAttributes(), content: content, pushType: nil)
        } else if start <= Date().addingTimeInterval(1) {
            guard UIApplication.shared.applicationState == .active else { return }
            _ = try? Activity.request(attributes: RoutineActivityAttributes(), content: content, pushType: nil)
        } else {
            // Earlier iOS versions cannot request a background scheduled start. If the app
            // stays open, begin the countdown at the same two-minute point as Android.
            pendingStart = Task { @MainActor in
                do { try await Task.sleep(for: .seconds(start.timeIntervalSinceNow)) }
                catch { return }
                guard !Task.isCancelled,
                      UIApplication.shared.applicationState == .active,
                      item.date > Date() else { return }
                _ = try? Activity.request(attributes: RoutineActivityAttributes(), content: content, pushType: nil)
                pendingStart = nil
            }
        }
    }

    private static func startMessage(_ language: String) -> String {
        switch language {
        case "ml": return "ഓർമ്മപ്പെടുത്തൽ 2 മിനിറ്റിനുള്ളിൽ തുടങ്ങും."
        case "ar": return "يبدأ التذكير خلال دقيقتين."
        case "hi": return "रिमाइंडर 2 मिनट में शुरू होगा।"
        default: return "Your reminder starts in 2 minutes."
        }
    }
}
