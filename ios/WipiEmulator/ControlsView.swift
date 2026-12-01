// 버튼 지정: 휴대폰 키를 고른 뒤 키보드 키나 컨트롤러 버튼을 누르면 그 버튼이 그 키가 된다 (Android ControlsPage와 같은 흐름).

import SwiftUI

struct ControlsView: View {
    @State private var map = ButtonMap.current
    @State private var capturing: String?

    var body: some View {
        List {
            Section {
                ForEach(ButtonMap.phoneKeys, id: \.self) { key in
                    Button {
                        capturing = key
                    } label: {
                        HStack {
                            Text(phoneKeyLabel(key)).foregroundStyle(.primary)
                            Spacer()
                            Text(assignedText(key)).foregroundStyle(.secondary)
                        }
                    }
                    .tint(.primary)
                }
            } footer: {
                Text("controls_footer")
            }

            Section {
                Button("controls_reset") { update(ButtonMap.defaults) }
            }
        }
        .navigationTitle("controls_title")
        .navigationBarTitleDisplayMode(.inline)
        .alert(
            Text(String(format: NSLocalizedString("controls_press", comment: ""), capturing.map(phoneKeyLabel) ?? "")),
            isPresented: Binding(get: { capturing != nil }, set: { if !$0 { capturing = nil } })
        ) {
            if let key = capturing, !assigned(key).isEmpty {
                Button("controls_clear", role: .destructive) {
                    update(map.filter { $0.value != key })
                    capturing = nil
                }
            }
            Button("action_cancel", role: .cancel) { capturing = nil }
        } message: {
            if let key = capturing, !assigned(key).isEmpty {
                Text(String(format: NSLocalizedString("controls_current", comment: ""), assignedText(key)))
            }
        }
        .onChange(of: capturing) { key in
            ControllerInput.shared.capture = key.map { key in
                { id in
                    var next = map
                    next[id] = key
                    update(next)
                    capturing = nil
                }
            }
        }
        .onDisappear { ControllerInput.shared.capture = nil }
    }

    private func assigned(_ key: String) -> [String] {
        map.filter { $0.value == key }.map { ButtonMap.label($0.key) }.sorted()
    }

    private func assignedText(_ key: String) -> String {
        let buttons = assigned(key)
        return buttons.isEmpty ? NSLocalizedString("controls_none", comment: "") : buttons.joined(separator: ", ")
    }

    private func update(_ next: [String: String]) {
        map = next
        ButtonMap.save(next)
    }
}

func phoneKeyLabel(_ key: String) -> String {
    switch key {
    case "UP": return "▲"
    case "DOWN": return "▼"
    case "LEFT": return "◀"
    case "RIGHT": return "▶"
    case "SOFT_L": return NSLocalizedString("phone_key_soft_left", comment: "")
    case "SOFT_R": return NSLocalizedString("phone_key_soft_right", comment: "")
    case "CALL": return NSLocalizedString("phone_key_call", comment: "")
    case "HANGUP": return NSLocalizedString("phone_key_hangup", comment: "")
    default: return key
    }
}
