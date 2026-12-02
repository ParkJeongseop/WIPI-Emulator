// 터치 키패드 — 배치 3종(휴대폰 / 게임패드 / 게임패드 좌우 반전)과 키 크기를 설정에서 고른다.
// Android MainActivity의 Keypad/KeyGrid/KeyButton과 같은 구성.
// 키 반복은 Rust 세션이 처리하므로 여기서는 down/up만 보낸다.

import SwiftUI

/// 화면 키패드 배치 (rawValue가 저장 형식)
enum KeypadLayout: String, CaseIterable, Identifiable {
    /// 피처폰 그대로: 방향키·소프트키 3줄 + 숫자 4줄
    case phone
    /// 왼쪽 방향키 + 오른쪽 숫자키 — 줄 수가 줄어 게임 화면이 커진다
    case gamepad
    /// gamepad의 좌우 반전 (방향키 오른쪽)
    case gamepadMirrored

    var id: String { rawValue }

    var label: LocalizedStringKey {
        switch self {
        case .phone: "keypad_layout_phone"
        case .gamepad: "keypad_layout_gamepad"
        case .gamepadMirrored: "keypad_layout_gamepad_mirrored"
        }
    }
}

/// 게임 화면 크기 (rawValue가 저장 형식)
enum ScreenScale: String, CaseIterable, Identifiable {
    /// 태블릿에서는 선명하게, 휴대폰에서는 꽉 채우기
    case auto
    /// 들어가는 가장 큰 배율 (정수가 아니면 픽셀 크기가 고르지 않다)
    case fill
    /// 들어가는 가장 큰 정수 배율 — 모든 픽셀이 같은 크기
    case sharp
    /// 정수 배율에서 한 단계 아래
    case small

    var id: String { rawValue }

    var label: LocalizedStringKey {
        switch self {
        case .auto: "screen_scale_auto"
        case .fill: "screen_scale_fill"
        case .sharp: "screen_scale_sharp"
        case .small: "screen_scale_small"
        }
    }

    /// width×height 포인트 영역에 게임 화면을 그릴 때 게임 픽셀 하나의 크기(포인트).
    /// 정수 배율은 기기 픽셀 기준이라 pixelsPerPoint(화면 배율)를 곱해 계산한다. large는 자동이 선명하게를 고를지.
    func pointsPerPixel(width: CGFloat, height: CGFloat, pixelsPerPoint: CGFloat, large: Bool) -> CGFloat {
        let fit = min(width * pixelsPerPoint / CGFloat(WipiCore.screenWidth), height * pixelsPerPoint / CGFloat(WipiCore.screenHeight))
        guard fit >= 1 else { return max(fit, 0) / pixelsPerPoint }
        let whole = fit.rounded(.down)
        let devicePixels: CGFloat = switch self {
        case .auto: large ? whole : fit
        case .fill: fit
        case .sharp: whole
        case .small: max(1, whole - 1)
        }

        return devicePixels / pixelsPerPoint
    }
}

enum KeypadSize: String, CaseIterable, Identifiable {
    case small, normal, large

    var id: String { rawValue }

    var label: LocalizedStringKey {
        switch self {
        case .small: "keypad_size_small"
        case .normal: "keypad_size_normal"
        case .large: "keypad_size_large"
        }
    }

    var keyHeight: CGFloat {
        switch self {
        case .small: 33
        case .normal: 40
        case .large: 50
        }
    }
}

private typealias Key = (key: String, label: String)

private let directionRows: [[Key?]] = [
    [("SOFT_L", "◁"), ("UP", "▲"), ("SOFT_R", "▷")],
    [("LEFT", "◀"), ("OK", "OK"), ("RIGHT", "▶")],
    [("CALL", "📞"), ("DOWN", "▼"), ("CLR", "CLR")],
]

private let numberRows: [[Key?]] = [
    [("1", "1"), ("2", "2"), ("3", "3")],
    [("4", "4"), ("5", "5"), ("6", "6")],
    [("7", "7"), ("8", "8"), ("9", "9")],
    [("*", "*"), ("0", "0"), ("#", "#")],
]

// 게임패드 배치: 기능 키 한 줄 + (방향키 | 숫자키). nil은 빈 칸.
private let gamepadTopRow: [[Key?]] = [[("SOFT_L", "◁"), ("CALL", "📞"), ("CLR", "CLR"), ("SOFT_R", "▷")]]

private let dpadRows: [[Key?]] = [
    [nil, ("UP", "▲"), nil],
    [("LEFT", "◀"), ("OK", "OK"), ("RIGHT", "▶")],
    [nil, ("DOWN", "▼"), nil],
]

private let keySpacing: CGFloat = 4

/// 가로 배치에서 게임 화면 한쪽 옆에 남아야 하는 최소 폭 — 이보다 좁으면 세로 배치(게임 화면 아래 키패드)로 그린다
let minSidePanelWidth: CGFloat = 150

