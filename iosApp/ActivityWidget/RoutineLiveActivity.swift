import ActivityKit
import SwiftUI
import WidgetKit

private struct RoutineActivityDisplay {
    let state: RoutineActivityAttributes.ContentState
    private var language: String { state.language ?? "en" }
    var isDue: Bool { state.due <= Date() }
    var accent: Color { state.category == "review" ? .orange : .teal }
    var icon: String {
        switch state.category {
        case "wake": return "sunrise.fill"
        case "review": return "heart.text.square.fill"
        default: return "bell.badge.fill"
        }
    }
    var status: String { text(isDue ? "Reminder due" : "Next reminder") }
    var scheduledTime: String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: language)
        formatter.dateFormat = "h:mm a"
        return formatter.string(from: state.due)
    }
    var detail: String? { state.detail?.isEmpty == false ? state.detail : nil }

    func text(_ english: String) -> String {
        switch (language, english) {
        case ("ml", "Due now"): return "ഇപ്പോൾ സമയം"
        case ("ml", "Reminder due"): return "ഓർമ്മപ്പെടുത്തൽ സമയമായി"
        case ("ml", "Now"): return "ഇപ്പോൾ"
        case ("ml", "Next reminder"): return "അടുത്ത ഓർമ്മപ്പെടുത്തൽ"
        case ("ml", "Open reminder"): return "ഓർമ്മപ്പെടുത്തൽ തുറക്കുക"
        case ("ar", "Due now"): return "حان وقت التذكير"
        case ("ar", "Reminder due"): return "حان موعد التذكير"
        case ("ar", "Now"): return "الآن"
        case ("ar", "Next reminder"): return "التذكير التالي"
        case ("ar", "Open reminder"): return "فتح التذكير"
        case ("hi", "Due now"): return "रिमाइंडर का समय"
        case ("hi", "Reminder due"): return "रिमाइंडर का समय हो गया"
        case ("hi", "Now"): return "अब"
        case ("hi", "Next reminder"): return "अगला रिमाइंडर"
        case ("hi", "Open reminder"): return "रिमाइंडर खोलें"
        default: return english
        }
    }
}

@main
struct RoutineLiveActivity: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: RoutineActivityAttributes.self) { context in
            let display = RoutineActivityDisplay(state: context.state)
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 12) {
                    Image(systemName: display.icon)
                        .font(.title3.weight(.semibold))
                        .foregroundStyle(display.accent)
                        .frame(width: 42, height: 42)
                        .background(display.accent.opacity(0.14), in: RoundedRectangle(cornerRadius: 14))
                    VStack(alignment: .leading, spacing: 3) {
                        Text(display.status)
                            .font(.custom("GoogleSans-Medium", size: 12, relativeTo: .caption))
                            .foregroundStyle(display.accent)
                        Text(context.state.title)
                            .font(.custom("GoogleSans-SemiBold", size: 17, relativeTo: .headline))
                            .lineLimit(2)
                            .privacySensitive()
                        if let detail = display.detail {
                            Text(detail)
                                .font(.custom("GoogleSans-Regular", size: 13, relativeTo: .subheadline))
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                                .privacySensitive()
                        }
                    }
                    Spacer(minLength: 4)
                    VStack(alignment: .trailing, spacing: 3) {
                        Text(display.scheduledTime)
                            .font(.custom("GoogleSans-Medium", size: 12, relativeTo: .caption))
                            .foregroundStyle(.secondary)
                        remaining(context, display: display)
                            .font(.custom("GoogleSans-Bold", size: 20, relativeTo: .title2))
                            .monospacedDigit()
                    }
                }
                openReminder(context.state, display: display)
            }
            .padding(16)
            .environment(\.locale, Locale(identifier: context.state.language ?? "en"))
            .environment(\.layoutDirection, context.state.language == "ar" ? .rightToLeft : .leftToRight)
            .activityBackgroundTint(Color.teal.opacity(0.08))
            .widgetURL(display.isDue ? nil : context.state.url)
        } dynamicIsland: { context in
            let display = RoutineActivityDisplay(state: context.state)
            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    Label(display.status, systemImage: display.icon)
                        .font(.custom("GoogleSans-Medium", size: 11, relativeTo: .caption))
                        .foregroundStyle(display.accent)
                        .lineLimit(1)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    VStack(alignment: .trailing, spacing: 2) {
                        Text(display.scheduledTime)
                            .font(.custom("GoogleSans-Medium", size: 10, relativeTo: .caption2))
                            .foregroundStyle(.secondary)
                        remaining(context, display: display)
                            .font(.custom("GoogleSans-SemiBold", size: 15, relativeTo: .subheadline))
                            .monospacedDigit()
                    }
                }
                DynamicIslandExpandedRegion(.bottom) {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(context.state.title)
                            .font(.custom("GoogleSans-SemiBold", size: 16, relativeTo: .headline))
                            .lineLimit(2)
                            .privacySensitive()
                        if let detail = display.detail {
                            Text(detail)
                                .font(.custom("GoogleSans-Regular", size: 12, relativeTo: .subheadline))
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                                .privacySensitive()
                        }
                        openReminder(context.state, display: display)
                    }
                    .environment(\.locale, Locale(identifier: context.state.language ?? "en"))
                    .environment(\.layoutDirection, context.state.language == "ar" ? .rightToLeft : .leftToRight)
                }
            } compactLeading: {
                Image(systemName: display.icon).foregroundStyle(display.accent)
            } compactTrailing: {
                if display.isDue || context.isStale {
                    Text(display.text("Now"))
                        .font(.custom("GoogleSans-Medium", size: 12, relativeTo: .caption))
                        .frame(maxWidth: 54)
                } else {
                    remaining(context, display: display)
                        .font(.custom("GoogleSans-Medium", size: 13, relativeTo: .caption))
                        .monospacedDigit()
                        .frame(maxWidth: 54)
                }
            } minimal: {
                Image(systemName: display.icon).foregroundStyle(display.accent)
            }
            .keylineTint(display.accent)
            .widgetURL(display.isDue ? nil : context.state.url)
        }
    }

    @ViewBuilder
    private func remaining(_ context: ActivityViewContext<RoutineActivityAttributes>, display: RoutineActivityDisplay) -> some View {
        if context.isStale || display.isDue {
            Text(display.text("Due now"))
                .foregroundStyle(display.accent)
        } else {
            Text(timerInterval: Date.distantPast...context.state.due, countsDown: true, showsHours: false)
                .foregroundStyle(display.accent)
                .accessibilityLabel(display.text("Next reminder"))
        }
    }

    @ViewBuilder
    private func openReminder(_ state: RoutineActivityAttributes.ContentState, display: RoutineActivityDisplay) -> some View {
        if let url = state.url {
            Link(destination: url) {
                Label(display.text("Open reminder"), systemImage: "arrow.up.forward.app")
                    .font(.custom("GoogleSans-SemiBold", size: 13, relativeTo: .subheadline))
                    .frame(maxWidth: .infinity, minHeight: 34)
            }
            .buttonStyle(.borderedProminent)
            .tint(display.accent)
        }
    }
}
