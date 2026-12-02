// 에뮬레이터 화면 + 키패드. 60fps 타이머로 wipi_get_frame을 폴링해 CGImage로 표시.
// Android MainActivity의 EmulatorScreen 컴포저블과 대칭.

import SwiftUI
import UIKit

struct EmulatorScreenView: View {
    let onError: (String) -> Void
    let onExit: () -> Void

    /// 치트 상태 — 게임 한 판 동안 유지 (저장된 치트는 게임 id별로 보관)
    @StateObject private var cheats: CheatModel
    @State private var showCheats = false

    init(gameId: String, onError: @escaping (String) -> Void, onExit: @escaping () -> Void) {
        self.onError = onError
        self.onExit = onExit
        _cheats = StateObject(wrappedValue: CheatModel(gameId: gameId))
    }

    @State private var frame: CGImage?
    @State private var pixelBuffer = [UInt8](repeating: 0, count: WipiCore.frameByteCount)
    @State private var haptics = Haptics()
    @State private var showSettings = false
    @State private var paused = false
    /// 게임이 요청한 문자 입력 (입력 창에 처음 채운 문자열). 답할 때까지 다음 요청을 가져오지 않는다
    @State private var textRequest: String?
    @State private var textEntry = ""

    @AppStorage(SettingsKey.vibrationEnabled) private var vibrationEnabled = true
    @AppStorage(SettingsKey.vibrationScale) private var vibrationScale = 1.0
    @AppStorage(SettingsKey.soundEnabled) private var soundEnabled = true
    @AppStorage(SettingsKey.pcmVolume) private var pcmVolume = 1.0
    @AppStorage(SettingsKey.midiVolume) private var midiVolume = 1.0
    @AppStorage(SettingsKey.showPerformance) private var showPerformance = false
    @AppStorage(SettingsKey.gameSpeed) private var gameSpeed = 100
    @AppStorage(SettingsKey.screenScale) private var screenScale = ScreenScale.auto
    @Environment(\.displayScale) private var displayScale

    // 성능 표시: 화면에 새로 나간 프레임을 세어 1초마다 FPS로 표시
    @State private var performanceText = ""
    @State private var performanceSampledAt = Date()
    @State private var presentedFrames = 0

    @Environment(\.scenePhase) private var scenePhase

    private let timer = Timer.publish(every: 1.0 / 60.0, on: .main, in: .common).autoconnect()

