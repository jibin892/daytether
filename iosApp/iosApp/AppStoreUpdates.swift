import Foundation
import StoreKit
import UIKit

@MainActor
final class AppStoreUpdates {
    static let shared = AppStoreUpdates()
    private var visible = false
    private var checking = false
    private var pending: Listing?
    private var retryAfter = Date.distantPast
    private weak var alert: UIAlertController?
    private let defaults = UserDefaults.standard

    private struct Results: Decodable { let results: [Listing] }
    private struct Listing: Decodable {
        let trackId: UInt64
        let bundleId: String
        let version: String
        let minimumOsVersion: String
    }

    func setVisible(_ value: Bool) {
        visible = value
        guard value else {
            alert?.dismiss(animated: false)
            return
        }
        let lastCheck = defaults.object(forKey: "storeLastCheck") as? Date
        if let lastCheck, (0..<86_400).contains(Date().timeIntervalSince(lastCheck)) {
            if let pending { offer(pending) }
            return
        }
        guard !checking, Date() >= retryAfter else { return }
        checking = true
        retryAfter = Date().addingTimeInterval(900)
        Task {
            defer { checking = false }
            do {
                // A production App Store receipt supplies this app's real listing ID.
                guard case .verified(let receipt) = try await AppTransaction.shared,
                      receipt.environment == .production, let id = receipt.appID,
                      receipt.bundleID == Bundle.main.bundleIdentifier,
                      let store = await Storefront.current,
                      let country = Locale(identifier: "und_" + store.countryCode).region?.identifier,
                      country.count == 2 else { return }
                var parts = URLComponents()
                parts.scheme = "https"
                parts.host = "itunes.apple.com"
                parts.path = "/lookup"
                parts.queryItems = [URLQueryItem(name: "id", value: String(id)),
                                    URLQueryItem(name: "country", value: country.lowercased())]
                guard let url = parts.url else { return }
                let configuration = URLSessionConfiguration.ephemeral
                configuration.timeoutIntervalForRequest = 10
                configuration.httpShouldSetCookies = false
                let connection = URLSession(configuration: configuration)
                defer { connection.finishTasksAndInvalidate() }
                let (data, response) = try await connection.data(from: url)
                guard (response as? HTTPURLResponse)?.statusCode == 200 else { return }
                let results = try JSONDecoder().decode(Results.self, from: data).results
                pending = nil
                defaults.set(Date(), forKey: "storeLastCheck")
                let installed = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String
                guard let installed, let listing = results.first(where: { $0.trackId == id && $0.bundleId == receipt.bundleID }),
                      Self.compareVersions(listing.version, installed) == .orderedDescending,
                      let compatible = Self.compareVersions(UIDevice.current.systemVersion, listing.minimumOsVersion),
                      compatible != .orderedAscending else { return }
                pending = listing
                offer(listing)
            } catch { /* The app remains usable offline. A later foreground visit retries. */ }
        }
    }

    static func compareVersions(_ lhs: String, _ rhs: String) -> ComparisonResult? {
        func numbers(_ text: String) -> [Int]? {
            let fields = text.split(separator: ".", omittingEmptySubsequences: false)
            let values = fields.compactMap { field in
                field.allSatisfy({ $0 >= "0" && $0 <= "9" }) ? Int(field) : nil
            }
            return !values.isEmpty && values.count == fields.count ? values : nil
        }
        guard let a = numbers(lhs), let b = numbers(rhs) else { return nil }
        for i in 0..<max(a.count, b.count) {
            let left = i < a.count ? a[i] : 0
            let right = i < b.count ? b[i] : 0
            if left != right { return left < right ? .orderedAscending : .orderedDescending }
        }
        return .orderedSame
    }

    private func offer(_ listing: Listing) {
        guard visible, alert == nil else { return }
        if defaults.string(forKey: "storeOfferedVersion") == listing.version,
           let date = defaults.object(forKey: "storeLastOffer") as? Date,
           (0..<86_400).contains(Date().timeIntervalSince(date)) { return }
        guard let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene })
            .first(where: { $0.activationState == .foregroundActive }),
              let root = scene.keyWindow?.rootViewController, root.presentedViewController == nil,
              let url = URL(string: "https://apps.apple.com/app/id" + String(listing.trackId)) else { return }
        let prompt = UIAlertController(title: "Daytether update available",
            message: "Version " + listing.version + " is available on the App Store.", preferredStyle: .alert)
        prompt.addAction(UIAlertAction(title: "Later", style: .cancel))
        prompt.addAction(UIAlertAction(title: "Open App Store", style: .default) { _ in UIApplication.shared.open(url) })
        alert = prompt
        defaults.set(listing.version, forKey: "storeOfferedVersion")
        defaults.set(Date(), forKey: "storeLastOffer")
        root.present(prompt, animated: true)
    }
}
