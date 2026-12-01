import SwiftUI

@main
struct WipiEmulatorApp: App {
    init() {
        WipiCore.initialize()
        AudioSession.configure()
        ControllerInput.shared.start()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
