# wie-mobile — 한국 피처폰 에뮬레이터 모바일 포팅

[dlunch/wie](https://github.com/dlunch/wie)(WIPI/SKVM/J2ME 에뮬레이터, Rust)를 Android/iOS 네이티브 앱으로 포팅하는 프로젝트.

## 핵심 결정사항 (변경 시 근거 필요)

- **네이티브 방식**: Rust 코어를 타깃별 네이티브로 빌드해 링크. RN/Flutter/Tauri 아님.
  - iOS는 JIT 금지라 RustJava(순수 Rust 인터프리터) 내장이 유일하게 깔끔한 경로.
- **wie 소비 전략**(2026-07-21 갱신): 본인 포크 **ParkJeongseop/wie** + rev 고정으로 소비.
  - 포크 main은 upstream(dlunch/wie) 추적, 기능은 브랜치로 작업 → upstream PR + 앱은 포크 rev 갱신으로 먼저 적용.
  - upstream 머지 후엔 해당 upstream rev로 복귀 (포크는 "미머지 델타"만 담는 얇은 층 유지 — 하드포크 금지).
  - 현재 rev: f21b52bb (SK-VM `Canvas.getHeight()` = 표시 높이 − 16(`wie.midp.softkeyBand`), `XDisplay` 크기는 화면을 따름 — SK-VM 90종 상태 동일·61종이 아랫줄까지 그림, ezjava 105종 프레임 동일; 93dce89e와 이 rev 사이의 변경은 wie `docs/api_coverage.md`와 git log 참고; 그 앞 93dce89e: 부분 repaint 영역을 paint 클립으로: `Display`가 직전 paint 이후 요청의 외접 사각형(`repaintX/Y/Width/Height`)을 들고 클립과 교차, `CardCanvas`가 카드 원점 기준으로 전달; LGT는 본문 없는(인터페이스) 메서드를 수신 객체 클래스의 메서드로 실행 → 월드장기체스 로고 정지 해소(타이틀·메뉴·캐릭터 선택), 미니게임츄리닝 양옆 쓰레기 스프라이트 제거; 202종 CPU +0.6%, 프레임이 달라진 37종 중 26종은 전체 repaint만 요청(타이밍 차이); 그 앞 0a596d5d: 원시 타입 배열의 요소 타입을 클래스 이름 3바이트로 판별(KTF/LGT, `primitive_array_element_type`), KTF 호스트 메서드의 배열 인자 진단은 배열 여부부터, 이미지 행 캐시는 32행 자리 선확보; 202종 프레임 동일·CPU 합계 -0.8%, 귀혼무사편 -3.5%/배틀몬스터 -5%; 그 앞 69f38788: SVC 스텁(진입 5명령+`bx lr`)을 엔진이 한 번에 실행 — 인터프리터 스텝의 거의 전부가 스텁이었음, 예산 계수(5·1)는 그대로; 202종 프레임 동일·CPU 합계 -1.4%(LGT -2.2%); 그 앞 895023d5: 호출·필드 읽기마다의 고정 비용 절감 — 프레임이 메서드 이름 문자열 대신 메서드 자체를 보관, KTF/LGT 클래스 동일성은 레코드 주소로, 반환 타입은 descriptor 끝만 파싱, 여러 필드 읽기는 인스턴스가 필드 표 한 패스로 값만 읽음(`ClassInstance::get_fields`, 필드 객체·레코드 재읽기 없음), 64바이트 이하 게스트 읽기/쓰기 고정 크기 복사; RustJava 62171ff는 `ClassDefinition::is_same`·`ClassInstance::get_fields` 추가, `find_fields` 제거; 202종 프레임 동일·CPU 합계 -4.9%(KTF -7.9%/LGT -2.6%/SK-VM -0.5%), 귀혼무사편 -19%/배틀몬스터 -9%/붕어빵타이쿤3 -9%; 그 앞 aeb7dee1: 그리기 호출이 필요한 필드를 클래스 한 번 탐색으로 읽음 — midp Graphics 10필드·Image 4필드를 `Jvm::get_fields`로, KTF/LGT `find_fields` 한 패스 + 이름 끝 위치 사전 판별, LGT 인스턴스 필드는 레코드 1회·descriptor 첫 글자만, 32바이트 이하 게스트 읽기/쓰기 고정 크기 복사; RustJava fac80d6는 `ClassDefinition::find_fields`·`Jvm::get_fields` 추가, String도 이 경로; 202종 프레임 동일·CPU 합계 -5.1%·무거운 36종 -8.8%, 배틀몬스터 -25%/붕어빵타이쿤3 -20%/귀혼무사편 -15%; 66d393d5: 네이티브 ARM 실행기 명령어 계수(데스크톱 전용, 앱 미사용); 그 앞 d1a05c5f: LGT 멤버 이름을 게스트 메모리에서 제자리 비교 + RustJava c9a2d1b는 인스턴스 필드 해석에서 `Class` 복제 제거; 그 앞 2c47b0d2: Java 그리기를 행 단위로 — 이미지 버퍼 행 캐시 + 캔버스 `draw`/불투명 `fill_rect` 행 단위 처리; 그 앞 aa598f66: WIPI-C 그리기가 건드리는 행만 프레임버퍼에서 복사; 그 앞 88062ef0: KTF 멤버 이름 조회 비용 절감 — 멤버 표를 8개씩 읽고 이름을 슬라이스로 비교, RustJava 229f72e는 등록된 클래스 해석과 같은 클래스 가상 호출의 중복 스캔 생략; 그 앞 a493452b: 휴대용 AOT 실행기 `wie-core-arm-portable` + `RunFrame.budget` 명령어 예산 + 무효화 영역 범위 색인; 그 앞 acb08ea8: 프런트엔드용 게스트 메모리 접근 `Emulator::memory()`·`GuestMemory::data_ranges` 추가; 그 앞 408fdd0f: sync/upstream-2026-11-04 — upstream v0.2.19 동기화, RustJava 0.4.1+포크 04c7afe; 이전: sync/upstream-2026-09-21 — upstream v0.1.4 동기화+우리 델타, LGT strncat·util·stdlib·LWC·MC_im, SK-VM 키코드·프로퍼티·입력기·TextField, LBMP 마스크·그레이, LGT DrawString y=top, ez-java, KTF db seek·catch 예외 객체·레코드 DB 테이블, 메모리 수치 16MB, sprintf %i/정밀도, MC_fsRename, MC_grpEncodeImage/encodeImage, KTF 파일 API 이름 255·jar 리소스 비시드·NOENT, GetAccessLevel/GetExecNames, 프레임버퍼 destroy null 무시, LGT MC_fsList, msf.io.Message·wec.SYSTheme·wec.DMInfo, MC_grpRepaint 더티 스크린 FB present, KTF Java 점프 64비트 반환, 게임이 지운 동봉 파일 삭제 원장(.wie-removed), TIMEZONE 등 시스템 프로퍼티, java_check_type JVM subtyping, kfc 위젯 7클래스·lwc ButtonComponent·layout/isShown·setInputMethodListener, PlayListener END_OF_DATA(시스템 이벤트 큐·static 루트), fault 로그 스택, Clip null 데이터 NPE, AID 불일치 jar 폴백, ContainerComponent 자식 목록, PHONENUMBER 4자리 "0100", LGT 이미지 RGB565+알파 평면·MC_grpDecodeNextImage, KTF MC_GrpImage 규격 레코드(img·mask 핸들, RGB565+알파 마스크), KTF 그리기 컨텍스트 클립, LGT 화면 24줄 후행 여유·GC 해제 실패 누수 처리, LGT 오프스크린 FB destroy null 무시, LGT `.raptor` 진입점, WIPI-C 레코드 목록 오름차순, LGT MC_grpPostEvent·GetCurProgramID, lwc 셸 표시(net.wie.ShellCard), LGT TimerTask vtable 슬롯, KTF 예외 로그 메시지, 동봉 qtpdb DB(.idx/.db) 첫 열기 시드, KTF Java 인터페이스 호출 지점 트레이스, jar 바이트코드 클래스는 client.bin AOT 우선, KTF 테이블7 슬롯11=MC_fsTotalSpace, KTF 마스크 없는 이미지 마젠타 투명, KTF MC_knlGetDLLInterface·MXUserMemInterf, KTF GC 보수적 게스트 루트 스캔·배열 클래스 Object vtable, KTF init 콜백 throw-object 슬롯, Graphics getPixels/setPixels/getRGBPixels, KTF 예외 로그에 호출 지점 LR, InputStreamReader.read 요청 길이 채움, 새 프레임버퍼 검정 초기화, lwc Component setEventListener/setBackground/setForeground·ContainerComponent.removeAllComponents·ProgressComponent, java_throw 호출 지점 로그, BMP 키 인덱스 = biClrImportant 하위 바이트, KTF MC_knlFree 무효 핸들 무시, 파일은 open 시 생성·LGT 0x195 MC_fsFileAttribute, LGT MC_knlExit 0x68, MEDIADEVICES=SMAF, MC_fsMkDir 디렉터리 stat, SK-VM Xce MIDlet-Key 에뮬 가입자 재발급, PHONEMODEL=LG-KH1300, KTF 재배치 모듈 감지·재배치[로더 미완, 깨끗한 에러]). RustJava 포크 patch는 fac80d6. 로컬 ../wie 클론은 코어 디버깅 시 path 전환용.
- **FFI는 wie_app의 WieWeb 4-메서드 모델**을 따름: start / getFrame(폴링) / keyDown / keyUp.
  콜백 없음 — UI가 60fps로 프레임을 폴링. 키코드는 문자열("UP","OK","1","*","SOFT_L"...).
- **라이선스**: wie·RustJava·smaf·wipi 전부 MIT (저작권자 Inseok Lee). 고지 의무만 있음.
  사운드폰트 GeneralUser-GS는 상용배포 가능 라이선스. 게임 파일은 절대 동봉 금지(사용자 임포트만).

## 저장소 구조

```
wie-mobile/
├─ rust/                    # Rust 워크스페이스
│  ├─ Cargo.toml            # wie 크레이트를 path 의존성으로 (../wie — 로컬 클론 필요!)
│  │                        #   [profile.release-ios] = release 상속 (fat LTO)
│  ├─ Cargo.lock            # ★ wie/Cargo.lock 복사본 — RustJava 등 git rev 고정용. 재생성 금지
│  ├─ .cargo/config.toml    # Android NDK 링커 설정 (android26-clang — AAudio 때문에 26 필수, Windows 경로)
│  ├─ wipi_core/      # ★ 공통 코어 (Android/iOS 공유)
│  │  ├─ src/lib.rs         # create_emulator() — 포맷 자동감지 (wie_cli start()와 동일 분기)
│  │  ├─ src/session.rs     # 에뮬레이터 전용 스레드 + 키repeat(100ms) + 프레임/오류 폴링 API
│  │  └─ src/platform/      # MobilePlatform: screen(프레임캡처)/filesystem/database(wie_cli 이식)/audio
│  ├─ wipi_android/          # JNI 브리지 (Java_com_parkjeongseop_wipi_WipiNative_*) — session의 얇은 래퍼
│  │  └─ src/bin/headless.rs # UI 없이 검증하는 테스트 하니스 (프레임을 BMP로 덤프, macOS에서도 실행 가능)
│  │                        #   종료 시 "STUBS: <API>x<횟수> …" 한 줄로 미구현 API 호출 집계(RUST_LOG 무관)
│  └─ wipi_ios/              # C ABI 브리지 (wipi_init/start/get_frame/key_down/key_up/get_error/stop)
│     └─ include/wipi_ios.h  # 수기 관리 헤더 (Swift 브리징 헤더가 include)
├─ android/                 # Gradle 프로젝트 (AGP 8.10.1, Kotlin 2.1.21, Compose)
│  └─ app/src/main/
│     ├─ java/com/parkjeongseop/wipi/  # MainActivity(Compose UI+키패드+SAF), WipiNative(JNI 선언)
│     ├─ jniLibs/{arm64-v8a,x86_64}/libwipi_android.so  # cargo 빌드 후 수동 복사
│     └─ assets/GeneralUser-GS.sf2  # MIDI 사운드폰트 (첫 실행 시 filesDir로 복사)
└─ ios/                     # Xcode 프로젝트 (xcodegen — project.yml에서 생성, .xcodeproj는 산출물)
   └─ WipiEmulator/               # SwiftUI: ContentView(라이브러리↔에뮬 전환), EmulatorScreenView(60fps 폴링→CGImage),
                            # Keypad(Android와 동일 배치), WipiCore(C ABI 래퍼), Resources/GeneralUser-GS.sf2
```

전제: 형제 디렉토리에 `../wie` 클론 필요 (path 의존성). `../wie_app`, `../RustJava`, `../smaf`도 참고용으로 클론되어 있음.

## Android 빌드 (Mac 기준 — 2026-07-21 검증됨. Windows는 .cargo/config.toml 주석 참고)

```sh
# Rust (rust/ 에서) — .cargo/config.toml이 Mac NDK(darwin-x86_64) 경로로 설정됨
cargo build --release --target aarch64-linux-android   # 실기기
cargo build --release --target x86_64-linux-android    # AVD
# → .so를 android/app/src/main/jniLibs/<abi>/에 복사

# APK (android/ 에서) — AGP 8.10.1은 Gradle 8.x 필요 → brew의 gradle@8 사용 (gradle 9 비호환)
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
/opt/homebrew/opt/gradle@8/bin/gradle assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk

# 설치·테스트 — autoload 훅은 제거됨(2026-07-21). 라이브러리에 게임을 주입하고 탭으로 실행:
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb push <게임.zip> /data/local/tmp/game.zip
adb shell "run-as com.parkjeongseop.wipi sh -c 'mkdir -p files/games/test && cp /data/local/tmp/game.zip files/games/test/game.zip && echo {\\\"name\\\":\\\"테스트\\\",\\\"filename\\\":\\\"game.zip\\\"} > files/games/test/meta.json'"
adb shell am start -n com.parkjeongseop.wipi/.MainActivity
adb shell input tap <표지좌표>   # 라이브러리에서 게임 탭
```
주의: local.properties의 sdk.dir도 OS별로 다름 (Mac: ~/Library/Android/sdk).

## iOS 빌드 (Mac)

```sh
# Rust (rust/ 에서) — release-ios 프로필
cargo build --profile release-ios --target aarch64-apple-ios-sim -p wipi_ios   # 시뮬레이터
cargo build --profile release-ios --target aarch64-apple-ios -p wipi_ios      # 실기기

# Xcode 프로젝트 생성 + 빌드 (ios/ 에서)
xcodegen generate
xcodebuild -project WipiEmulator.xcodeproj -scheme WipiEmulator -sdk iphonesimulator \
  -destination 'platform=iOS Simulator,name=iPhone 17' -derivedDataPath build build

# 시뮬레이터 테스트 — autoload 훅은 제거됨(2026-07-21). 라이브러리에 게임 주입 후 탭으로 실행:
xcrun simctl boot "iPhone 17"; xcrun simctl install "iPhone 17" build/Build/Products/Debug-iphonesimulator/WipiEmulator.app
DATA=$(xcrun simctl get_app_container "iPhone 17" com.parkjeongseop.wipi data)
mkdir -p "$DATA/Documents/games/test" && cp <게임.zip> "$DATA/Documents/games/test/game.zip"
printf '{"name":"테스트","filename":"game.zip"}' > "$DATA/Documents/games/test/meta.json"
xcrun simctl launch --console-pty "iPhone 17" com.parkjeongseop.wipi   # --console-pty로 tracing 로그(stderr) 확인
# 탭은 cliclick(brew) 사용 — 시뮬레이터 창 좌표로 클릭
# Xcode 27은 Simulator.app 대신 DeviceHub.app(/Applications/Xcode.app/Contents/Applications/)이 시뮬레이터 창이다.
#  - 스크린샷은 simctl로(screencapture는 화면 기록 권한 대화상자를 띄움). 디스플레이가 둘인 기기(iPhone Duo)는
#    `xcrun simctl io <udid> screenshot --display=3 <파일>` (3=펼친 화면, 1=커버 화면)
#  - 탭은 cliclick c:, 스크롤은 cliclick 드래그가 안 먹는다 → CGEvent로 leftMouseDown/Dragged×30/Up을 16ms 간격으로 보낸다
#  - 글자 입력은 DeviceHub 툴바의 키보드 버튼을 켠 뒤 System Events keystroke
#  - 시뮬레이터를 하나 더 부팅하면 스왑이 12GB까지 차서 디스크가 바닥난다 — 이미 부팅된 것 하나만 쓴다
```

## 현재 상태 (2026-07-18)

완료: 화면(240×320 프레임 폴링→Bitmap), 터치 키패드, 파일 선택(SAF), 게임 저장(파일시스템/DB),
오디오(PCM=rodio/AAudio, MIDI=rustysynth+사운드폰트). 리듬스타1(KTF)로 플레이 검증됨.

해결된 이슈: AVD에서 BGM이 비프음으로 깨지던 문제 — 코드 아님. 스냅샷 복원 + 반복 재설치로
에뮬레이터 오디오 HAL이 열화된 것. **AVD에서 소리가 이상하면 콜드 부팅(`-no-snapshot-load`)부터 시도.**
물리 키보드 지원(hardwareKeyMap)과 진단 로그 제거 모두 최종 상태로 복원됨.

## 함정 모음 (시간 아끼는 지식)

- **Cargo.lock**: wie/Cargo.lock을 복사해 시드로 사용(버전 정렬). RustJava는 crates.io +
  [patch.crates-io]로 포크 rev 고정(f414a98, RustJava 0.2.0 기반) — **wie와 앱의 patch 섹션을 항상 일치**시킬 것.
- **logcat TRACE 로그 = 에뮬레이션 수십 배 감속**. nativeInit에서 EnvFilter "info" 고정.
- **cpal(AAudio)**: ①링커가 android26+ 이어야 함(-laaudio) ②ndk-context 초기화 필수 —
  일반 JNI 앱은 자동 초기화가 없어서 nativeInit(context)에서 initialize_android_context() 호출.
  빠뜨리면 오디오 스레드가 조용히 panic (증상: 소리 없음, "audio output opened" 로그 부재).
- **0ms 탭은 게임이 못 잡음** (adb input tap). 실터치/`input swipe x y x y 300`은 OK.
- **테스트 자동화**: autoload 훅은 제거됨(2026-07-21) — 라이브러리(files/games/)에 run-as로 게임 주입 후 탭.
  게임 데이터 초기화: `run-as com.parkjeongseop.wipi rm -rf files/games/<id>/data`.
- 게임은 시간 기반 로딩 — 화면 검다고 바로 판단 금지, 몇 초 기다릴 것.
- **headless 세이브 오염**: headless는 출력 prefix의 부모 디렉토리에 `wie_data/`(세이브)를 만든다.
  여러 실행이 같은 디렉토리에 prefix만 달리해 쓰면 세이브를 공유해 **실행마다 다른 장면**이 나온다
  (스토리 진행 게임에서 로그와 프레임이 안 맞는 원인). 결정적 재현이 필요하면 실행마다 전용 디렉토리를 새로 만들 것.
- AVD에서 물리 키보드가 앱에 안 들어오면 config.ini의 `hw.keyboard = yes` 확인 (avdmanager 기본값 no).
- (Windows 한정) 실기기 SM-G977N은 USB adb가 지속 전송 ~5초마다 끊김(원인 미상, 케이블 교체 필요).
  cargo-ndk는 windows-gnu 툴체인에서 설치 불가 → .cargo/config.toml에 링커 직접 지정으로 대체.

## iOS 포팅 현황 (2026-07-18)

완료 (실기기 검증됨):
- **wipi_core 추출**: platform(screen/filesystem/database/audio) + session(스레드/키repeat/폴링)을
  공통 크레이트로. wipi_android는 JNI 변환만, wipi_ios는 C ABI 변환만 하는 얇은 래퍼.
- **wipi_ios C ABI**: wipi_init/start/get_frame(RGBA)/key_down/key_up/get_error/poll_vibrate/stop — include/wipi_ios.h.
- **SwiftUI 앱**: ios/ (xcodegen). 런처(fileImporter)+에뮬레이터 화면(60fps Timer 폴링→CGImage)+키패드
  +진동(Core Haptics)+설정(SettingsView). UIFileSharingEnabled로 게임 임포트. (autoload 훅은 2026-07-21 제거)
- **설정**: 진동 On/Off+세기 슬라이더(0~150%), 사운드 On/Off+볼륨 슬라이더(@AppStorage). RetroArch 방식 —
  게임 원본 값에 사용자 배율만 곱함(코어 불변). 라이브러리/에뮬화면(우상단 톱니) 양쪽에서 sheet로 접근.
  볼륨은 **PCM(효과음)/MIDI(배경음악) 분리 조절**(2026-07-21, 웹버전 volume-pcm/volume-midi와 동등) —
  사운드폰트 음량과 게임 내장 샘플 음량이 게임마다 달라 밸런스 보정 필요. AudioCommand::SetVolume{pcm,midi}
  →각 Player.set_volume. FFI: wipi_set_volume(pcm,midi) / nativeSetVolume(pcm,midi). 설정 키 pcmVolume/midiVolume.
- **키패드 햅틱**(2026-07-21): 화면 키패드 키 다운 시 가벼운 탭. 설정 토글 keypadHaptics(기본 ON, 진동 섹션).
  게임 진동과 독립(호스트 UI 피드백), 하드웨어 키보드/게임패드에는 미적용(물리 피드백 존재).
  Android: performHapticFeedback(VIRTUAL_KEY). iOS: **CHHapticEngine 트랜지언트로 재생** —
  ★함정: UIImpactFeedbackGenerator는 CHHapticEngine(게임 진동용)이 가동 중이면 무시됨.
  키패드는 게임 화면에만 있어 항상 충돌 → 같은 엔진의 캐시된 tapPlayer로 통일 (Haptics.tap()).
- **게임 컨트롤러/키보드**(ControllerInput.swift): GCController(dpad·스틱→방향, A→OK, B→CLR, X/Y→*/#,
  숄더→소프트키) + GCKeyboard(Android hardwareKeyMap과 동일: 123/QWE/ASD/ZXC→키패드, Enter·Space→OK,
  Backspace→CLR, Shift→소프트키, F1/F2→CALL/HANGUP). 게임 화면에서만 활성(onAppear/onDisappear).
- **브랜딩**: 앱명 "WIPI 에뮬레이터"(홈 화면 CFBundleDisplayName "WIPI 에뮬"), 번들 ID **com.parkjeongseop.wipi**
  (구 dev.wie.app에서 변경 — "wie" 회피. 출시 후엔 번들 ID 영구라 출시 전에 확정함. 기기의 구 앱은 제거됨).
  WIPI는 TTA 기술표준명이라 사용 무방(J2ME Loader 선례). "wie"는 원작자 프로젝트명이므로 브랜드에 사용하지 않음
  (고지 화면 크레딧은 별도). Android도 namespace/JNI 심볼까지 com.parkjeongseop.wipi로 통일함(2026-07-21).
  아이콘: 픽셀 폴더폰(주황/청록, 화면에 하트+음표) — ios/make_icon.py로 생성한 오리지널 아트(재생성 가능),
  Assets.xcassets/AppIcon 1024 단일 사이즈. 부제(앱스토어): "한국 피처폰 게임 에뮬레이터" 예정.
- **게임 라이브러리**: 표지 그리드가 메인 화면(LibraryView/GameLibrary). 콘솔 에뮬과 달리 WIPI 패키지는
  표지·이름이 zip 안에 동봉됨 — big.icon(PNG)/__adf__의 Name을 코어에서 추출(wipi_game_icon/wipi_game_name).
  게임명은 EUC-KR(CP949)이라 Swift에서 디코딩. 임포트 시 Documents/games/<UUID>/에 복사 + 표지/이름 캐시,
  게임별 세이브(data/)라 삭제 시 함께 제거. + 버튼 임포트, 롱프레스 삭제, 탭 실행. 저해상도 아이콘은 nearest 확대.
  (참고: extract_metadata 스모크 테스트는 WIE_TEST_ROM 환경변수로 실제 게임 지정 시 실행 — wipi_core/src/lib.rs)
- **게임 종료(exit) 연결**: 코어의 platform().exit()(게임 종료 API) → MobilePlatform이 플래그 세팅 →
  session::take_exit_requested → wipi_poll_exit(폴링) → EmulatorScreenView onExit → 에뮬 정지 후 라이브러리 복귀.
  진동과 동일 패턴. **검증**: 즉시 exit하는 helloworld를 실행하면 잠깐 로딩 후 라이브러리로 자동 복귀 확인.
- **호스트 위생 (티어1)**: ①화면 자동잠금 방지(EmulatorScreenView onAppear에서 isIdleTimerDisabled=true, 종료 시 false)
  ②오디오 세션(AudioSession.swift, .playback — 무음스위치 무관 재생. configure는 앱 시작, activate/deactivate는 게임 화면 진입/종료)
  ③백그라운드 전환(scenePhase onChange — 백그라운드 시 세션 deactivate, 복귀 시 activate). 실제 체감(화면/스피커/홈복귀)은 실기기 확인 필요.
- **일시정지 메뉴**: scenePhase background → wipi_set_paused(true) → session tick 루프 정지(게임 세계 얼림,
  에뮬 표준 방식). **복귀해도 자동 재개하지 않고** 오버레이 유지 — 탭하면 재개, **[게임 종료] 버튼으로 라이브러리 복귀**
  (2026-07-21 추가 — Delta/PPSSPP처럼 일시정지 메뉴가 종료 허브. iOS는 이게 유일한 인앱 종료 수단).
  수동 일시정지 버튼(⏸) 우상단. Android back: 즉시 종료가 아니라 **일시정지 열기, 일시정지 중 back 한 번 더 = 종료**
  (실수 종료 방지, Android 에뮬 관례). 검증: 시뮬에서 백그라운드→복귀 시 오버레이+프레임 정지 확인.
  한계: 게임에게 알리는 정식 WIPI 생명주기(Jlet pauseApp 등)는 코어 Event enum에 Pause가 없어 불가 — wie 포크 필요.
  또한 platform.now()가 실제 epoch라 재개 시 게임이 보는 시간은 점프함(멈춘 동안의 타이머가 일괄 발화).
- **진동**: 코어의 Platform::vibrate → MobilePlatform이 요청 저장 → session::take_vibration →
  wipi_poll_vibrate(폴링, 콜백 없는 설계 유지) → Swift Haptics(CHHapticEngine). **WIPI API 충실**:
  진동 세기는 API에 level 0~10으로 존재(MC_mdaVibrator/Vibrator.on/Vibration.start + getLevelNum).
  duration을 지정 시간만큼 연속 진동(상한 5초), intensity(0~100)를 0.5+0.5x로 반영(단계 구분 유지, 최소 0.55 보정),
  duration/intensity가 0이면 skip(진동 끄기 신호 — SKVM stop()이 vibrate(0,0) 호출). Android는 아직 로그 스텁(대칭 미구현).
- **검증**: **실기기(iPhone 16, iOS 26.5.2)에서 리듬스타1(KTF) 실행 확인** — 타이틀 렌더링, 사운드폰트/CoreAudio,
  WIPI C API 활발히 호출(MC_mdaClipSetVolume 등), 50초+ error/panic 0건. 시뮬레이터에선 helloworld_ktf/lgt 검증.

iOS 함정 모음:
- **LTO는 crate-type에 달려 있다**: wipi_ios는 `["staticlib"]`, wipi_android는 `["cdylib"]`만 둔다. `"lib"`(rlib)을 같이 내면
  cargo가 그 크레이트의 LTO를 경고 없이 끈다 — 0.3.2까지 두 플랫폼 모두 그 상태였고 타이틀 CPU 비용이 약 1.5배였다.
  staticlib LTO 산출물은 기계어 오브젝트뿐이라 Xcode ld의 LLVM 버전과 무관. 링크는 -lwipi_ios + AudioToolbox/CoreAudio/CoreHaptics.
- 예상대로 cpal(CoreAudio)은 iOS에서 초기화 없이 그대로 동작 (ndk-context 불필요).
- 시뮬레이터 로그는 `simctl launch --console-pty`, 실기기는 `devicectl device process launch --console`로 stderr 확인.
- **C ABI에 심볼 추가 시**: 디바이스+시뮬레이터 .a 둘 다 재빌드해야 링크 심볼이 일치 (안 하면 한쪽 빌드 깨짐).

실기기 배포 절차 (자동 서명, Personal Team 7WYMPDQCGP):
```sh
cargo build --profile release-ios --target aarch64-apple-ios -p wipi_ios   # rust/ 에서
xcodegen generate                                                          # ios/ 에서
xcodebuild -project WipiEmulator.xcodeproj -scheme WipiEmulator -sdk iphoneos \
  -destination 'platform=iOS,id=<UDID>' -derivedDataPath build-device -allowProvisioningUpdates build
xcrun devicectl device install app --device <UDID> build-device/Build/Products/Debug-iphoneos/WipiEmulator.app
# 게임 주입: 라이브러리 폴더(Documents/games/<id>/)로 복사 (autoload 훅은 제거됨)
xcrun devicectl device copy to --device <UDID> --domain-type appDataContainer \
  --domain-identifier com.parkjeongseop.wipi --user mobile --source <로컬 games 폴더> --destination Documents/games
xcrun devicectl device process launch --device <UDID> --console com.parkjeongseop.wipi
```
- 기기 UDID: `xcrun devicectl list devices` (available/paired) 또는 `device info details`의 udid.
- 실기기 스크린샷 CLI 없음(idevicescreenshot 미설치, devicectl에 screenshot 없음) — 필요시 libimobiledevice 설치.

- **오픈소스 고지**(LicensesView.swift): 설정→정보→오픈소스 라이선스. wie/RustJava/smaf(MIT, Inseok Lee),
  rodio(MIT)/cpal(Apache-2.0), rustysynth(MIT), GeneralUser GS(자체 무료 라이선스) — 원문 포함, dlunch 크레딧.
  라이선스 원문은 각 저장소/cargo 캐시에서 확인한 실제 저작권 표기 사용.

남은 것 (출시 전):
1. 진동 실체감 최종 확인 — 리듬스타 곡 플레이 진입해야 vibrate 호출됨(타이틀/메뉴에선 0건)
2. 티어1(화면잠금/오디오세션/백그라운드/exit) 실기기 체감 확인 — 코드는 완료, 시뮬 컴파일/실행 검증됨
3. **백그라운드 오디오 재개 한계**: 앱 백그라운드 시 세션 deactivate하지만, 복귀 후 cpal(AudioUnit) 스트림이
   자동 재개 안 될 수 있음. 소리 안 나오면 오디오 스레드/스트림 재시작 필요(Rust 쪽 과제).
4. 앱스토어 제출: App Store Connect 앱 생성(이름 중복 확인), 스크린샷, 부제 "한국 피처폰 게임 에뮬레이터"
5. (선택) XCFramework 묶음, CADisplayLink 전환

## 데모 게임 (2026-07-21, 심사·첫경험용)

### WIPI C(zip) 버전 — 내장 데모 (2026-07-21 추가)

"jar는 순수 J2ME 아니냐" 지적으로 **정통 WIPI C(Clet) 데모**를 추가 제작 (demo/wipi_c/):
- **dlunch/wipi SDK**(Rust로 WIPI 앱 작성, MIT)로 heart_catch.rs 작성 → nightly + -Zbuild-std +
  **thumbv4t-none-eabi**(ARM) 빌드 → wipi_archiver로 KTF zip 포장 → big.icon/Name(EUC-KR) 후처리.
  빌드 재현: demo/wipi_c/build.sh (SDK 클론→주입→빌드→포장).
- **배포 방식 변경(2026-07-21 사용자 결정): 내장하지 않음 — 둘 다 임포트 전용.** 시드 로직/번들 리소스 제거.
  demo_wipi.zip(KTF C)과 demo.jar(J2ME) 모두 demo/에만 존재, 심사 노트에 두 링크+임포트 절차 기재 예정
  → 심사관이 zip/jar 두 형식과 WIPI-C/J2ME 두 경로, 그리고 임포트 기능 자체를 검증.
  라이브러리 빈 상태가 기본 첫 화면(안내 문구 존재). 기기에 남아 있던 시드 엔트리: 갤럭시는 제거,
  iPhone은 일반 항목으로 남음(롱프레스 삭제 가능).
- ★학습: KTF·LGT 포장 zip은 **ARM 바이너리 필수**(client.bin/binary.mod 하드 요구) — 순수 자바 WIPI(Jlet)
  데모는 현 wie 구조상 불가 (org.kwis Main 부트스트랩이 KTF ARM 경로 안에만 있음).
- ★SDK 버그 발견(기여 후보): wipi SDK color_to_pixel이 fb.bpp 무시하고 ARGB8888 고정 패킹 —
  wie는 16bpp(RGB565)라 색 깨짐. 데모는 RGB565 값을 하위 16비트에 인코딩해 우회 (heart_catch.rs rgb() 참고).
- SDK의 App 트레이트에 on_pause/on_resume 존재 — WIPI 생명주기 통지 구현 시 참고.

### J2ME(jar) 버전 — 심사노트 임포트용

demo/ — 자체 제작 J2ME MIDlet "하트 캐치" (MIT, 우리 소유): 좌우/4·6키로 바구니 이동해 하트 받기,
점수·한글 안내 표시. build.sh(javac --release 8 + 스텁 컴파일, RustJava classfile 45~70 지원 확인) → demo.jar.
~~앱에 내장~~(2026-07-21 철회 — 임포트 전용으로 전환, 위 WIPI C 섹션 참고).
**jar 안에 big.icon(128px 픽셀 하트, make_cover.py)+__adf__(EUC-KR 이름) 동봉** — KTF/LGT/SKT jar 감지에
영향 없음(각각 client.bin/binary.mod/매직바이트 검사 확인). 따라서 demo.jar 자체가 **심사관 임포트용 파일**도 겸함:
+ 버튼으로 임포트하면 표지·이름 추출까지 전체 플로우 시연 (심사 노트에 저장소 raw URL 첨부 예정).
검증: headless 프레임(한글 포함), 추출 스모크(icon 326B/name 15B), 시뮬 새설치 시드에 하트 표지 표시.
★발견 1: RustJava에 java.lang.StringBuilder 미구현 — 최신 javac의 문자열 연결(+)이 여기로 컴파일됨.
데모는 StringBuffer 명시 사용으로 우회. **RustJava 기여 후보 1호** (StringBuilder 구현).
★발견 2: 고정핀 RustJava(62cf0c6a)엔 Random.nextInt(int)도 없음 (upstream엔 이후 추가됨) —
게임 스레드가 NoSuchMethodError로 조용히 죽어 "화면 멈춤"으로 나타남. 데모는 자체 LCG로 우회.
교훈: **자바 스레드의 uncaught exception은 앱 에러로 안 뜨고 조용한 프리즈가 됨** (개선 후보 —
uncaught 시 session error로 승격). wie rev 범프 시 nextInt는 자연 해결.

- **버전 통일**(2026-07-21): iOS는 project.yml에 버전 미지정 시 Xcode 기본 1.0이 박힘 → Info.plist properties에
  CFBundleShortVersionString/Version 명시로 Android versionName(0.1.0)과 통일. (설정 화면 버전 표시 불일치로 발견.)
- **스토어 스크린샷**: store/ios(1320×2868, 6.9") · store/android(1080×2400) 각 4컷(라이브러리/게임플레이/일시정지/설정).
  콘텐츠는 자체 데모(하트 캐치)만 — 상용 게임 화면 배제. Android는 AVD(store, android-35 arm64)로 촬영,
  데모 status bar(sysui demo: 9:41/배터리100/알림숨김). iOS는 status_bar override + cliclick(게임화면 톱니 y≈100).
  README 표시용 대표 4컷은 docs/images/.

## i18n (2026-07-21, 영어 기본 + 한국어)

개발/기본 언어 영어, 기기 로케일이 한국어면 한국어. 49개 문자열 마스터 → 4개 리소스 생성(scratchpad/i18n.json 참고 가능):
- **iOS**: WipiEmulator/{en,ko}.lproj/Localizable.strings + InfoPlist.strings(앱명). project.yml developmentLanguage: en.
  SwiftUI Text("key")/Toggle("key")는 LocalizedStringKey 자동 조회. String 필요한 곳(에러/포맷)은
  NSLocalizedString+String(format:) (%@ 인자). LibraryView/SettingsView/LicensesView/ContentView/WipiCore/
  EmulatorScreenView 전부 키로 교체. VolumeRow.label·LicenseEntry.roleKey는 LocalizedStringKey 타입.
- **Android**: res/values/strings.xml(en 기본) + res/values-ko/strings.xml. build.gradle localeFilters=[en,ko].
  Compose는 stringResource(R.string.key), Composable 밖(에러 문구)은 getString(R.string.key, arg).
  라이선스 role은 License.roleRes: Int. 매니페스트 android:label=@string/app_name.
- **앱명**: 영어 "WIPI Emu" / 한국어 "WIPI 에뮬" (홈 화면 표시명).
- 키 이름은 양 플랫폼 공유(snake_case): settings_*, error_*, action_*, emulator_*, library_*, license_role_* 등.
- **검증**: iOS 시뮬 -AppleLanguages "(en)"/"(ko)"로 설정 화면 영어/한국어 전환 확인. Android AVD 로케일 전환 검증.

## Android 대칭 구현 완료 (2026-07-21)

iOS와 동일 기능 세트가 Android에도 구현됨 (갤럭시 실기기 R3CM409ZZPZ 검증):
- **JNI 추가**: nativePollVibrate(LongArray[2]) / nativeSetPaused / nativeSetVolume / nativePollExit /
  nativeGameIcon / nativeGameName (jni_bridge.rs — wipi_core::session의 얇은 래퍼)
- **UI**(Compose): GameLibrary.kt(임포트/표지·이름 캐시/게임별 세이브 data/), Settings.kt(사운드·진동 설정
  +오픈소스 고지, SharedPreferences), Haptics.kt(Vibrator, 세기조절 불가 기기는 DEFAULT_AMPLITUDE 폴백),
  MainActivity.kt(화면 전환 Library/Emulator/Settings/Licenses + 일시정지 오버레이 + FLAG_KEEP_SCREEN_ON
  + 폴링 통합: 프레임/진동/exit/오류). 게임명 디코딩은 Charset "EUC-KR".
- **브랜딩**: label "WIPI 에뮬", 픽셀 폴더폰 아이콘(mipmap 5종, sips로 icon_1024.png 축소),
  applicationId/namespace com.parkjeongseop.wipi (2026-07-21 wie 명칭 제거 때 JNI 심볼까지 통일). VIBRATE 권한 추가.
- **검증**: 라이브러리(표지+이름) → 탭 실행 → 홈 → 복귀 시 일시정지 오버레이 → 탭 재개까지 실기기 확인.
  설정/고지 화면은 컴파일·코드 검증(시각 확인은 추후). run-as로 files/games/에 직접 게임 주입 가능(테스트).
- 주의: buildConfig=true 필요(설정의 버전 표시). am start 컴포넌트는 com.parkjeongseop.wipi/.MainActivity.

### wie 명칭 제거 (2026-07-21, 공개 레포 준비)

우리 산출물에서 원작자 프로젝트명 "wie"를 제거 (upstream 의존성 이름 wie_*는 당연히 유지):
크레이트 wie_mobile_core/wie_android/wie_ios → **wipi_core/wipi_android/wipi_ios**, C ABI wie_* → **wipi_***,
헤더 wipi_ios.h, JNI Java_dev_wie_app_WieNative_* → **Java_com_parkjeongseop_wipi_WipiNative_***,
Kotlin 패키지 dev.wie.app → com.parkjeongseop.wipi (WieNative→WipiNative, WieTheme→WipiTheme),
iOS 타깃/폴더 WieApp → **WipiEmulator** (WieCore→WipiCore, 스킴/앱 경로 변경 주의).
반대급부로 README에 dlunch/wie 크레딧을 눈에 띄게 유지. GitHub: ParkJeongseop/WIPI-Emulator.

### 디자인 원칙 (2026-07-21 확정)

- **기능·플로우는 iOS가 명세** (어떤 기능이 있고 어떻게 이동하나 — 항목 구성까지 동일하게)
- **look & feel은 각 플랫폼 관례** — iOS는 SwiftUI Form/sheet/SF Symbols, Android는 Material 3
  (Scaffold+TopAppBar+ListItem+카테고리 서브헤더, "완료" 없이 즉시 적용, Material You 동적색상+다크 —
  Theme.kt WipiTheme). 설정 화면을 iOS Form 이식으로 만들었다가 "구리다" 피드백 받고 Material 표준으로 재작성함.
  라이브러리도 TopAppBar(좌정렬 타이틀+우측 액션) 표준 구조.

### iOS 화면 명세 정렬 (2026-07-21, "기능 대칭"을 넘어 "화면 대칭"으로)

원칙: 기능만 맞추고 화면 구성을 재량 처리했던 것을 전수 비교(A버그 2/B동작 7/C시각 6+)로 찾아 정렬:
- 버그 수정: ①emulatorRunning 죽은화면 복귀 버그 — 설정을 화면 전환이 아닌 **오버레이**(iOS sheet 대응)로 바꿔
  구조적으로 해결(에뮬이 뒤에 살아있고 폴링 계속) ②시스템 back → 앱 종료가 아니라 라이브러리 복귀(BackHandler)
- 동작 정렬: ON_PAUSE에서 일시정지(iOS .inactive 대응), 임포트 zip/jar 필터(OpenDocument), 임포트 실패 알럿,
  하단 빨간 에러 배너(탭 닫기), autoload 실패 표시, 게임패드 버튼(BUTTON_A/B/X/Y/L1/R1→OK/CLR/*/#/소프트키)
  +왼스틱(onGenericMotionEvent, 임계 0.5 — iOS GCController와 동일 매핑)
- 화면 정렬: **키패드 겹침 버그 수정**(fillMaxSize+aspectRatio 오버플로 → ContentScale.Fit로 영역 내 레터박스),
  키 눌림 피드백(alpha 0.6), Material 아이콘(material-icons-extended — 이모지 제거), 라이브러리 헤더(톱니/+/큰타이틀),
  빈 상태(아이콘+2줄), 삭제 확인 다이얼로그, 설정 Form 구조(섹션/스피커 아이콘/우상단 완료/버전 행),
  고지 목록→상세 구조. iOS 쪽도 인앱 타이틀 "WIE"→"WIPI 에뮬" 수정(리브랜딩 누락이었음).
- 실기기 검증: 라이브러리 헤더/키패드 분리/back 복귀/설정 Form/고지 상세 스크린샷 확인.
- **세션 자가복구**(session.rs): "게임 탭 → 지원하지 않는 형식" 오보 증상 — 실체는 이전 세션 미정리로
  session::start가 "already running"으로 동기 실패한 것(폴백 메시지가 오해 유발). 수정: 단일 세션 앱이므로
  start가 기존 세션을 만나면 오류 대신 **정지·join 후 새로 시작**(warn 로그 남김). 실행→종료→재실행 3회 검증.
- **에러 표준**(2026-07-21): 코어 take_error가 `SessionError{kind, message}` 반환 — kind는
  LoadFailed(0, create_emulator 실패=형식/손상) | Runtime(1, tick 실패=호환성), message는 영어 진단 원문.
  FFI: iOS `wipi_get_error(buf,cap,out_kind)`, Android `nativeGetError(outKind: IntArray)`.
  호스트가 kind로 한국어 카피 선택(양 플랫폼 동일 문구, iOS WipiCore.describeError / Android pendingError()) +
  둘째 줄에 진단 원문(호환성 제보용). 시작 동기 실패는 "게임을 시작할 수 없어요. 다시 시도해 주세요."
  (형식 언급 제거 — 동기 실패는 형식과 무관). 검증: 가짜 zip → LoadFailed 문구+EOCD 원문 배너, 리듬스타 회귀 OK.

## 피드백 메일 기능 (2026-11-26) — 키패드 레이아웃 · 게임 속도 · 메모리 치트
- **키패드 레이아웃**: 설정 `keypadLayout` = phone(기본, 3×7) | gamepad(위 줄 소프트키·통화·CLR, 왼쪽 십자키+OK,
  오른쪽 숫자 3×4) | gamepadMirrored(좌우 반전). `keypadSize` = small | normal | large (iOS 33/40/50pt, Android 36/44/54dp).
  게임패드 배치는 키패드가 3줄 낮아져 게임 화면이 그만큼 커진다. iOS Keypad.swift / Android MainActivity의 Keypad·KeyGrid.
- **게임 속도**: 설정 `gameSpeed`(퍼센트 50/100/150/200/300, 전역). `MobilePlatform::now()`가 `GameClock`으로 시간을 늘리거나 줄인다
  (속도를 바꾸는 순간 시간이 튀지 않게 앵커를 다시 잡음, 10..=1000 clamp). 소리는 원래 속도. FFI `wipi_set_speed(percent)` /
  `nativeSetSpeed(percent)` — 게임 시작 직후와 설정 변경 시 호출. 실측: 데모가 300%에서 약 2.5~2.8배(상대 타이머의 실시간 오버헤드).
- **메모리 치트**(`wipi_core/src/cheat.rs`): 값 검색 → 게임에서 값을 바꾼 뒤 좁히기 → 주소 저장 → 쓰기/고정.
  - `Cheats` 상태는 에뮬레이터 스레드 소유. 호스트 호출은 채널로 넘긴 작업이 루프 맨 위에서(일시정지 중에도) 실행되고,
    고정 값은 매 tick 직전에 다시 쓴다. 후보 100만 개 초과면 목록을 버리고 개수만 돌려준다(`MAX_CANDIDATES`).
  - KTF/LGT는 게스트 메모리(wie `Emulator::memory()`), SK-VM/J2ME는 자바 힙(wie `Emulator::java_heap()`, 2026-12-01)에서 찾는다.
    자바 힙 검색은 정수 값(정적 필드·객체 필드·원시 배열 원소)을 폭으로 고른다: 4바이트 = int·long, 2바이트 = short·char, 1바이트 = byte·boolean.
    화면의 "주소"는 자리마다 붙인 번호(세션 동안 같은 자리는 같은 번호, `cheat.rs` `HeapSlots`)라 게임을 다시 시작하면 맞지 않는다 —
    저장된 치트의 "현재 값"이 비면 다시 검색. 쓰기는 부호 있는 값으로 자리의 타입에 맞춰 넣는다.
    검증: J2ME 데모에서 MISS 값을 77로 고정 → 화면에 "MISS 77"(`WIE_SESSION=1 WIE_CHEAT_FREEZE=6:1:77`), SK-VM 교실이데아 검색 19ms(디버그 빌드).
  - FFI: iOS `wipi_cheat_supported/search/results/read/write/freeze/unfreeze`, Android `nativeCheat*`
    (`nativeCheatResults`는 후보마다 `주소<<32 | 값`, 폭 두 원소인 LongArray, iOS `wipi_cheat_results`는 주소·폭·값 배열,
    `nativeCheatRead`는 실패 시 -1). 4바이트 값은 부호 있는 수로, 1·2바이트는 부호 없이 표시.
  - **검색 폭 기본값은 자동**(width 0, 2026-12-01 — GameGuardian Auto·ArtMoney 방식): 값이 들어가는 폭(1·2·4, 음수는 그 폭의 부호 범위)을
    모두 찾고, 좁히기는 새 값이 들어가지 않는 폭의 후보를 버린다. 한 주소에 폭이 여럿 남으면 결과에는 가장 작은 폭 하나만(옆 바이트를 덮지 않게),
    내부 후보는 모두 유지(값이 커지면 넓은 폭이 살아남게). 일치 수는 주소 수. 1·2·4바이트 직접 선택은 그대로 남겼다.
  - 저장: 게임 id별(iOS UserDefaults `cheats.<id>`, Android prefs). **고정 상태는 저장하지 않는다** — 재시작하면 주소가 바뀔 수 있어
    저장된 치트는 꺼진 채 복원되고, 행에 "현재 값"을 보여 줘 주소가 아직 맞는지 판단하게 한다. 게임 삭제 시 함께 지운다.
  - UI: 일시정지 오버레이의 "치트" 버튼 → iOS 시트(CheatView.swift) / Android 전체 화면(Cheats.kt). 목록은 앞 50개만.
- **버튼 지정**(2026-12-01): 설정 > 키패드 > "컨트롤러·키보드" → 휴대폰 키 22개 목록, 행을 누르고 키보드 키/컨트롤러 버튼을 누르면 그 키에 지정
  (한 버튼은 한 휴대폰 키만, 다른 키에 있던 지정은 옮겨진다), 지우기·기본값 복원. 기본값은 이전 고정 매핑과 같다. 왼쪽 스틱은 항상 방향키.
  - Android `Controls.kt`: `ButtonMap`(키 코드 → 키, prefs `buttonMap` = "코드=키;…"), 지정 대기는 `KeyCapture.listener`를
    `MainActivity.dispatchKeyEvent`가 먼저 본다(다이얼로그 창은 키를 가져가므로 화면 안 오버레이). 뒤로·홈·음량·전원은 지정 불가.
  - iOS `ControllerInput.shared`가 앱 시작부터 붙어 있고 게임 화면에서만 `active`. id는 `kb:<HID 사용 코드>`·`pad:<버튼>`,
    UserDefaults `buttonMap`. `ControlsView`가 `capture`를 건다.
  - 두 입력이 같은 키를 누르면 둘 다 놓을 때 키를 뗀다(입력별 보유 수). 놓을 때는 누를 때의 키를 놓는다.
  - 검증: AVD에서 지정 화면·대기 오버레이·`adb input keyevent`로 지정 저장, 게임에서 새 키와 기존 키 동작. iOS는 타입 검사만(부팅된 시뮬레이터 없음).
- **모드**: 별도 기능 없음 — 아카이브는 서명 검사 없이 그대로 로드되므로 수정한 zip/jar을 임포트하면 된다.
- **headless**: `WIE_SPEED=<퍼센트>`, `WIE_CHEAT=<값>`(검색 결과 개수 출력), `WIE_CHEAT_FREEZE=<초>:<값>:<새 값>`(그 초에 찾아 고정, 마지막 프레임 저장 — 둘 다 `WIE_SESSION=1`에서), 초당 줄에 `changed=`(내용이 바뀐 프레임 수) 추가.
- 검증: `cargo test -p wipi_core`(게임 시계·치트), headless 속도 50/100/300% → changed 10/19/47, Android AVD와 iOS 시뮬레이터(iPhone Duo)에서
  데모로 레이아웃 3종·크기·3× 속도·검색 → 좁히기(1개) → 저장 → 고정 → 재시작 후 복원(고정 꺼짐)까지 확인. 실기기는 미검증.

## 대화면·가로 레이아웃 (2026-12-02)
- iOS `TARGETED_DEVICE_FAMILY` 1,2(iPad 네이티브), iPhone 세로·가로, iPad 네 방향(Split View·Stage Manager 크기 변경을 받으려면 필수).
  Android는 `screenOrientation` 제거, `configChanges`에 `screenLayout|smallestScreenSize|density|uiMode`까지 — 빠지면 회전·접이식 펼침·화면 밀도 변경 때
  액티비티가 다시 만들어져 **게임이 꺼지고 라이브러리로 돌아간다**(AVD `wm density`로 재현했었음).
- 배치는 기기 방향이 아니라 **쓸 수 있는 영역의 비율**로 고른다: 게임 화면을 높이에 맞췄을 때 한쪽 옆이 150pt/dp 이상 남으면 가로 배치
  (왼쪽 방향키 패널 = ◁·📞 + 방향키 3줄, 오른쪽 숫자 패널 = CLR·▷ + 숫자 4줄, 좌우 반전 설정이면 양쪽 교체, 패널 위 48 비움 = 아이콘 자리),
  아니면 세로 배치(키패드 최대 폭 480). iOS `SideKeypad`(Keypad.swift) / Android `SideKeypad`(MainActivity.kt).
- 검증: AVD 휴대폰 세로·가로(회전 중 게임 유지, 가로에서 ▶ 입력), `wm size 1600x2560 density 320` 태블릿 세로·가로, iPad Pro 11 시뮬레이터 세로·가로.
  iPhone 가로는 iOS에서 같은 코드 경로지만 직접 보지는 않았다. ⚠️ iPad 시뮬레이터 하나에 스왑이 7GB 넘게 늘어 디스크가 바닥났다(158MB) — 쓰고 바로 끈다.
- **게임 화면 크기**(설정 `screenScale`, iOS `ScreenScale` / Android `ScreenScale`): 자동(기본) | 꽉 채우기 | 선명하게(들어가는 최대 **정수** 배율, 기기 픽셀 기준) |
  작게(정수 배율 − 1). 자동 = 태블릿(짧은 변 600pt/dp 이상)은 선명하게, 휴대폰은 꽉 채우기 — 휴대폰 가로는 약 3배라 정수로 내리면 2배로 3분의 1이 줄어서.
  정수가 아닌 배율(예 4.3배)은 최근접 확대에서 픽셀 폭이 4·5칸으로 섞여 작은 글자가 들쭉날쭉해진다(대화면일수록 잘 보임).
  iOS는 포인트 × `displayScale`로, Android는 px로 계산해 이미지 크기를 직접 정한다. 가로 배치 판정도 그 크기로 하므로 게임이 작아지면 양옆 패널이 넓어진다.
  검증(AVD): 태블릿 가로 960×1200(4.0배)·세로 5.0배, 휴대폰 세로 작게 3.0배, 휴대폰 가로 자동 = 꽉 채우기. iOS는 빌드만(시뮬레이터 입력 연결 전 탭 실패, 디스크 때문에 재시도 안 함).

## ARM 실행 속도 — 휴대용 AOT 실행기 (2026-11-26)
- 피드백 메일 4번(아이폰에서 프레임이 낮다)의 원인: 앱은 ARM을 한 명령어씩 해석(arm32_cpu, M2에서 약 87 MIPS)했고, 웹판은 wie의 AOT가
  타이틀 코드를 Wasm으로 번역해 브라우저 JIT로 돌린다. iOS는 실행 가능한 메모리를 만들 수 없어 Cranelift(`wie-core-arm-native`)를 쓸 수 없다.
- 해결: wie 포크에 `wie-core-arm-portable` 추가 — AOT의 영역 IR을 **기계어 대신 미리 해독한 스텝 배열**로 바꿔 실행한다(코드 생성 없음, unsafe 없음).
  `create_emulator`가 두 플랫폼 모두 `Options.aot = PortableExecutor`로 띄운다. 자주 나오는 명령어 꼴은 전용 스텝, 나머지는 일반 평가기.
- **명령어 예산**: 컴파일된 코드는 원래 예산을 쓰지 않아 게스트 스레드가 1만 명령어마다 선점되지 않았다(지크 kt가 등급 화면에서 멈춤 — Cranelift도 동일).
  `RunFrame.budget`을 추가해 휴대용 실행기가 게스트 명령어 하나당 정확히 1을 센다 → 스케줄링이 인터프리터와 같고,
  **WIE_VCLOCK 프레임이 인터프리터와 바이트 단위로 같다**(KTF 81종·LGT 79종 스윕의 보관 프레임 588장 전부 일치). 회귀 검증은 이 비교로 한다.
- headless `WIE_AOT=off` = 인터프리터(A/B용). 실측(실시계 40초, CPU 초): 영웅서기4 15.4→7.0(FPS 30→50), 리듬스타1 21.2→8.2(FPS 10~16→17~19),
  미니게임천국4 30.3→8.8, 제노니아2 12.7→4.7, 리듬스타2 13.0→5.2. 프레임 페이싱에 묶인 타이틀(놈3)은 차이가 거의 없다 — 거긴 호스트 쪽
  JVM 필드/메서드 이름 조회가 활성 시간의 약 20%다. 메모리는 타이틀당 +20~33MB, 준비 시간은 첫 15초 총 CPU로 보면 오히려 이득.
- **호스트 Java 브리지 비용**(wie 88062ef0 / RustJava 229f72e): 호스트 어댑터는 게스트 필드·메서드를 접근할 때마다 게스트 클래스의 멤버 표를
  **이름으로** 훑는다(호스트 캐시는 wie AGENTS.md가 금지). KTF 귀혼무사편 (2)는 `setRGBPixels(x, y, 1, 1, …)`로 픽셀을 하나씩 그려
  프레임당 약 3,480번 호출 → 실행기를 바꿔도 CPU가 줄지 않던 이유. 조회 자체를 싸게 했다(표 8개씩 읽기, 이름 슬라이스 비교,
  등록 클래스는 로딩 경로 생략, 같은 클래스 가상 호출의 재스캔 생략). 같은 작업량(WIE_VCLOCK 40초) CPU: 귀혼무사편 (2) 10.48→8.42초,
  KTF 놈3 5.87→5.06, LGT 놈3 7.88→7.10, 라이덴3 2.49→2.29. KTF 81종·LGT 79종 20초 스윕은 합계 184.7→173.6초(-6%)이고
  프레임 3,002장이 이전 빌드와 전부 바이트 동일. 이런 측정은 실시계 A/B가 아니라
  **VCLOCK 고정 작업량의 CPU 시간**으로 한다(실시계는 두 실행이 다른 장면으로 갈라져 비교가 안 된다).
- **WIPI-C 프레임버퍼 복사**(wie aa598f66): WIPI-C 그리기 호출은 매번 게스트 프레임버퍼 **전체**를 0으로 채운 Vec에 복사해 그린 뒤
  전체를 다시 썼다. 작은 이미지를 많이 그리는 타이틀(KTF 럭키당구: 부하 95~99%)은 시간의 대부분이 여기였고, 그중 70%는 복사가 아니라
  Apple 할당기가 큰 0 초기화 블록마다 부르는 `madvise`(`_xzm_malloc_large_huge` → `_xzm_segment_group_clear_chunk`)였다 — 큰 `vec![0; n]`을
  호출마다 만드는 코드는 Apple 플랫폼에서 특히 비싸다. 픽셀·사각형 채우기·이미지·영역 복사·RGB 행 그리기는 이제 **그리는 행만** 담은
  캔버스에서 실행한다(선·호·텍스트는 아직 전체 캔버스). 같은 작업량(VCLOCK 20초) CPU: 럭키당구 5.79→2.40초, LGT 창세기전3ep1 1.20→0.59,
  LGT 리듬페스티발 1.37→0.87, 겟앰프드 0.80→0.58. 160종 스윕 합계 173.4→167.3초, 프레임 3,002장 전부 바이트 동일.
- **Java 그리기 픽셀 파이프라인**(wie 2c47b0d2): MIDP·WIPI-Java·SK-VM·ezjava의 모든 Graphics 그리기는 `JavaImageBuffer`(Java `Image`의
  `imgData` 배열 어댑터)를 대상·소스로 쓰는데, 픽셀마다 `dyn get_pixel` → 블렌드 → 게스트 메모리 읽기/쓰기를 했다. 큰 이미지로 화면을
  다시 그리는 타이틀은 호스트 시간의 절반 이상이 여기였다. 두 가지를 바꿨다. ① 버퍼가 건드린 행을 게스트 배열에서 **한 번** 읽어 두고
  그린 행만 스코프 종료(Drop) 때 되쓴다 — 캐시는 Graphics 메서드 하나 안에서만 살아 호출 사이의 상태는 여전히 게스트 배열뿐이다
  (행 목록은 쓰는 만큼만 늘린다: 높이만큼 미리 할당하면 1픽셀짜리 그리기를 수천 번 하는 타이틀이 3% 느려졌다). ② 캔버스 `draw`가 소스 행을
  통째로 읽어(`Image::get_pixels`) 불투명하지 않은 픽셀이 있을 때만 대상 행과 블렌드하고 `put_pixels` 한 번으로 쓴다. XOR 모드는 픽셀 경로 유지,
  불투명 `fill_rect`도 행 단위. 같은 작업량(VCLOCK 20초, git 모드끼리) CPU: LGT 턴 5.11→1.94초, 하베스트타이쿤 2.84→1.04, 거상 4.70→2.60.
  KTF 81·LGT 79·SK-VM 30·ezjava 12종 스윕 합계 189.1→150.6초(-20%), 프레임 3,884장 전부 바이트 동일.
  ⚠️ 같은 이미지를 소스와 대상으로 동시에 여는 코드는 소스가 **그리기 전 스냅샷**을 본다(겹침 복사는 행 순서로 보존). 캔버스가 살아 있는
  동안 게스트 코드를 실행하면(Java 호출 등) 그 쓰기는 Drop 때 덮인다 — 지금은 `get_field`/clip await만 있다.
- **멤버 조회 2차**(wie d1a05c5f / RustJava c9a2d1b): 행 단위 그리기 뒤 프로파일에서 `Jvm::get_field`가 호스트 시간의 21~43%였다.
  LGT 클래스 정의는 조회마다 클래스의 **모든** 멤버를 Vec으로 만들고 이름·디스크립터를 문자열로 복사해 비교했다(멤버당 할당 2회) →
  멤버 표를 훑으며 게스트 메모리에서 제자리 비교(`wie_util::null_terminated_string_equals`)하고 일치에서 멈춘다. RustJava는 인스턴스 필드
  접근마다 `Class`를 두 번 복제·해제했다(정의·로더가 Box라 복제당 할당 2회) → 레지스트리에서 빌려 쓴다. 같은 작업량(VCLOCK 20초, git 모드끼리)
  CPU: LGT 붕어빵타이쿤3 3.69→2.69초, LGT 놈3 3.35→2.59, 턴 1.92→1.58, 귀혼무사편 (2) 4.24→3.96, 어스토니시아ep2 2.92→2.72.
  202종 스윕 합계 150.8→140.8초(-7%), 프레임 3,884장 전부 바이트 동일.
  ⚠️ KTF 이름 비교를 "조회마다 `디스크립터+이름`을 한 번 이어 붙여 한 번에 비교"로 단순화했더니 할당 때문에 3% **느려져** 되돌렸다 —
  조회 한 번의 예산은 할당 한 번보다 작다. 프로파일 표본 수로 before/after를 비교하면 빌드 전에 알 수 있다.
- **호출·필드 읽기 고정 비용 4차**(wie 895023d5 / RustJava 62171ff): 세 묶음을 순서대로 넣고 각각 가상 60초 CPU로 쟀다(프레임 전부 동일).
  ① **할당·해제**: `execute_method`가 호출마다 `"{name}{descriptor}"` 문자열을 만들어 프레임에 넣던 것을 `Arc<dyn Method>` 보관으로(스택 트레이스 때만 포맷),
  `invoke_virtual`의 "인스턴스 클래스 == 해석된 클래스" 판정을 이름 문자열 두 개 대신 `ClassDefinition::is_same`(KTF/LGT는 레코드 주소),
  메서드 실행 시 descriptor 전체 파싱 대신 반환 타입만(`method_return_type`), 배열 load/store의 원소 타입 1회 계산 → 귀혼무사편 -9.7%, 배틀몬스터 -3.5%, 붕어빵타이쿤3 -6.2%.
  ② **KTF 이름 조회**: 길이가 같은 이름을 마지막 글자로 먼저 거름 → -0.8%뿐. **비교가 아니라 항목당 게스트 읽기 횟수가 비용**이었다
  (`drawRGB` 조회 한 번이 31항목 × 읽기 2회). 표 선형 탐색은 호스트 캐시 없이는 줄일 수 없고(AGENTS.md), proto 메서드 순서 변경은 레이아웃 민감성 때문에 기각.
  ③ **읽기 묶기**: `Jvm::get_fields`가 필드 객체(`Box<dyn Field>`)를 만들고 필드마다 레코드·descriptor를 다시 읽던 것을 `ClassInstance::get_fields`로 —
  KTF/LGT 인스턴스가 필드 표를 한 번 훑으며 찾은 필드의 **값만** 읽는다(타입은 요청한 descriptor 첫 글자). 클래스가 직접 선언하지 않은 필드만 기존 단일 해석 경로.
  고정 크기 복사 경로를 32→64바이트로(36바이트 클래스 디스크립터가 memmove로 가던 것) → 귀혼 -8.7%, 배틀몬스터 -3.2%, 붕어빵 -2.8%.
- **SVC 스텁 단축 경로**(wie 69f38788): 탐침으로 세어 보니 인터프리터가 밟는 명령의 거의 100%가 SVC 스텁(호출당 6개)이었다.
  컴파일 진입점 조회가 빗나간 pc가 스텁 진입(`push {r4}; ldr r4,[pc,#8]; mov r12,r4; pop {r4}; svc`)이나 `bx lr`이면 엔진이 한 번에 적용한다.
  **예산은 스텝 실행과 똑같이 5·1을 센다**(안 세면 스레드 양보 시점이 달라져 프레임이 달라진다). 예산 5 미만·정렬 어긋남·스택 쓰기 실패는 스텝으로 폴백.
  귀혼 -3.5%, 배틀몬스터 -5.5%, 붕어빵 -4.5%; 202종 -1.4%.
- **배열 요소 타입·행 캐시**(wie 0a596d5d): 배열 read/write/raw buffer마다 클래스 이름 전체를 문자열로 읽어 파싱하던 것을 원시 타입 배열은 이름 3바이트로.
  ⚠️ 이미지 행 캐시를 "행마다 Vec" 대신 "한 덩어리 Vec에 이어 붙이기"로 바꿨더니 배틀몬스터가 **5% 느려져** 되돌렸다 — 큰 블록 재할당·복사가 행당 malloc보다 비싸다.
  행 목록(VecDeque)만 32칸 선확보하는 쪽이 -1~2%. 남은 할당(프로파일의 ~15%)은 호스트 메서드 호출 1회당 async 퓨처 박스 여러 개로 흩어져 있어 구조 변경 없이는 못 줄인다.
  누적: 귀혼 9.27→7.48s(-19.3%), 배틀몬스터 -9.3%, 붕어빵 -8.8%; 202종 가상 20초 합계 -4.9%, 느려진 타이틀 없음.
  남은 후보: KTF `JavaMethod::run`의 호스트 SVC 스텁 왕복 생략, 테라 zip 재파싱, GC, WIPI-C 선·호·텍스트 복사.
- **멤버 조회 3차 — 여러 필드를 한 번의 탐색으로**(wie aeb7dee1 / RustJava fac80d6): 캐시 없이(게스트 메모리가 유일한 출처) 조회 **횟수**를 줄였다.
  그리기 호출 하나가 Graphics 필드(img·xorMode·alpha·color·translate·clip 10개)와 Image 필드(imgData·w·h·bpl)를 각각 이름으로 찾던 것을
  `Jvm::get_fields`(→ `ClassDefinition::find_fields`) 한 번으로 묶었다: midp `Graphics::pen`·`placement`·`canvas`, `Image::pixel_array`.
  KTF/LGT는 필드 표를 한 번 훑으며 항목 이름을 한 번 읽어 요청한 이름 전부와 비교하고, 길이가 다른 이름은 **끝(NUL) 위치만 보고** 먼저 거른다
  (KTF 메서드 조회 `JavaFullName::matches`에도 같은 사전 판별 — 픽셀마다 `drawRGB`를 이름으로 찾는 타이틀에서 ~9%였다).
  LGT 인스턴스 `get_field`는 필드 레코드를 한 번만 읽고 descriptor는 첫 글자만 읽는다(이전: descriptor 문자열 할당 + `JavaType::parse` +
  레코드 3회 읽기 + 배열 판별용 클래스 이름 문자열 — 배틀몬스터에서 20%). `EmulatedMemory`의 32바이트 이하 한 페이지 내 읽기/쓰기는 고정 크기 복사.
  VCLOCK 60초 CPU(git 모드끼리, d1a05c5f 대비): 배틀몬스터 10.35→7.92초, 붕어빵타이쿤3 4.24→3.38, 귀혼무사편 (2) 10.95→9.34.
  202종 20초 스윕 합계 141.2→133.9초(-5.1%), 무거운 36종 -8.8%, 프레임 전부 바이트 동일(느려진 타이틀 없음, 최대 +0.8%).
  ⚠️ 1차(필드 묶음만)는 -9~10%에 그쳤다 — 호출 하나에 클래스 탐색이 4번 남아 있었다(canvas/placement/clip/image). 프로파일에서 **탐색 횟수**를 세고 묶을 것.
- **남은 후보**(프로파일 기준): KTF 가상 호출의 메서드 이름 조회(wipi-java `Graphics` → midp `Graphics` `invoke_virtual`), GC(일지매 17%, 리얼사커2007 9%),
  jar 리소스 읽기의 zip 재파싱은 **테라만**(~80%, 다른 타이틀 ≤2.3%), WIPI-C 선·호·글자의 프레임버퍼 전체 복사.
- ⚠️ **path 모드와 git 모드 빌드는 같은 소스라도 타이틀에 따라 CPU가 ±10% 다르다**(LGT 테라-영원의혼돈: git 3.41초, path 3.77초 — LTO 코드 배치
  차이로 게스트 할당기 self time이 달라짐). A/B는 반드시 **같은 모드로 빌드한 두 바이너리**로 한다(path 대 path, git 대 git).
- 실기기(아이폰·갤럭시)에서는 아직 재지 않았다.
- **0.3.5로 출시**(2026-11-26: Play versionCode 9 프로덕션 커밋, App Store build 10 심사 제출 — 심사 대기 중이던 0.3.4 제출을 취소하고
  같은 버전 레코드의 `versionString`을 0.3.5로 바꿔 재제출). 0.3.4 대비 202종 VCLOCK 20초 CPU 합계 266.5→140.6초, 프레임 바이트 동일.
  제출 전 확인: AVD(`store`)에서 데모 실행·키 입력, iOS 시뮬레이터(iPhone Duo)에서 라이브러리 표시와 리듬스타1 타이틀 화면 렌더링.
- **네이티브 컴파일(Cranelift, upstream `wie-core-arm-native`) 평가 — 채택하지 않음**(2026-11-27, Mac headless, 앱에는 연결하지 않았다).
  wie 포크 66d393d5에서 네이티브 실행기도 명령어 예산을 세도록 고쳐(그 전에는 휴대용 실행기 이전과 같은 선점 문제) 프레임이 휴대용과 바이트
  동일(36종 5,795프레임). CPU를 많이 쓰는 36종의 정상 상태(가상 60→160초 구간) CPU 합계는 휴대용 299.8초 → 네이티브 275.5초로 **8% 절감뿐**:
  무거운 타이틀은 시간의 80% 이상이 호스트 쪽(Java 그리기 → `get_field`/필드 이름 조회 25%, `mem_read` 20%)이고 ARM 실행은 10~20%다.
  ARM 실행이 대부분인 타이틀만 크게 준다(리듬스타1 4.2배, 미니게임천국4 2.8배, 영웅서기4 2.3배, 질주쾌감스케쳐2 2.6배).
  비용: 로드마다 컴파일 10~60 CPU초(M 계열 8코어로 2~5초 대기, 게임은 컴파일이 끝나야 시작), 메모리 최대치 중앙값 94MB → 518MB(최대 1.3GB),
  바이너리 +2.5MB, iOS는 불가. 다시 볼 조건: 호스트 쪽 비용을 줄여 ARM 실행 비중이 커진 뒤, 그리고 디스크 캐시(`NativeCache`)+컴파일 스레드 제한과 함께.
  측정용 연결(환경 변수 `WIE_AOT=native`, 가상 시계에서는 컴파일을 기다리는 래퍼)은 커밋하지 않았다.

## 게임별 화면 크기 — KTF 선언 크기(`DisplaySize`)·SK-VM 작은 단말(128×160, 176×204)

앱 프레임은 240×320 고정이고, KTF 로더는 ADF의 `DisplaySize`로 `screen().resize()`를 부른다. 이 요청을 받아 줄지를 `ScreenMode`가 정한다
(`wipi_core/src/lib.rs`): **Auto**(기본) = 내장 표 `DECLARED_SCREEN_TITLES`에 있는 pid만 선언 크기, **Declared** = 항상 선언 크기, **Frame** = 항상 240×320.
선언 크기로 돌릴 때는 KTF 플랫폼을 ez-java와 같은 `LcdPlatform`으로 감싸 프레임에 맞춘다(최근접, 비율 유지, 가운데 — 176×220 → 240×300).
wie는 건드리지 않는다(타이틀별 판단은 호스트 설정이고, 공유 런타임에는 타이틀별 분기를 두지 않는다).

- **표**(pid 19개 = 라이브러리 22종): 176*220을 선언한 KTF 116종을 두 크기로 모두 돌려 선언 크기가 나은 것만 넣었다. 깨지는 5종(테트리스2006,
  크아bnb2007, 서울타이쿤2, 대물낚시광2, 화산제일검2)과 왼쪽 위 176폭에만 그리는 14종. 나머지 90여 종은 240×320을 채우거나 가운데에 그려서
  **선언 크기를 무조건 따르면 안 된다**. 같은 pid의 큰 화면 빌드는 240*320을 선언하므로 영향 없음.
- **수동 설정**: 게임 목록 길게 누르기 메뉴에 "화면 크기: 자동 / W×H / 240×320". 선언 크기가 프레임과 다른 KTF 게임과 모든 SK-VM 게임에 보인다.
  `meta.json`에 `screenMode`(0/1/2)와 `declaredScreen`(`(w << 16) | h`, 없거나 프레임과 같으면 0)을 둔다. 옛 meta에는 `declaredScreen`이 없어
  Android는 메뉴를 처음 열 때, iOS는 라이브러리를 읽을 때 한 번 계산해 채운다.
- **브리지**: Android `nativeStart(..., screenMode: Int)`, `nativeGameScreen(gameData): Int`; iOS `wipi_start(..., uint32_t screen_mode)`,
  `wipi_game_screen(data, len)`. headless는 `WIE_SCREEN_MODE=declared|frame`(없으면 Auto — 표의 타이틀은 스윕에서도 확대된 프레임으로 나온다.
  이전 스윕 프레임과 비교할 때는 `frame`).
- **표에 추가할 때**: `WIE_SCREEN_MODE=frame`과 `declared`로 40가상초를 돌려 프레임을 눈으로 비교한다. "오른쪽 64열이 단색"이라는 지표로는
  3종(맞고삼국대전·미궁미술관살인사건·피자타이쿤)만 잡혔고 셔터-영혼의울림·폴라폴리2007은 오른쪽에 다른 그림이 비쳐 시각 판독으로 찾았다.
  첫 조사는 프레임 3장만 봐서 이 5종을 놓쳤다 — 99종 × 2프레임 컨택트 시트로 다시 훑어 추가.
- 검증(2026-11-27): 표의 22종이 Auto에서 선언 크기 프레임과 바이트 동일, 표 밖 타이틀은 종전과 동일. AVD(`store`)에서 메뉴 표시(표 안·표 밖·240*320
  선언 각 1종), 체크 표시, 모드별 실제 화면, `meta.json` 저장을 확인. iOS는 시뮬레이터 빌드까지만(컨텍스트 메뉴 안 Picker의 실제 동작은 미확인).
- **SK-VM**(2026-11-28): `.msd`에는 화면 크기 선언이 없고 SK-VM 로더는 `resize`를 부르지 않는다. 작은 단말용으로 받은 jar는 그 단말 리소스만
  담고 있어 240×320에서 깨지거나 한쪽에 작게 그린다. `create_emulator`가 `LcdPlatform`으로 감싸고 직접 `resize`한다.
  - **캔버스는 표시 영역보다 16줄 짧다**(wie f21b52bb, `wie.midp.softkeyBand`): 아래 크기는 모두 *표시 영역*이고 `Canvas.getHeight()`는 거기서 16을 뺀 값.
    90종 중 58종이 `getHeight() + 16`을 화면 높이로 쓴다. 이전(4550e5f0까지)에는 캔버스 = 표시 영역이어서 그때의 "176×178"은 지금의 176×194에 해당.
  - **표** `SKVM_SCREEN_TITLES`: id(`DD-ProgName`, 없으면 `.msd` 파일 이름) → 크기. 30개 id = 라이브러리 35종.
    **128×160** 18개(메이플스토리 3편, 디지몬RPG II, 삼국지연의, 테일즈판타지, 2006독일축구, 고래사냥2, 미니동화TING, 미니스포츠클럽 등 — 240에서는
    가운데·왼쪽 위에 작게 그리거나 배치가 깨짐), **176×204** 11개(레스토랑타이쿤2006·로맨스소드·나이트메이커·물가에돌튕기기IQ·신시티는 240에서 깨짐,
    얼라이브·카오스블레이드·다크슬레이어2·대해적시대·엑스맨·크리스탈보더는 176폭 창에만 그림), **176×178** 1개(프리스톤테일, 위쪽 178줄만 그림).
  - **176폭의 높이 204**(`SKVM_SMALL_SCREEN`, 표에 없는 패키지의 수동 선택 크기이기도 함): 176폭 jar의 전체 화면 그림이 176×202~204, 엑스맨은 194에서
    아랫줄이 잘림, 신시티는 220에서 아래 표시줄 밑이 빔, 레스토랑타이쿤2006은 `getHeight() + 16 > 212`면 없는 `/img_240/`을 찾음.
    2006독일축구는 128×144·160이 맞고 176은 틀림(`res_144` = 캔버스 높이).
  - **조사 방법**: 임시 프로브(환경 변수로 모든 SK-VM 타이틀을 한 크기로 강제)로 90종을 128×160·176×194·176×208로 스윕하고, 타이틀마다
    자동|128|176 프레임을 한 줄로 놓은 시트를 전수 판독. 후보는 4프레임으로 재확인하고 176 높이는 194/204/208/220을 나란히 비교. jar 이미지 폭
    히스토그램(128·176·240 중 어느 것이 많은가)도 참고가 되지만 판정은 프레임으로 한다.
  - 240폭 빌드는 작은 화면에서 잘리므로(스페셜포스·영웅서기·어스토니시아ep3 등) **전체 적용 금지**. 파파라치타이쿤(132폭 그림, 128에서 2px 잘림)은 미정으로 240 유지.
  - `declared_screen`은 표에 있으면 그 크기, 없으면 176×204를 돌려준다(수동 선택용). 이미 임포트한 게임의 `meta.json` `declaredScreen`은 임포트 때 값이라
    메뉴 글자가 옛 크기로 보일 수 있다(실제 크기는 코어가 정하므로 동작은 무관, 다시 임포트하면 맞게 보임).
- 미조사: LGT의 선언 크기, 176*220이 아닌 다른 크기를 선언한 KTF 타이틀. 확대는 최근접이라 176→240(×1.36)에서 픽셀 폭이 고르지 않다 —
  UI에 원본 크기 프레임을 넘겨 화면에서 한 번에 확대하면 더 고르게 나온다(후속 후보).
- 별건: 두뇌게임q(PD005196)는 화면 크기와 무관하게 `ShellComponent.setTitle(String)` 미구현으로 종료.