    var body: some View {
        // 기기 방향이 아니라 쓸 수 있는 영역의 비율로 배치를 고른다 — iPhone 가로·iPad·Split View가 한 경로
        GeometryReader { geometry in
            // 짧은 변이 600 이상이면 태블릿으로 보고 자동이 선명하게를 고른다. 휴대폰은 배율이 작아(가로 약 3배)
            // 정수로 내리면 화면이 크게 줄어서 꽉 채운다
            let large = min(geometry.size.width, geometry.size.height) >= 600
            // 가로 배치의 게임 화면: 높이에 맞춰 설정한 크기로
            let sidePixel = screenScale.pointsPerPixel(
                width: geometry.size.width, height: geometry.size.height, pixelsPerPoint: displayScale, large: large
            )
            let screenWidth = CGFloat(WipiCore.screenWidth) * sidePixel
            let sideWidth = (geometry.size.width - screenWidth) / 2
            if sideWidth >= minSidePanelWidth {
                // 가로: 게임 화면을 가운데에, 방향키와 숫자키를 양옆에.
                // 패널 위쪽은 성능 표시·일시정지·설정 아이콘 자리
                HStack(spacing: 0) {
                    SideKeypad(haptics: haptics, left: true)
                        .padding(EdgeInsets(top: 48, leading: 8, bottom: 8, trailing: 8))
                    screen(pointsPerPixel: sidePixel)
                        .frame(width: screenWidth)
                    SideKeypad(haptics: haptics, left: false)
                        .padding(EdgeInsets(top: 48, leading: 8, bottom: 8, trailing: 8))
                }
            } else {
                VStack(spacing: 0) {
                    GeometryReader { area in
                        screen(pointsPerPixel: screenScale.pointsPerPixel(
                            width: area.size.width, height: area.size.height, pixelsPerPoint: displayScale, large: large
                        ))
                        .frame(width: area.size.width, height: area.size.height)
                    }
                    // 넓은 세로 화면(iPad)에서는 키패드가 끝까지 늘어나지 않게 폭을 제한한다
                    Keypad(haptics: haptics)
                        .frame(maxWidth: maxKeypadWidth)
                        .padding(8)
                }
            }
        }
        .background(Color(red: 0.125, green: 0.125, blue: 0.125))
        .overlay(alignment: .topTrailing) {
            HStack(spacing: 0) {
                Button {
                    pause()
                } label: {
                    Image(systemName: "pause.fill")
                        .font(.title3)
                        .foregroundStyle(.white.opacity(0.6))
                        .padding(10)
                }
                Button {
                    showSettings = true
                } label: {
                    Image(systemName: "gearshape.fill")
                        .font(.title3)
                        .foregroundStyle(.white.opacity(0.6))
                        .padding(10)
                }
            }
        }
        .overlay(alignment: .topLeading) {
            if showPerformance && !performanceText.isEmpty {
                Text(performanceText)
                    .font(.system(size: 12, weight: .medium, design: .monospaced))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 3)
                    .background(Color.black.opacity(0.55), in: RoundedRectangle(cornerRadius: 4))
                    .padding(10)
                    .allowsHitTesting(false)
            }
        }
        .overlay {
            if paused {
                pauseOverlay
            }
        }
        .onReceive(timer) { _ in
            pollFrame()
        }
        .sheet(isPresented: $showSettings) {
            SettingsView()
        }
        // 게임의 문자 입력 (이름 입력 등) — 휴대폰 키보드로 받아 게임에 돌려준다. Android TextInputDialog와 동일
        .alert("text_input_title", isPresented: Binding(get: { textRequest != nil }, set: { if !$0 { answerText(nil) } })) {
            TextField("", text: $textEntry)
            Button("action_cancel", role: .cancel) { answerText(nil) }
            Button("action_ok") { answerText(textEntry) }
        }
        .sheet(isPresented: $showCheats) {
            CheatView(model: cheats)
        }
        .onAppear {
            UIApplication.shared.isIdleTimerDisabled = true // 게임 중 화면 자동잠금 방지
            AudioSession.activate()
            applyVolume()
            WipiCore.setSpeed(percent: gameSpeed)
            ControllerInput.shared.active = true
        }
        .onChange(of: gameSpeed) { WipiCore.setSpeed(percent: $0) }
        .onChange(of: soundEnabled) { _ in applyVolume() }
        .onChange(of: pcmVolume) { _ in applyVolume() }
        .onChange(of: midiVolume) { _ in applyVolume() }
        .onDisappear {
            UIApplication.shared.isIdleTimerDisabled = false
            AudioSession.deactivate()
            ControllerInput.shared.active = false
        }
        .onChange(of: scenePhase) { phase in
            // 백그라운드로 나가면 일시정지. 복귀해도 자동 재개하지 않고
            // 오버레이를 띄워 사용자가 "계속하기"를 눌러야 재개된다 (모바일 에뮬 표준 UX).
            switch phase {
            case .active:
                UIApplication.shared.isIdleTimerDisabled = true
                AudioSession.activate()
            case .background, .inactive:
                pause()
                AudioSession.deactivate()
            @unknown default:
                break
            }
        }
    }

    /// 일시정지 메뉴 — 탭하면 재개, 종료 버튼으로 라이브러리 복귀 (Delta 등 에뮬 표준 패턴)
    private var pauseOverlay: some View {
        ZStack {
            Color.black.opacity(0.6)
            VStack(spacing: 12) {
                Image(systemName: "pause.circle.fill")
                    .font(.system(size: 56))
                Text("emulator_paused")
                    .font(.headline)
                Text("emulator_resume_hint")
                    .font(.subheadline)
                    .opacity(0.7)

                HStack(spacing: 12) {
                    Button {
                        showCheats = true
                    } label: {
                        Label("cheat_title", systemImage: "wand.and.stars")
                            .padding(.horizontal, 20)
                            .padding(.vertical, 10)
                            .background(Color.white.opacity(0.15), in: Capsule())
                    }
                    Button {
                        onExit()
                    } label: {
                        Label("emulator_exit", systemImage: "rectangle.portrait.and.arrow.right")
                            .padding(.horizontal, 20)
                            .padding(.vertical, 10)
                            .background(Color.white.opacity(0.15), in: Capsule())
                    }
                }
                .padding(.top, 24)
            }
            .foregroundStyle(.white)
        }
        .contentShape(Rectangle())
        .onTapGesture { resume() }
    }

    private func pause() {
        guard !paused else { return }
        paused = true
        WipiCore.setPaused(true)
    }

    private func resume() {
        paused = false
        WipiCore.setPaused(false)
    }

    private func applyVolume() {
        WipiCore.setVolume(
            pcm: soundEnabled ? Float(pcmVolume) : 0,
            midi: soundEnabled ? Float(midiVolume) : 0
        )
    }

    /// 게임 화면. pointsPerPixel은 게임 픽셀 하나의 크기 (ScreenScale.pointsPerPixel)
    @ViewBuilder
    private func screen(pointsPerPixel: CGFloat) -> some View {
        if let frame {
            Image(decorative: frame, scale: 1)
                .resizable()
                .interpolation(.none)
                .frame(
                    width: CGFloat(WipiCore.screenWidth) * pointsPerPixel,
                    height: CGFloat(WipiCore.screenHeight) * pointsPerPixel
                )
        } else {
            Text("emulator_loading")
                .foregroundColor(.white)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    private func pollFrame() {
        if WipiCore.getFrame(into: &pixelBuffer) {
            frame = Self.makeImage(from: pixelBuffer)
            presentedFrames += 1
        }
        if showPerformance {
            samplePerformance()
        }
        // enabled가 아니어도 요청은 소비해야 큐가 쌓이지 않는다
        if let vibration = WipiCore.pendingVibration(), vibrationEnabled {
            haptics.play(durationMs: vibration.durationMs, intensity: vibration.intensity, scale: Float(vibrationScale))
        }
        if let message = WipiCore.pendingError() {
            onError(message)
        }
        if textRequest == nil, let initial = WipiCore.pendingTextInput() {
            textEntry = initial
            textRequest = initial
        }
        // 게임이 종료를 요청하면 라이브러리로 복귀
        if WipiCore.pendingExit() {
            onExit()
        }
    }

    /// 문자 입력 창의 결과를 게임에 돌려준다 (nil = 취소). 버튼과 창 닫힘이 모두 부르므로 한 번만 보낸다
    private func answerText(_ text: String?) {
        guard textRequest != nil else { return }
        textRequest = nil
        WipiCore.answerTextInput(text)
    }

    /// 1초마다 FPS(화면에 새로 나간 프레임 수)와 에뮬레이터 부하를 갱신
    private func samplePerformance() {
        let now = Date()
        let elapsed = now.timeIntervalSince(performanceSampledAt)
        guard elapsed >= 1 else { return }

        performanceText = "\(Int((Double(presentedFrames) / elapsed).rounded())) FPS  CPU \(WipiCore.cpuLoad())%"
        presentedFrames = 0
        performanceSampledAt = now
    }

    /// RGBA8888 바이트 → CGImage (알파 무시)
    private static func makeImage(from pixels: [UInt8]) -> CGImage? {
        let data = Data(pixels)
        guard let provider = CGDataProvider(data: data as CFData) else { return nil }

        return CGImage(
            width: WipiCore.screenWidth,
            height: WipiCore.screenHeight,
            bitsPerComponent: 8,
            bitsPerPixel: 32,
            bytesPerRow: WipiCore.screenWidth * 4,
            space: CGColorSpaceCreateDeviceRGB(),
            bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.noneSkipLast.rawValue),
            provider: provider,
            decode: nil,
            shouldInterpolate: false,
            intent: .defaultIntent
        )
    }
}
