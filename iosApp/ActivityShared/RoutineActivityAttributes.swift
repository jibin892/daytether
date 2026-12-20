import ActivityKit
import Foundation

struct RoutineActivityAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        let key: String
        let title: String
        let due: Date
        let detail: String?
        let category: String?
        let language: String?
        var url: URL? {
            var link = URLComponents()
            link.scheme = "personalhealth"
            link.host = "reminder"
            link.queryItems = [.init(name: "key", value: key)]
            return link.url
        }
    }
}
