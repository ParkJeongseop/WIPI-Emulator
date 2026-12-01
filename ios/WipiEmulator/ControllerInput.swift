// 게임 컨트롤러(MFi/DualShock/Xbox)와 하드웨어 키보드 입력을 에뮬 키로 매핑.
// 버튼 → 휴대폰 키 배치는 설정의 "버튼 지정"(ButtonMap)이 정한다. 기본값은 Android와 같다:
// 키보드 123/QWE/ASD/ZXC → 키패드 123/456/789/*0#, 방향키, Enter·Space→OK, Backspace→CLR, Shift→소프트키;
// 게임패드 A→OK, B→CLR, X→*, Y→#, 숄더→소프트키, 십자키→방향. 왼쪽 스틱은 항상 방향키.
//
// 앱 시작부터 끝까지 하나(shared)가 붙어 있고, 게임 화면에서만(active) 게임으로 보낸다.
// 버튼 지정 화면이 capture를 걸면 그동안 누른 버튼은 게임 대신 거기로 간다.

import GameController

final class ControllerInput {
    static let shared = ControllerInput()

    /// 게임 화면이 떠 있을 때만 true
    var active = false {
        didSet { if !active { releaseAll() } }
    }

    /// 버튼 지정 대기 — 처음 눌린 버튼 id를 받는다
    var capture: ((String) -> Void)?

    private var observers: [NSObjectProtocol] = []

    func start() {
        guard observers.isEmpty else { return }
        attachAll()

        observers.append(NotificationCenter.default.addObserver(
            forName: .GCControllerDidConnect, object: nil, queue: .main
        ) { [weak self] _ in self?.attachAll() })

        observers.append(NotificationCenter.default.addObserver(
            forName: .GCKeyboardDidConnect, object: nil, queue: .main
        ) { [weak self] _ in self?.attachAll() })
    }

    private func attachAll() {
        for controller in GCController.controllers() {
            attach(controller)
        }
        GCKeyboard.coalesced?.keyboardInput?.keyChangedHandler = { [weak self] _, _, keyCode, pressed in
            self?.input(ButtonMap.keyboardId(keyCode), pressed: pressed)
        }
    }

    // MARK: - 게임패드

    /// 입력별 이전 눌림 상태 (down/up 전이 감지용)
    private var sourceStates: [String: Bool] = [:]

    private func attach(_ controller: GCController) {
        guard let gamepad = controller.extendedGamepad else { return }

        gamepad.valueChangedHandler = { [weak self] gamepad, _ in
            guard let self else { return }
            for (id, button) in ButtonMap.padButtons(gamepad) {
                self.input(id, pressed: button.isPressed)
            }
            let stick = gamepad.leftThumbstick
            self.stick("UP", stick.up.value > 0.5)
            self.stick("DOWN", stick.down.value > 0.5)
            self.stick("LEFT", stick.left.value > 0.5)
            self.stick("RIGHT", stick.right.value > 0.5)
        }
    }

    private func stick(_ key: String, _ pressed: Bool) {
        let id = "stick:\(key)"
        guard (sourceStates[id] ?? false) != pressed else { return }
        sourceStates[id] = pressed
        if pressed { press(id, key) } else { release(id) }
    }

    /// 버튼·키 하나의 상태 변화
    private func input(_ id: String, pressed: Bool) {
        guard (sourceStates[id] ?? false) != pressed else { return }
        sourceStates[id] = pressed

        if pressed, let capture {
            self.capture = nil
            capture(id)
            return
        }
        if pressed {
            if let key = ButtonMap.current[id] { press(id, key) }
        } else {
            release(id)
        }
    }

    // MARK: - 휴대폰 키 상태

    /// 눌린 입력 → 그것이 누른 휴대폰 키. 놓을 때는 누를 때의 키를 놓는다 (그사이 지정이 바뀌어도)
    private var heldSources: [String: String] = [:]
    /// 휴대폰 키마다 누르고 있는 입력 수 — 두 입력이 같은 키를 누르면 둘 다 놓을 때 뗀다
    private var keyHolds: [String: Int] = [:]

    private func press(_ id: String, _ key: String) {
        guard active, heldSources[id] == nil else { return }
        heldSources[id] = key
        let count = keyHolds[key] ?? 0
        keyHolds[key] = count + 1
        if count == 0 { WipiCore.keyDown(key) }
    }

    private func release(_ id: String) {
        guard let key = heldSources.removeValue(forKey: id) else { return }
        let count = keyHolds[key] ?? 1
        if count <= 1 {
            keyHolds.removeValue(forKey: key)
            WipiCore.keyUp(key)
        } else {
            keyHolds[key] = count - 1
        }
    }

    private func releaseAll() {
        for id in Array(heldSources.keys) { release(id) }
    }
}

/// 하드웨어 입력 id("kb:<HID 코드>", "pad:<버튼>") → 휴대폰 키. UserDefaults "buttonMap"에 "id=키;…"로 저장.
enum ButtonMap {
    static let phoneKeys = [
        "UP", "DOWN", "LEFT", "RIGHT", "OK", "CLR", "SOFT_L", "SOFT_R", "CALL", "HANGUP",
        "1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#",
    ]

