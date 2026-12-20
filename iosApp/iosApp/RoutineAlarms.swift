import AlarmKit
import AppIntents
import Foundation
import SwiftUI
import UIKit

struct PlannedAlert: Decodable, Sendable {
    let key, title, body, category: String
    let language: String?
    let whenMs: Int64
    let ring, live: Bool?
    let silent: Bool?
    let ringUntil: Int64?
    var date: Date { Date(timeIntervalSince1970: Double(whenMs) / 1000) }
}

@available(iOS 26, *)
private struct RoutineAlarmMetadata: AlarmMetadata {}

@available(iOS 26, *)
struct OpenRoutineAlarm: LiveActivityIntent {
    static let title: LocalizedStringResource = "Open reminder"
    static let isDiscoverable = false
    static let openAppWhenRun = true
    @Parameter(title: "Routine") var key: String
    @Parameter(title: "Scheduled time") var stamp: String
    init() {}
    init(_ item: PlannedAlert) { key = item.key; stamp = String(item.whenMs) }
    @MainActor func perform() async throws -> some IntentResult {
        if let at = Int64(stamp), DeviceServices.shared.session.isCurrentAlarm(key: key, at: at) {
            DeviceServices.shared.session.presentAlarm(key: key)
        }
        return .result()
    }
}

@available(iOS 26, *)
struct StopRoutineAlarm: LiveActivityIntent {
    static let title: LocalizedStringResource = "Stop reminder"
    static let isDiscoverable = false
    @Parameter(title: "Routine") var key: String
    @Parameter(title: "Scheduled time") var stamp: String
    init() {}
    init(_ item: PlannedAlert) { key = item.key; stamp = String(item.whenMs) }
    @MainActor func perform() async throws -> some IntentResult {
        if let at = Int64(stamp), DeviceServices.shared.session.isCurrentAlarm(key:key,at:at) {
            DeviceServices.shared.session.handleAlarm(key:key,action:"stop")
        }
        return .result()
    }
}

@MainActor
enum RoutineAlarms {
    static private(set) var notificationFallbackCount = 0
    private struct Registration: Codable {
        let id: UUID
        let at: Int64
        let title: String
        let ringUntil: Int64?
    }
    private static let storage = "routineAlarmRegistrations.v1"
    private static var entries = (UserDefaults.standard.data(forKey: storage).flatMap {
        try? JSONDecoder().decode([String:Registration].self, from: $0)
    }) ?? [:]
    private static func save() {
        if let data = try? JSONEncoder().encode(entries) { UserDefaults.standard.set(data, forKey: storage) }
    }
    static func stop(_ key: String) {
        guard #available(iOS 26, *), let entry = entries.removeValue(forKey: key) else { return }
        try? AlarmManager.shared.stop(id: entry.id)
        try? AlarmManager.shared.cancel(id: entry.id)
        save()
    }
    static func reset() {
        for key in Array(entries.keys) { stop(key) }
        // A wake alarm scheduled by an earlier app version may still be pending.
        if #available(iOS 26, *), let old = UserDefaults.standard.string(forKey: "personalHealthNextWake"),
           let id = UUID(uuidString: old) {
            try? AlarmManager.shared.cancel(id: id)
            UserDefaults.standard.removeObject(forKey: "personalHealthNextWake")
        }
    }
    static func watch() {
        guard #available(iOS 26, *) else { return }
        Task { @MainActor in
            var showing: Set<UUID> = []
            var watchingExpiry: Set<UUID> = []
            for await alarms in AlarmManager.shared.alarmUpdates {
                let active = Set(alarms.filter { $0.state == .alerting }.map(\.id))
                for (key, entry) in entries where active.subtracting(watchingExpiry).contains(entry.id) {
                    guard let cutoff = entry.ringUntil else { continue }
                    Task { @MainActor in
                        let remaining = Double(cutoff) / 1000 - Date().timeIntervalSince1970
                        if remaining > 0 { try? await Task.sleep(for: .seconds(remaining)) }
                        if entries[key]?.id == entry.id {
                            stop(key)
                            DeviceServices.shared.session.stopIfShowing(key: key)
                        }
                    }
                }
                watchingExpiry = active
                if UIApplication.shared.applicationState == .active {
                    for (key, entry) in entries where active.subtracting(showing).contains(entry.id) {
                        if DeviceServices.shared.session.isCurrentAlarm(key: key, at: entry.at) {
                            DeviceServices.shared.session.presentAlarm(key: key)
                        }
                    }
                    showing = active
                } else { showing = [] }
            }
        }
    }
    /// The remaining occurrences use local notifications if AlarmKit is unavailable or at capacity.
    static func reconcile(_ alerts: [PlannedAlert]) async -> Set<String> {
        guard #available(iOS 26, *) else { return [] }
        let ringing = alerts.filter { $0.ring == true && $0.date > Date() }
        guard AlarmManager.shared.authorizationState == .authorized else {
            notificationFallbackCount = ringing.count
            return []
        }
        let manager = AlarmManager.shared
        guard let registered = try? manager.alarms else {
            notificationFallbackCount = ringing.count
            return []
        }
        let states = Dictionary(uniqueKeysWithValues: registered.map { ($0.id, $0.state) })
        let wanted = Array(ringing.prefix(24))
        var fallbackCount = ringing.count - wanted.count
        let keys = Set(wanted.map(\.key))
        for (key, entry) in entries where !keys.contains(key) {
            let justDue = (0...120).contains(Date().timeIntervalSince1970 - Double(entry.at)/1000)
            if (states[entry.id] == .alerting || (states[entry.id] != nil && justDue)),
               DeviceServices.shared.session.isCurrentAlarm(key:key,at:entry.at) { continue }
            stop(key)
        }
        var result: Set<String> = []
        for (index, item) in wanted.enumerated() {
            if let previous = entries[item.key], previous.at == item.whenMs, previous.title == item.title,
               previous.ringUntil == item.ringUntil, states[previous.id] != nil {
                result.insert(item.key)
                continue
            }
            stop(item.key)
            let open = AlarmButton(text: "Actions", textColor: .white, systemImageName: "arrow.up.forward.app")
            let title = LocalizedStringResource(stringLiteral: item.title)
            let alert: AlarmPresentation.Alert
            if #available(iOS 26.1, *) {
                alert = .init(title: title, secondaryButton: open, secondaryButtonBehavior: .custom)
            } else {
                alert = .init(title: title, stopButton: .init(text: "Stop", textColor: .white, systemImageName: "stop.fill"),
                              secondaryButton: open, secondaryButtonBehavior: .custom)
            }
            let attrs = AlarmAttributes<RoutineAlarmMetadata>(presentation: .init(alert: alert), tintColor: .indigo)
            let id = UUID()
            do {
                _ = try await manager.schedule(id: id, configuration: .alarm(schedule: .fixed(item.date),
                    attributes: attrs, stopIntent: StopRoutineAlarm(item), secondaryIntent: OpenRoutineAlarm(item)))
                entries[item.key] = Registration(id: id, at: item.whenMs, title: item.title, ringUntil: item.ringUntil)
                save()
                result.insert(item.key)
            } catch AlarmManager.AlarmError.maximumLimitReached {
                fallbackCount += wanted.count - index
                break
            } catch {
                fallbackCount += 1
            }
        }
        notificationFallbackCount = fallbackCount
        return result
    }
}
