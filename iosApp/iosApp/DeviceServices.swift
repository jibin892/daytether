import AlarmKit
import ActivityKit
import Foundation
import HealthKit
import UIKit
import PhotosUI
import Contacts
import ContactsUI
import ImageIO
import UniformTypeIdentifiers
import UserNotifications
import Shared

final class DeviceServices: NSObject, DeviceBridge, UNUserNotificationCenterDelegate, PHPickerViewControllerDelegate, CNContactPickerDelegate, UIDocumentPickerDelegate {
    static let shared = DeviceServices()
    lazy var session = AppSession(device: self)
    private let center = UNUserNotificationCenter.current()
    private let health = HKHealthStore()
    private var allowed = false
    private var alertsDeliverQuietly = false
    private var notificationStatus = "Checking notification settings…"
    private var readings = #"{"message":"Connect Apple Health for steps and active energy, including activity shared by your Apple Watch."}"#
    private var generation = 0
    private var lastSuccessAt = (UserDefaults.standard.object(forKey:"activityLastSuccess") as? NSNumber)?.int64Value
    private var reading = false
    private var historyReadDay: Date?
    private var readingHistory = false
    private var phoneNumberCompletion: ((String) -> Void)?
    private var backupImportCompletion: ((String) -> Void)?
    private var backupExportURL: URL?