    static let defaults: [String: String] = {
        var map: [String: String] = [
            "pad:up": "UP", "pad:down": "DOWN", "pad:left": "LEFT", "pad:right": "RIGHT",
            "pad:a": "OK", "pad:b": "CLR", "pad:x": "*", "pad:y": "#", "pad:l1": "SOFT_L", "pad:r1": "SOFT_R",
        ]
        let keyboard: [GCKeyCode: String] = [
            .upArrow: "UP", .downArrow: "DOWN", .leftArrow: "LEFT", .rightArrow: "RIGHT",
            .returnOrEnter: "OK", .spacebar: "OK", .keypadEnter: "OK",
            .one: "1", .two: "2", .three: "3",
            .keyQ: "4", .keyW: "5", .keyE: "6",
            .keyA: "7", .keyS: "8", .keyD: "9",
            .keyZ: "*", .keyX: "0", .keyC: "#",
            .four: "4", .five: "5", .six: "6",
            .seven: "7", .eight: "8", .nine: "9", .zero: "0",
            .deleteOrBackspace: "CLR",
            .leftShift: "SOFT_L", .rightShift: "SOFT_R",
            .F1: "CALL", .F2: "HANGUP",
        ]
        for (code, key) in keyboard { map[keyboardId(code)] = key }
        return map
    }()

    private static let storageKey = "buttonMap"

    /// 지금 배치 (저장할 때 갱신)
    private(set) static var current: [String: String] = load()

    private static func load() -> [String: String] {
        guard let text = UserDefaults.standard.string(forKey: storageKey) else { return defaults }
        var map: [String: String] = [:]
        for entry in text.split(separator: ";") {
            let parts = entry.split(separator: "=", maxSplits: 1).map(String.init)
            if parts.count == 2, phoneKeys.contains(parts[1]) { map[parts[0]] = parts[1] }
        }
        return map
    }

    static func save(_ map: [String: String]) {
        current = map
        UserDefaults.standard.set(map.map { "\($0.key)=\($0.value)" }.sorted().joined(separator: ";"), forKey: storageKey)
    }

    static func keyboardId(_ code: GCKeyCode) -> String { "kb:\(code.rawValue)" }

    static func padButtons(_ gamepad: GCExtendedGamepad) -> [(String, GCControllerButtonInput)] {
        var buttons: [(String, GCControllerButtonInput)] = [
            ("pad:up", gamepad.dpad.up), ("pad:down", gamepad.dpad.down),
            ("pad:left", gamepad.dpad.left), ("pad:right", gamepad.dpad.right),
            ("pad:a", gamepad.buttonA), ("pad:b", gamepad.buttonB),
            ("pad:x", gamepad.buttonX), ("pad:y", gamepad.buttonY),
            ("pad:l1", gamepad.leftShoulder), ("pad:r1", gamepad.rightShoulder),
            ("pad:l2", gamepad.leftTrigger), ("pad:r2", gamepad.rightTrigger),
            ("pad:menu", gamepad.buttonMenu),
        ]
        if let button = gamepad.buttonOptions { buttons.append(("pad:options", button)) }
        if let button = gamepad.leftThumbstickButton { buttons.append(("pad:l3", button)) }
        if let button = gamepad.rightThumbstickButton { buttons.append(("pad:r3", button)) }
        return buttons
    }

    /// 화면에 보일 버튼 이름
    static func label(_ id: String) -> String {
        if id.hasPrefix("pad:") {
            let names = [
                "pad:up": "D-pad ▲", "pad:down": "D-pad ▼", "pad:left": "D-pad ◀", "pad:right": "D-pad ▶",
                "pad:a": "A", "pad:b": "B", "pad:x": "X", "pad:y": "Y", "pad:l1": "L1", "pad:r1": "R1",
                "pad:l2": "L2", "pad:r2": "R2", "pad:l3": "L3", "pad:r3": "R3", "pad:menu": "Menu", "pad:options": "Options",
            ]
            return names[id] ?? id
        }
        guard let usage = Int(id.dropFirst(3)) else { return id }
        return keyName(usage)
    }

    /// HID 키보드 사용 코드 → 이름
    private static func keyName(_ usage: Int) -> String {
        switch usage {
        case 4...29: return String(UnicodeScalar(UInt8(65 + usage - 4)))
        case 30...38: return String(usage - 29)
        case 39: return "0"
        case 58...69: return "F\(usage - 57)"
        case 89...97: return "Num \(usage - 88)"
        default: break
        }
        let names = [
            40: "Return", 41: "Esc", 42: "Backspace", 43: "Tab", 44: "Space", 45: "-", 46: "=", 47: "[", 48: "]",
            49: "\\", 51: ";", 52: "'", 53: "`", 54: ",", 55: ".", 56: "/",
            79: "→", 80: "←", 81: "↓", 82: "↑",
            84: "Num /", 85: "Num *", 86: "Num -", 87: "Num +", 88: "Num Enter", 98: "Num 0", 99: "Num .",
            224: "Left Ctrl", 225: "Left Shift", 226: "Left Option", 227: "Left Cmd",
            228: "Right Ctrl", 229: "Right Shift", 230: "Right Option", 231: "Right Cmd",
        ]
        return names[usage] ?? "Key \(usage)"
    }
}