/// 세로 배치에서 키패드의 최대 폭 — iPad에서 키가 옆으로 길게 늘어나지 않게
let maxKeypadWidth: CGFloat = 480

// 가로 배치의 양옆 패널: 기능 키 두 개 + 방향키 / 숫자키
private let sideDpadTopRow: [[Key?]] = [[("SOFT_L", "◁"), ("CALL", "📞")]]
private let sideNumberTopRow: [[Key?]] = [[("CLR", "CLR"), ("SOFT_R", "▷")]]

/// 가로 배치의 한쪽 패널. 방향키 쪽은 기능 키 한 줄 + 방향키 3줄, 숫자 쪽은 기능 키 한 줄 + 숫자 4줄.
/// 좌우 반전 배치면 양쪽이 바뀐다. 키는 정사각형에 가깝게, 패널 폭과 높이 중 좁은 쪽에 맞춰 크기를 정한다.
/// Android MainActivity의 SideKeypad와 같은 구성.
struct SideKeypad: View {
    let haptics: Haptics
    let left: Bool

    @AppStorage(SettingsKey.keypadLayout) private var layout = KeypadLayout.phone
    @AppStorage(SettingsKey.keypadSize) private var size = KeypadSize.normal

    var body: some View {
        GeometryReader { geometry in
            // 숫자 쪽 기준(5줄)으로 키 한 칸을 정해 양쪽 키 크기를 맞춘다
            let byWidth = (geometry.size.width - keySpacing * 2) / 3
            let byHeight = (geometry.size.height - keySpacing * 4) / 5
            let key = max(0, min(byWidth, byHeight, size.keyHeight * 1.6))
            let dpad = left != (layout == .gamepadMirrored)
            let rows = dpad ? dpadRows : numberRows

            VStack(spacing: keySpacing) {
                KeyGrid(rows: dpad ? sideDpadTopRow : sideNumberTopRow, haptics: haptics)
                    .frame(height: key)
                KeyGrid(rows: rows, haptics: haptics)
                    .frame(height: key * CGFloat(rows.count) + keySpacing * CGFloat(rows.count - 1))
            }
            .frame(width: key * 3 + keySpacing * 2)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }
}

struct Keypad: View {
    let haptics: Haptics

    @AppStorage(SettingsKey.keypadLayout) private var layout = KeypadLayout.phone
    @AppStorage(SettingsKey.keypadSize) private var size = KeypadSize.normal

    var body: some View {
        VStack(spacing: keySpacing) {
            if layout == .phone {
                KeyGrid(rows: directionRows + numberRows, haptics: haptics)
                    .frame(height: rowsHeight(7))
            } else {
                KeyGrid(rows: gamepadTopRow, haptics: haptics)
                    .frame(height: size.keyHeight)
                // 방향키 3줄을 숫자키 4줄 높이에 맞춘다 — 그만큼 방향키가 커진다
                HStack(spacing: 12) {
                    KeyGrid(rows: layout == .gamepadMirrored ? numberRows : dpadRows, haptics: haptics)
                    KeyGrid(rows: layout == .gamepadMirrored ? dpadRows : numberRows, haptics: haptics)
                }
                .frame(height: rowsHeight(4))
            }
        }
    }

    private func rowsHeight(_ rows: Int) -> CGFloat {
        size.keyHeight * CGFloat(rows) + keySpacing * CGFloat(rows - 1)
    }
}

/// 키를 격자로 채운다 — 줄과 칸이 주어진 크기를 똑같이 나눠 갖는다
private struct KeyGrid: View {
    let rows: [[Key?]]
    let haptics: Haptics

    var body: some View {
        VStack(spacing: keySpacing) {
            ForEach(rows.indices, id: \.self) { rowIndex in
                HStack(spacing: keySpacing) {
                    ForEach(rows[rowIndex].indices, id: \.self) { column in
                        if let entry = rows[rowIndex][column] {
                            KeyButton(key: entry.key, label: entry.label, haptics: haptics)
                        } else {
                            Color.clear
                        }
                    }
                }
            }
        }
    }
}

struct KeyButton: View {
    let key: String
    let label: String
    let haptics: Haptics

    @State private var pressed = false
    @AppStorage(SettingsKey.keypadHaptics) private var keypadHaptics = true

    var body: some View {
        Text(label)
            .font(.system(size: 16))
            .foregroundColor(.white)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Color(red: 0.25, green: 0.25, blue: 0.25).opacity(pressed ? 0.6 : 1.0))
            .cornerRadius(8)
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { _ in
                        if !pressed {
                            pressed = true
                            if keypadHaptics { haptics.tap() }
                            WipiCore.keyDown(key)
                        }
                    }
                    .onEnded { _ in
                        pressed = false
                        WipiCore.keyUp(key)
                    }
            )
    }
}