    private var scheduling: Task<Void,Never>?
    private var folder: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("PersonalHealth", isDirectory: true)
    }
    func readPlan() -> String? {
        let url = folder.appendingPathComponent("plan.json")
        do { return try String(contentsOf: url, encoding: .utf8) }
        catch let error as NSError where error.domain == NSCocoaErrorDomain && error.code == NSFileReadNoSuchFileError { return nil }
        catch { return "Unreadable local plan" }
    }
    func writePlan(value: String) -> Bool {
        do {
            var directory = folder
            try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
            var values = URLResourceValues()
            values.isExcludedFromBackup = true
            try directory.setResourceValues(values)
            try Data(value.utf8).write(to: directory.appendingPathComponent("plan.json"),
                                      options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
            return true
        } catch { return false }
    }
    func install() {
        center.delegate = self
        let labels: [String: [String: String]] = [
            "en": ["done":"Done", "later":"In 20 minutes", "skip":"Skip this reminder", "stop":"Stop", "break":"Took a break", "end":"End session", "test":"Dismiss test", "testStop":"Stop test alarm"],
            "ml": ["done":"പൂർത്തിയായി", "later":"20 മിനിറ്റിനുശേഷം", "skip":"ഈ ഓർമ്മപ്പെടുത്തൽ ഒഴിവാക്കുക", "stop":"നിർത്തുക", "break":"ഇടവേള എടുത്തു", "end":"സെഷൻ അവസാനിപ്പിക്കുക", "test":"പരീക്ഷണം അടയ്ക്കുക", "testStop":"പരീക്ഷണ അലാറം നിർത്തുക"],
            "ar": ["done":"تم", "later":"بعد 20 دقيقة", "skip":"تخطي هذا التذكير", "stop":"إيقاف", "break":"أخذت استراحة", "end":"إنهاء الجلسة", "test":"إغلاق التنبيه التجريبي", "testStop":"إيقاف المنبه التجريبي"],
            "hi": ["done":"हो गया", "later":"20 मिनट में", "skip":"यह रिमाइंडर छोड़ें", "stop":"रोकें", "break":"ब्रेक लिया", "end":"सेशन समाप्त करें", "test":"टेस्ट रिमाइंडर बंद करें", "testStop":"टेस्ट अलार्म रोकें"]
        ]
        var categories = Set<UNNotificationCategory>()
        for language in ["en", "ml", "ar", "hi"] {
            let copy = labels[language]!
            let done = UNNotificationAction(identifier:"done", title:copy["done"]!)
            let later = UNNotificationAction(identifier:"later", title:copy["later"]!)
            let skip = UNNotificationAction(identifier:"skip", title:copy["skip"]!)
            let stop = UNNotificationAction(identifier:"stop", title:copy["stop"]!)
            let breakTaken = UNNotificationAction(identifier:"breakTaken", title:copy["break"]!)
            let endWork = UNNotificationAction(identifier:"endWork", title:copy["end"]!)
            categories.insert(.init(identifier:"routine_\(language)", actions:[done,later,skip], intentIdentifiers:[]))
            categories.insert(.init(identifier:"test_\(language)", actions:[UNNotificationAction(identifier:"dismissTest", title:copy["test"]!)], intentIdentifiers:[]))
            categories.insert(.init(identifier:"workBreak_\(language)", actions:[breakTaken,endWork], intentIdentifiers:[]))
            categories.insert(.init(identifier:"workBreakRing_\(language)", actions:[breakTaken,stop,endWork], intentIdentifiers:[]))
            categories.insert(.init(identifier:"ring_\(language)", actions:[done,later,stop], intentIdentifiers:[]))
            categories.insert(.init(identifier:"review_\(language)", actions:[], intentIdentifiers:[]))
            categories.insert(.init(identifier:"reviewRing_\(language)", actions:[stop], intentIdentifiers:[]))
            categories.insert(.init(identifier:"testRing_\(language)", actions:[UNNotificationAction(identifier:"stop", title:copy["testStop"]!)], intentIdentifiers:[]))
        }
        center.setNotificationCategories(categories)
        Task { @MainActor in RoutineAlarms.watch() }

    }
    func refreshReminderAccess() {
        let current = session
        center.getNotificationSettings { settings in
            DispatchQueue.main.async {
                self.allowed = [.authorized, .provisional, .ephemeral].contains(settings.authorizationStatus)
                self.alertsDeliverQuietly = settings.authorizationStatus == .provisional || settings.alertSetting != .enabled
                switch settings.authorizationStatus {
                case .notDetermined:
                    self.notificationStatus = "Not set up yet. Allow notifications in Settings for notification fallbacks."
                case .denied:
                    self.notificationStatus = "Off. Turn on Daytether alerts in Settings for notification fallbacks."
                case .provisional:
                    self.notificationStatus = "Deliver Quietly is on. Turn on prominent alerts for reliable notification fallbacks."
                case .authorized, .ephemeral:
                    if settings.alertSetting != .enabled {
                        self.notificationStatus = "Allowed, but notification alerts are off. Turn on alerts in Settings."
                    } else if settings.alertStyle == .none {
                        self.notificationStatus = "Alerts are allowed, but banners are off. Turn on Banners in Settings."
                    } else if settings.soundSetting != .enabled {
                        self.notificationStatus = "Alerts are on, but notification sounds are off."
                    } else {
                        self.notificationStatus = "Notification alerts and sounds are on."
                    }
                    if settings.scheduledDeliverySetting == .enabled {
                        self.notificationStatus += " Scheduled Summary is enabled for Daytether."
                    }
                @unknown default:
                    self.notificationStatus = "Check Daytether notification settings."
                }
                current.refreshStatus()
                current.refreshSchedule(force: true)
            }
        }
    }
    func alarmAccess() -> String {
        guard #available(iOS 26, *) else {
            return "This iOS version shows ringing reminders as notifications. Tap one to open the in-app alarm screen; iOS won’t open it over other apps."
        }
        switch AlarmManager.shared.authorizationState {
        case .authorized:
            let fallbackCount = MainActor.assumeIsolated { RoutineAlarms.notificationFallbackCount }
            if fallbackCount > 0 {
                let quiet = alertsDeliverQuietly ? " Notifications are also set to deliver quietly." : ""
                let fallbackDescription = fallbackCount == 1 ? "1 upcoming ringing reminder" : "\(fallbackCount) upcoming ringing reminders"
                return "AlarmKit is on, but iOS can schedule only a limited number of system alarms. \(fallbackDescription) will arrive as regular notifications instead.\(quiet)"
            }
            return "AlarmKit is on. iOS shows its alarm screen at the scheduled time."
        case .denied:
            return "Alarm access is off. Ringing reminders use regular notifications and can’t open the alarm screen. Enable Alarms for Daytether in Settings."
        default:
            return "Allow Alarms for Daytether to use the iOS alarm screen. Without it, ringing reminders arrive as regular notifications."
        }
    }
    func alarmDiagnostics() -> String {
        let focusStatus: String
        if #available(iOS 26, *), AlarmManager.shared.authorizationState == .authorized {
            focusStatus = "Focus / Do Not Disturb: AlarmKit alarms override Focus and Silent Mode. Notification fallbacks may still be silenced; check Settings > Focus."
        } else {
            focusStatus = "Focus / Do Not Disturb: Apps can’t see the active Focus. Regular notification alarms may be silenced; check Settings > Focus."
        }
        return [
            "Notifications: \(notificationStatus)",
            "Alarm access: \(alarmAccess())",
            focusStatus,
            "Alarm volume: iOS doesn’t expose it to apps. Check Settings > Sounds & Haptics."
        ].joined(separator: "\n")
    }
    func canTestAlarm() -> Bool {
        if #available(iOS 26, *) { return AlarmManager.shared.authorizationState == .authorized || allowed }
        return allowed
    }
    func breakAlarmsAllowed() -> Bool {
        if #available(iOS 26, *) { return AlarmManager.shared.authorizationState == .authorized }
        return allowed
    }
    func requestAlarmAccess() {
        Task { @MainActor in
            if #available(iOS 26, *) {
                let manager = AlarmManager.shared
                if manager.authorizationState == .denied {
                    if let url=URL(string:UIApplication.openSettingsURLString) { _ = await UIApplication.shared.open(url) }
                } else if manager.authorizationState != .authorized { _ = try? await manager.requestAuthorization() }
            }
            let settings = await center.notificationSettings()
            var notificationsGranted = [.authorized, .provisional, .ephemeral].contains(settings.authorizationStatus)
            if settings.authorizationStatus == .notDetermined {
                notificationsGranted = (try? await center.requestAuthorization(options:[.alert,.sound])) == true
            }
            else if #unavailable(iOS 26), settings.authorizationStatus == .denied { askNotifications() }
            if notificationsGranted { offerLiveActivitiesSettingsIfNeeded() }
            refreshReminderAccess()
        }
    }
    func clearAlert(key: String) {
        // DeviceBridge is invoked on the main thread, including notification responses.
        MainActor.assumeIsolated { RoutineAlarms.stop(key) }
        center.removeDeliveredNotifications(withIdentifiers: ["ph." + key])
    }
    func clearDeviceExtras() {
        MainActor.assumeIsolated { RoutineAlarms.reset() }
        center.removeAllDeliveredNotifications()
        UserDefaults.standard.removeObject(forKey:"requestedActivity")
        UserDefaults.standard.removeObject(forKey:"activityLastSuccess")
        historyReadDay=nil
        lastSuccessAt=nil
        publishHealth([:],"Connect Apple Health to read device activity.")
    }
    func notificationsAllowed() -> Bool { allowed }
    func canOpenDoNotDisturbSettings() -> Bool { false }
    func openDoNotDisturbSettings() {}
    func liveUpdatesSupported() -> Bool {
        if #available(iOS 16.1, *) { return true }
        return false
    }
    func liveUpdatesAllowed() -> Bool {
        if #available(iOS 16.1, *) { return ActivityAuthorizationInfo().areActivitiesEnabled }
        return false
    }
    func openLiveUpdatesSettings() {
        Task { @MainActor in
            if let url = URL(string: UIApplication.openSettingsURLString) {
                _ = await UIApplication.shared.open(url)
            }
        }
    }
    func askNotifications() {
        center.getNotificationSettings { settings in
            if settings.authorizationStatus == .notDetermined {
                self.center.requestAuthorization(options: [.alert,.sound]) { granted,_ in
                    DispatchQueue.main.async {
                        self.refreshReminderAccess()
                        if granted { Task { @MainActor in self.offerLiveActivitiesSettingsIfNeeded() } }
                    }
                }
            } else if let url = URL(string: UIApplication.openNotificationSettingsURLString) {
                DispatchQueue.main.async { UIApplication.shared.open(url) }
            }
        }
    }
    @MainActor
    private func offerLiveActivitiesSettingsIfNeeded() {
        guard #available(iOS 16.1, *), session.wantsLiveUpdates(),
              !ActivityAuthorizationInfo().areActivitiesEnabled,
              !UserDefaults.standard.bool(forKey: "askedLiveActivitiesSettings") else { return }
        UserDefaults.standard.set(true, forKey: "askedLiveActivitiesSettings")
        session.offerLiveUpdatesPrompt(continueAlarm: false)
    }
    func schedule(payload: String) {
        guard let alerts = try? JSONDecoder().decode([PlannedAlert].self, from: Data(payload.utf8)) else { return }
        generation += 1
        let revision = generation
        let previous = scheduling
        scheduling = Task { @MainActor in
            await previous?.value
            guard self.generation == revision else { return }
            let native = await RoutineAlarms.reconcile(alerts)
            guard self.generation == revision else { return }
            self.session.refreshStatus()
            await RoutineCountdown.refresh(alerts.first { $0.live == true && $0.date > Date() })
            let pending = await center.pendingNotificationRequests()
            guard self.generation == revision else { return }
            let local = alerts.filter { !native.contains($0.key) }
            let ids = Set(local.map { "ph." + $0.key })
            let obsolete = pending.filter { request in
                guard request.identifier.hasPrefix("ph."), !ids.contains(request.identifier) else { return false }
                if let at = request.content.userInfo["at"] as? NSNumber, let key = request.content.userInfo["key"] as? String,
                   (0...120).contains(Date().timeIntervalSince1970-at.doubleValue/1000),
                   session.waitingForDelivery(key:key,at:at.int64Value) { return false }
                return true
            }
            center.removePendingNotificationRequests(withIdentifiers: obsolete.map(\.identifier))
            guard self.allowed else { return }
            let byId = Dictionary(uniqueKeysWithValues: pending.map { ($0.identifier,$0.content) })
            for item in local where item.date > Date() {
                guard self.generation == revision else { return }
                let id = "ph." + item.key
                let ringing = item.ring == true
                let categoryBase = item.category == "test" ? (ringing ? "testRing" : "test") : item.category == "workBreak" ? (ringing ? "workBreakRing" : "workBreak") :
                    ((item.category == "review" || item.category == "workEnd") ? (ringing ? "reviewRing" : "review") : (ringing ? "ring" : "routine"))
                let language = ["ml", "ar", "hi"].contains(item.language ?? "en") ? item.language! : "en"
                let category = "\(categoryBase)_\(language)"
                if let old = byId[id], (old.userInfo["at"] as? NSNumber)?.int64Value == item.whenMs,
                   (old.userInfo["silent"] as? Bool ?? false) == (item.silent == true),
                   (old.userInfo["ringUntil"] as? NSNumber)?.int64Value == item.ringUntil,
                   old.title == item.title, old.body == item.body, old.categoryIdentifier == category { continue }
                let content = UNMutableNotificationContent()
                content.title = item.title
                content.body = item.body
                if item.silent == true {
                    content.interruptionLevel = .passive
                } else {
                    content.sound = ringing ? .init(named: .init(rawValue:"routine-alarm.caf")) : .default
                }
                content.categoryIdentifier = category
                content.userInfo = ["key":item.key, "at":item.whenMs, "ring":ringing, "silent":item.silent == true]
                if let cutoff = item.ringUntil { content.userInfo["ringUntil"] = cutoff }
                var calendar = Calendar(identifier:.gregorian)
                calendar.timeZone = TimeZone(secondsFromGMT:0)!
                let fireDate = Date(timeIntervalSince1970: ceil(item.date.timeIntervalSince1970))
                var parts = calendar.dateComponents([.year,.month,.day,.hour,.minute,.second], from:fireDate)
                parts.timeZone = calendar.timeZone
                let trigger = UNCalendarNotificationTrigger(dateMatching:parts,repeats:false)
                do { try await center.add(.init(identifier:id,content:content,trigger:trigger)) }
                catch { NSLog("Could not schedule a local reminder") }
            }
        }
    }
    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
                                withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        let info = notification.request.content.userInfo
        DispatchQueue.main.async {
            if info["silent"] as? Bool == true { completionHandler([.list]); return }
            if let cutoff = info["ringUntil"] as? NSNumber,
               Date().timeIntervalSince1970 * 1000 >= cutoff.doubleValue { completionHandler([]); return }
            if info["ring"] as? Bool == true, let key = info["key"] as? String, let at = info["at"] as? NSNumber,
               self.session.isCurrentAlarm(key:key,at:at.int64Value) {
                self.session.presentAlarm(key:key)
                completionHandler([.sound,.list])
            } else { completionHandler([.banner,.list,.sound]) }
        }
    }
    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
                                withCompletionHandler completionHandler: @escaping () -> Void) {
        DispatchQueue.main.async {
            defer { completionHandler() }
            let info = response.notification.request.content.userInfo
            guard let key = info["key"] as? String else { return }
            let action = response.actionIdentifier
            if let at = info["at"] as? NSNumber,
               !self.session.matchesOccurrence(key:key,at:at.int64Value) { return }
            if action == "stop" { self.session.handleAlarm(key:key,action:"stop"); return }
            if action == UNNotificationDefaultActionIdentifier && info["ring"] as? Bool == true { self.session.presentAlarm(key:key) }
            else if action == UNNotificationDefaultActionIdentifier || ["done","later","skip","breakTaken","endWork","dismissTest"].contains(action) {
                self.session.notificationAction(key:key,action:action == UNNotificationDefaultActionIdentifier ? "review" : action)
            }
            self.session.refreshSchedule(force:true)
        }
    }
    private var photoPersonID: String?
    func choosePersonPhoto(personId: String) {
        guard photoPersonID == nil, let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene })
            .first(where: { $0.activationState == .foregroundActive }),
              var controller = scene.windows.first(where: { $0.isKeyWindow })?.rootViewController else { return }
        while let presented = controller.presentedViewController { controller = presented }
        var config = PHPickerConfiguration()
        config.filter = .images
        config.selectionLimit = 1
        let picker = PHPickerViewController(configuration: config)
        photoPersonID = personId
        picker.delegate = self
        controller.present(picker, animated: true)
    }
    func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
        let id = photoPersonID
        photoPersonID = nil
        picker.dismiss(animated: true)
        guard let id, let provider = results.first?.itemProvider else { return }
        provider.loadFileRepresentation(forTypeIdentifier: UTType.image.identifier) { url, _ in
            let photo = url.flatMap(Self.profileThumbnail)
            DispatchQueue.main.async {
                if let photo { self.session.setPersonPhoto(personId: id, photo: photo) }
                else { self.session.reminderNotice(message: "Couldn’t open this photo. Try another image.") }
            }
        }
    }
    private static func profileThumbnail(_ url: URL) -> String? {
        guard let source = CGImageSourceCreateWithURL(url as CFURL, nil),
              let image = CGImageSourceCreateThumbnailAtIndex(source, 0, [
                kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceCreateThumbnailWithTransform: true,
                kCGImageSourceThumbnailMaxPixelSize: 512] as CFDictionary) else { return nil }
        let side = min(image.width, image.height)
        guard let crop = image.cropping(to: CGRect(x: (image.width - side)/2, y: (image.height - side)/2,
            width: side, height: side)) else { return nil }
        let pixels = min(256, side)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        let rect = CGRect(x: 0, y: 0, width: pixels, height: pixels)
        let jpeg = UIGraphicsImageRenderer(size: rect.size, format: format).jpegData(withCompressionQuality: 0.82) { _ in
            UIColor.white.setFill()
            UIRectFill(rect)
            UIImage(cgImage: crop).draw(in: rect)
        }
        return jpeg.base64EncodedString()
    }
    func shareText(text: String) {
        presentShare(items: [text])
    }
    func exportBackup(filename: String, contents: String) {
        guard let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene })
            .first(where: { $0.activationState == .foregroundActive }),
              var controller = scene.windows.first(where: { $0.isKeyWindow })?.rootViewController else {
            session.reminderNotice(message: "Open Daytether again to save your backup.")
            return
        }
        while let presented = controller.presentedViewController { controller = presented }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(URL(fileURLWithPath: filename).lastPathComponent)
        do {
            try Data(contents.utf8).write(to: url, options: .atomic)
            backupExportURL = url
            let picker = UIDocumentPickerViewController(forExporting: [url], asCopy: true)
            picker.delegate = self
            controller.present(picker, animated: true)
        } catch {
            session.reminderNotice(message: "Could not prepare the backup file. Try again.")
        }
    }
    func importBackup(onSelected: @escaping (String) -> Void) {
        guard backupImportCompletion == nil,
              let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene })
                .first(where: { $0.activationState == .foregroundActive }),
              var controller = scene.windows.first(where: { $0.isKeyWindow })?.rootViewController else { return }
        while let presented = controller.presentedViewController { controller = presented }
        let picker = UIDocumentPickerViewController(forOpeningContentTypes: [.json, .plainText], asCopy: true)
        picker.delegate = self
        backupImportCompletion = onSelected
        controller.present(picker, animated: true)
    }
    func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
        if let completion = backupImportCompletion {
            backupImportCompletion = nil
            guard let url = urls.first else { return }
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            do {
                let data = try Data(contentsOf: url)
                guard data.count <= 64 * 1024 * 1024, let contents = String(data: data, encoding: .utf8) else {
                    session.reminderNotice(message: "That backup is too large or isn’t readable text.")
                    return
                }
                completion(contents)
            } catch {
                session.reminderNotice(message: "Could not read that backup file. Choose a Daytether JSON backup.")
            }
            return
        }
        if let url = backupExportURL {
            backupExportURL = nil
            try? FileManager.default.removeItem(at: url)
            if !urls.isEmpty { session.reminderNotice(message: "Backup saved. Keep it somewhere private.") }
        }
    }
    func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) {
        backupImportCompletion = nil
        if let url = backupExportURL { try? FileManager.default.removeItem(at: url) }
        backupExportURL = nil
    }
    func choosePhoneContact(onSelected: @escaping (String) -> Void) {
        guard phoneNumberCompletion == nil,
              let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene })
                .first(where: { $0.activationState == .foregroundActive }),
              var controller = scene.windows.first(where: { $0.isKeyWindow })?.rootViewController else { return }
        while let presented = controller.presentedViewController { controller = presented }
        let picker = CNContactPickerViewController()
        picker.delegate = self
        picker.displayedPropertyKeys = [CNContactPhoneNumbersKey]
        picker.predicateForEnablingContact = NSPredicate(format: "phoneNumbers.@count > 0")
        picker.predicateForSelectionOfContact = NSPredicate(value: false)
        picker.predicateForSelectionOfProperty = NSPredicate(format: "key == %@", CNContactPhoneNumbersKey)
        phoneNumberCompletion = onSelected
        controller.present(picker, animated: true)
    }
    func contactPicker(_ picker: CNContactPickerViewController, didSelect contactProperty: CNContactProperty) {
        guard let phone = contactProperty.value as? CNPhoneNumber else { return }
        let completion = phoneNumberCompletion
        phoneNumberCompletion = nil
        completion?(phone.stringValue)
    }
    func contactPickerDidCancel(_ picker: CNContactPickerViewController) {
        phoneNumberCompletion = nil
    }
    func shareToWhatsApp(phoneNumber: String?, text: String) {
        let digits = phoneNumber.flatMap { number -> String? in
            let value = number.filter { $0.isASCII && $0.isNumber }
            return (7...15).contains(value.count) ? value : nil
        }
        guard let appURL = URL(string: "whatsapp://send"), UIApplication.shared.canOpenURL(appURL) else {
            presentShare(items: [text])
            return
        }
        var components = URLComponents()
        components.scheme = "https"
        components.host = "wa.me"
        components.path = digits.map { "/\($0)" } ?? "/"
        components.queryItems = [URLQueryItem(name: "text", value: text)]
        guard let url = components.url else { presentShare(items: [text]); return }
        UIApplication.shared.open(url) { opened in
            if !opened { self.presentShare(items: [text]) }
        }
    }
    func openPhoneCall(number: String) {
        let safeNumber = number.filter { $0.isNumber || $0 == "+" }
        guard !safeNumber.isEmpty, let url = URL(string: "tel:\(safeNumber)") else { return }
        UIApplication.shared.open(url)
    }
    func sendTextMessage(number: String, message: String) {
        let safeNumber = number.filter { $0.isNumber || $0 == "+" }
        guard !safeNumber.isEmpty else { return }
        var components = URLComponents()
        components.scheme = "sms"
        components.path = safeNumber
        components.queryItems = [URLQueryItem(name: "body", value: message)]
        guard let url = components.url else { shareText(text: message); return }
        UIApplication.shared.open(url) { opened in
            if !opened { self.shareText(text: message) }
        }
    }
    func openInstagramChat(handle: String) {
        let username = handle.trimmingCharacters(in: .whitespacesAndNewlines)
            .trimmingCharacters(in: CharacterSet(charactersIn: "@"))
            .filter { $0.isASCII && ($0.isLetter || $0.isNumber || $0 == "." || $0 == "_") }
        guard !username.isEmpty,
              let url = URL(string: "https://ig.me/m/\(username)") else { return }
        UIApplication.shared.open(url)
    }
    func shareFamilyUpdate(caption: String, link: String) {
        shareText(text: caption + "\n" + link)
    }
    private func presentShare(items: [Any]) {
        guard let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene })
            .first(where: { $0.activationState == .foregroundActive }),
              var controller = scene.windows.first(where: { $0.isKeyWindow })?.rootViewController else { return }
        while let presented = controller.presentedViewController { controller = presented }
        let sheet = UIActivityViewController(activityItems: items, applicationActivities: nil)
        sheet.popoverPresentationController?.sourceView = controller.view
        sheet.popoverPresentationController?.sourceRect = CGRect(x:controller.view.bounds.midX,y:controller.view.bounds.midY,width:1,height:1)
        controller.present(sheet, animated: true)
    }
    func setStoreUpdateScreen(visible: Bool) {
        DispatchQueue.main.async { AppStoreUpdates.shared.setVisible(visible) }
    }
    func healthReadings() -> String { readings }
    func refreshActivityReadings() {
        if UserDefaults.standard.bool(forKey: "requestedActivity") { readHealth() }
    }
    func connectHealth() {
        guard HKHealthStore.isHealthDataAvailable() else { publishHealth([:], "Apple Health is unavailable on this device."); return }
        let types: Set<HKObjectType> = [HKQuantityType(.stepCount), HKQuantityType(.activeEnergyBurned)]
        health.requestAuthorization(toShare: [], read: types) { success,_ in DispatchQueue.main.async {
            if success {
                UserDefaults.standard.set(true,forKey:"requestedActivity")
                self.readHealth()
            } else { self.publishHealth([:], "No Apple Health readings available.") }
        }}
    }
    private func publishHealth(_ values: [String: Any], _ message: String) {
        var payload = values
        payload["message"] = message
        let at = Int64(Date().timeIntervalSince1970 * 1000)
        if values["steps"] != nil || values["energy"] != nil {
            lastSuccessAt = at
            UserDefaults.standard.set(at, forKey:"activityLastSuccess")
        }
        payload["at"] = at
        payload["automatic"] = UserDefaults.standard.bool(forKey: "requestedActivity")
        payload["lastSuccessAt"] = lastSuccessAt
        if let data = try? JSONSerialization.data(withJSONObject: payload),
           let json = String(data:data,encoding:.utf8) { readings = json; session.refreshStatus() }
    }
    private func readActivityHistory(ending end: Date, calendar: Calendar) {
        guard historyReadDay != end, !readingHistory, let start = calendar.date(byAdding: .day, value: -29, to: end) else { return }
        readingHistory = true
        let format = DateFormatter()
        format.calendar = Calendar(identifier: .gregorian)
        format.locale = Locale(identifier: "en_US_POSIX")
        format.timeZone = calendar.timeZone
        format.dateFormat = "yyyy-MM-dd"
        let predicate = HKQuery.predicateForSamples(withStart: start, end: end, options: [])
        var rows = [String: [String: Any]]()
        let group = DispatchGroup()
        var success = true
        for (name, type, unit) in [("steps", HKQuantityType(.stepCount), HKUnit.count()),
                                   ("energy", HKQuantityType(.activeEnergyBurned), HKUnit.kilocalorie())] {
            group.enter()
            let query = HKStatisticsCollectionQuery(quantityType: type, quantitySamplePredicate: predicate,
                options: .cumulativeSum, anchorDate: end, intervalComponents: DateComponents(day: 1))
            query.initialResultsHandler = { _, collection, error in
                DispatchQueue.main.async {
                    defer { group.leave() }
                    guard let collection, error == nil else { success = false; return }
                    collection.enumerateStatistics(from: start, to: end) { item, _ in
                        guard item.startDate < end, let amount = item.sumQuantity()?.doubleValue(for: unit),
                              amount.isFinite, amount >= 0 else { return }
                        let day = format.string(from: item.startDate)
                        if name == "steps" { rows[day, default: [:]][name] = Int64(amount.rounded()) }
                        else { rows[day, default: [:]][name] = amount }
                    }
                }
            }
            health.execute(query)
        }
        group.notify(queue: .main) {
            self.readingHistory = false
            guard UserDefaults.standard.bool(forKey: "requestedActivity") else { return }
            if success { self.historyReadDay = end }
            if let data = try? JSONSerialization.data(withJSONObject: rows), let json = String(data: data, encoding: .utf8) {
                self.session.receiveActivityHistory(json: json)
            }
        }
    }
    private func readHealth() {
        guard HKHealthStore.isHealthDataAvailable(), !reading else { return }
        reading = true
        let now = Date()
        readActivityHistory(ending: Calendar.current.startOfDay(for: now), calendar: .current)
        let predicate = HKQuery.predicateForSamples(withStart: Calendar.current.startOfDay(for: now), end: now, options: .strictStartDate)
        func sum(_ type: HKQuantityType, _ unit: HKUnit, _ receive: @escaping (Double?) -> Void) {
            let query = HKStatisticsQuery(quantityType:type,quantitySamplePredicate:predicate,options:.cumulativeSum) { _,result,_ in
                DispatchQueue.main.async { receive(result?.sumQuantity()?.doubleValue(for:unit)) }
            }
            health.execute(query)
        }
        sum(HKQuantityType(.stepCount), .count()) { steps in
            sum(HKQuantityType(.activeEnergyBurned), .kilocalorie()) { energy in
                var fields: [String:Any] = [:]
                if let steps { fields["steps"] = Int64(steps) }
                if let energy { fields["energy"] = energy }
                self.reading = false
                guard UserDefaults.standard.bool(forKey:"requestedActivity") else { return }
                self.publishHealth(fields,fields.isEmpty ? "No readings available for today." : "Apple Health · today")
            }
        }
    }
}
