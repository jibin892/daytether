import SwiftUI
import Shared

private final class WindowAppearance: ObservableObject {
    @Published var scheme: ColorScheme?

    func update(_ appearance: String) {
        switch appearance {
        case "DARK": scheme = .dark
        case "LIGHT": scheme = .light
        default: scheme = nil
        }
    }
}

private struct ComposeView: UIViewControllerRepresentable {
    let onAppearanceChange: (String) -> Void

    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController(session: DeviceServices.shared.session, onAppearanceChange: onAppearanceChange)
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

struct ContentView: View {
    @StateObject private var appearance = WindowAppearance()

    var body: some View {
        ComposeView(onAppearanceChange: appearance.update)
            .ignoresSafeArea()
            .preferredColorScheme(appearance.scheme)
    }
}
