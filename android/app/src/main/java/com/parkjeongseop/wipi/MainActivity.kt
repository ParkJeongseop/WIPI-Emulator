package com.parkjeongseop.wipi

import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.io.File
import kotlin.math.roundToInt

const val SCREEN_WIDTH = 240
const val SCREEN_HEIGHT = 320
const val SOUNDFONT_NAME = "GeneralUser-GS.sf2"

private enum class Screen { Library, Emulator }

class MainActivity : ComponentActivity() {
    private lateinit var library: GameLibrary
    private lateinit var settings: Settings
    private lateinit var haptics: Haptics

    /** 에뮬 화면에서만 하드웨어 키를 게임으로 전달 */
    private var emulatorActive = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WipiNative.init(this)
        library = GameLibrary(this)
        settings = Settings(this)
        haptics = Haptics(this)

        setContent {
            WipiTheme {
                WipiApp()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        WipiNative.nativeStop()
    }

    @Composable
    private fun WipiApp() {
        var screen by remember { mutableStateOf(Screen.Library) }
        var games by remember { mutableStateOf(library.list()) }
        var errorMessage by remember { mutableStateOf<String?>(null) }
        var showSettings by remember { mutableStateOf(false) } // iOS sheet 대응 오버레이
        // 실행 중인 게임의 치트 상태 (게임 한 판 동안 유지) + 치트 화면 오버레이
        var cheats by remember { mutableStateOf<CheatState?>(null) }
        var showCheats by remember { mutableStateOf(false) }

        fun closeGame() {
            WipiNative.nativeStop()
            cheats?.close()
            cheats = null
            showCheats = false
            screen = Screen.Library
        }

        emulatorActive = screen == Screen.Emulator

        Box(modifier = Modifier.fillMaxSize()) {
            when (screen) {
                Screen.Library -> LibraryScreen(
                    games = games,
                    error = errorMessage,
                    onDismissError = { errorMessage = null },
                    onPlay = { entry ->
                        entry.dataDir.mkdirs()
                        if (start(entry.gameFile.readBytes(), entry.filename, entry.dataDir, entry.screenMode)) {
                            errorMessage = null
                            cheats = CheatState(this@MainActivity, entry.id)
                            screen = Screen.Emulator
                        } else {
                            // 동기 실패는 형식 문제가 아니라 시작 자체 실패 (형식 오류는 로드 후 kind로 안내됨)
                            errorMessage = pendingError() ?: getString(R.string.error_start_failed)
                        }
                    },
                    onImport = { uri ->
                        val entry = library.importGame(uri)
                        games = library.list()
                        entry != null
                    },
                    onDelete = { entry ->
                        library.delete(entry)
                        CheatState.forget(this@MainActivity, entry.id)
                        games = library.list()
                    },
                    declaredScreen = { entry -> library.declaredScreen(entry) },
                    onScreenMode = { entry, mode ->
                        library.setScreenMode(entry, mode)
                        games = library.list()
                    },
                    onSettings = { showSettings = true },
                )

                Screen.Emulator -> EmulatorScreen(
                    onError = { message ->
                        errorMessage = message
                        closeGame()
                    },
                    onExit = { closeGame() },
                    onSettings = { showSettings = true },
                    onCheats = { showCheats = true },
                )
            }

            // 설정은 오버레이(iOS sheet 대응) — 에뮬 화면이 뒤에 살아있고 폴링도 계속된다
            if (showSettings) {
                SettingsFlow(
                    settings = settings,
                    onVolumeChanged = {
                        val (pcm, midi) = settings.effectiveVolumes()
                        WipiNative.nativeSetVolume(pcm, midi)
                    },
                    onSpeedChanged = { WipiNative.nativeSetSpeed(settings.gameSpeed) },
                    onClose = { showSettings = false },
                )
            }

            // 치트도 오버레이 — 일시정지 메뉴에서 열고, 닫으면 일시정지 메뉴로 돌아간다
            if (showCheats) {
                cheats?.let { CheatScreen(state = it, onClose = { showCheats = false }) }
            }
        }
    }

    /** 보류 중 오류를 사용자 안내 문구 + 진단 원문으로 변환 (없으면 null). iOS WipiCore.describeError와 동일 카피. */
    private fun pendingError(): String? {
        val kind = IntArray(1)
        val detail = WipiNative.nativeGetError(kind) ?: return null
        return when (kind[0]) {
            0 -> getString(R.string.error_load_failed, detail)
            else -> getString(R.string.error_runtime, detail)
        }
    }

    /** 게임 로드 및 에뮬레이터 시작 + 사운드·속도 설정 적용 */
    private fun start(bytes: ByteArray, filename: String, dataDir: File, screenMode: Int): Boolean {
        heldSources.clear()
        keyHolds.clear()
        val ok = WipiNative.nativeStart(bytes, filename, dataDir.absolutePath, soundfontPath(), screenMode)
        if (ok) {
            val (pcm, midi) = settings.effectiveVolumes()
            WipiNative.nativeSetVolume(pcm, midi)
            WipiNative.nativeSetSpeed(settings.gameSpeed)
        }
        return ok
    }

    /** assets의 사운드폰트를 filesDir로 복사하고 경로 반환 (실패 시 빈 문자열 → MIDI 무음) */
    private fun soundfontPath(): String = try {
        val file = File(filesDir, SOUNDFONT_NAME)
        if (!file.exists()) {
            assets.open(SOUNDFONT_NAME).use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
        }
        file.absolutePath
    } catch (e: Exception) {
        ""
    }

    // ── 하드웨어 입력: 키보드·게임패드 버튼은 설정의 버튼 지정(ButtonMap), 왼쪽 스틱은 방향키 ──

    /** 눌린 하드웨어 입력 → 그것이 누른 휴대폰 키. 놓을 때는 누를 때의 키를 놓는다 (그사이 지정이 바뀌어도) */
    private val heldSources = mutableMapOf<Any, String>()

    /** 휴대폰 키마다 누르고 있는 입력 수 — 두 입력이 같은 키를 누르면 둘 다 놓을 때 키를 뗀다 */
    private val keyHolds = mutableMapOf<String, Int>()

    private fun pressSource(source: Any, key: String) {
        if (source in heldSources) return
        heldSources[source] = key
        val count = keyHolds[key] ?: 0
        keyHolds[key] = count + 1
        if (count == 0) WipiNative.nativeKeyDown(key) // 키 반복은 Rust 쪽에서 처리
    }

    private fun releaseSource(source: Any): Boolean {
        val key = heldSources.remove(source) ?: return false
        val count = keyHolds[key] ?: 1
        if (count <= 1) {
            keyHolds.remove(key)
            WipiNative.nativeKeyUp(key)
        } else {
            keyHolds[key] = count - 1
        }
        return true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val capture = KeyCapture.listener
        if (capture != null && ButtonMap.assignable(event.keyCode)) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) capture(event.keyCode)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!emulatorActive) return super.onKeyDown(keyCode, event)
        val key = settings.buttonMap[keyCode] ?: return super.onKeyDown(keyCode, event)
        pressSource(keyCode, key)
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (releaseSource(keyCode)) return true
        if (emulatorActive && keyCode in settings.buttonMap) return true
        return super.onKeyUp(keyCode, event)
    }

    /** 게임패드 왼쪽 스틱 → 방향키 (iOS GCController leftThumbstick 매핑과 동일, 임계값 0.5) */
    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (!emulatorActive || event.source and InputDevice.SOURCE_JOYSTICK == 0) {
            return super.onGenericMotionEvent(event)
        }

        val x = event.getAxisValue(MotionEvent.AXIS_X)
        val y = event.getAxisValue(MotionEvent.AXIS_Y)

        fun update(key: String, active: Boolean) {
            if (active) pressSource("stick:$key", key) else releaseSource("stick:$key")
        }
        update("LEFT", x < -0.5f)
        update("RIGHT", x > 0.5f)
        update("UP", y < -0.5f)
        update("DOWN", y > 0.5f)
        return true
    }

    // ── 에뮬레이터 화면 (iOS EmulatorScreenView가 명세) ──

    @Composable
    private fun EmulatorScreen(onError: (String) -> Unit, onExit: () -> Unit, onSettings: () -> Unit, onCheats: () -> Unit) {
        val bitmap = remember { Bitmap.createBitmap(SCREEN_WIDTH, SCREEN_HEIGHT, Bitmap.Config.ARGB_8888) }
        val pixels = remember { IntArray(SCREEN_WIDTH * SCREEN_HEIGHT) }
        val vibrateOut = remember { LongArray(2) }
        var frame by remember { mutableStateOf<ImageBitmap?>(null) }
        var paused by remember { mutableStateOf(false) }
        // 성능 표시: 화면에 새로 나간 프레임을 세어 1초마다 FPS로 표시 (설정이 꺼져 있으면 null)
        var performanceText by remember { mutableStateOf<String?>(null) }
        // 게임이 요청한 문자 입력 (입력 창에 처음 채울 문자열). 답할 때까지 다음 요청을 가져오지 않는다
        var textRequest by remember { mutableStateOf<String?>(null) }

        // 시스템 뒤로가기: 실수 종료 방지를 위해 먼저 일시정지 메뉴, 일시정지 중 다시 누르면 종료 (에뮬 표준 패턴)
        BackHandler {
            if (paused) {
                onExit()
            } else {
                paused = true
                WipiNative.nativeSetPaused(true)
            }
        }

        // 게임 중 화면 자동꺼짐 방지
        DisposableEffect(Unit) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }

        // 포커스를 잃으면(ON_PAUSE — iOS .inactive 대응) 일시정지.
        // 복귀해도 자동 재개하지 않고 오버레이 유지 (탭해야 재개)
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_PAUSE && !paused) {
                    paused = true
                    WipiNative.nativeSetPaused(true)
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        LaunchedEffect(Unit) {
            var sampledAt = System.nanoTime()
            var presentedFrames = 0
            while (isActive) {
                if (WipiNative.nativeGetFrame(pixels)) {
                    bitmap.setPixels(pixels, 0, SCREEN_WIDTH, 0, 0, SCREEN_WIDTH, SCREEN_HEIGHT)
                    frame = bitmap.asImageBitmap().also { it.prepareToDraw() }
                    presentedFrames++
                }
                if (settings.showPerformance) {
                    val now = System.nanoTime()
                    if (now - sampledAt >= 1_000_000_000L) {
                        val fps = presentedFrames * 1_000_000_000.0 / (now - sampledAt)
                        performanceText = "${fps.roundToInt()} FPS  CPU ${WipiNative.nativeCpuLoad()}%"
                        sampledAt = now
                        presentedFrames = 0
                    }
                } else if (performanceText != null) {
                    performanceText = null
                }
                // enabled가 아니어도 요청은 소비해야 큐가 쌓이지 않는다
                if (WipiNative.nativePollVibrate(vibrateOut) && settings.vibrationEnabled) {
                    haptics.play(vibrateOut[0], vibrateOut[1].toInt(), settings.vibrationScale)
                }
                if (textRequest == null) {
                    WipiNative.nativePollTextInput()?.let { textRequest = it }
                }
                if (WipiNative.nativePollExit()) {
                    onExit()
                    break
                }
                pendingError()?.let {
                    onError(it)
                    return@LaunchedEffect
                }
                delay(16)
            }
        }

        // targetSdk 35+는 edge-to-edge가 강제라, 시스템 바 영역을 비워 두지 않으면 게임 화면 윗줄이
        // 상태바 밑으로, 키패드 아랫줄이 제스처 바 밑으로 들어간다.
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF202020)).systemBarsPadding()) {
            val density = LocalDensity.current
            // 게임 화면 — 게임 픽셀 하나를 pixel(px) 크기로, 영역 가운데에 (ScreenScale.pixelSize)
            val screen: @Composable (Modifier, Float) -> Unit = { modifier, pixel ->
                Box(modifier = modifier, contentAlignment = Alignment.Center) {
                    frame?.let {
                        Image(
                            bitmap = it,
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            filterQuality = FilterQuality.None,
                            modifier = with(density) { Modifier.size((SCREEN_WIDTH * pixel).toDp(), (SCREEN_HEIGHT * pixel).toDp()) },
                        )
                    } ?: Text(stringResource(R.string.emulator_loading), color = Color.White)
                }
            }

            // 기기 방향이 아니라 쓸 수 있는 영역의 비율로 배치를 고른다 — 휴대폰 가로·태블릿·화면 분할이 한 경로
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                // 짧은 변이 600dp 이상이면 태블릿으로 보고 자동이 선명하게를 고른다. 휴대폰은 배율이 작아(가로 약 3배)
                // 정수로 내리면 화면이 크게 줄어서 꽉 채운다
                val large = minOf(maxWidth, maxHeight) >= 600.dp
                // 가로 배치의 게임 화면: 높이에 맞춰 설정한 크기로
                val sidePixel = settings.screenScale.pixelSize(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), large)
                val screenWidth = with(density) { (SCREEN_WIDTH * sidePixel).toDp() }
                val sideWidth = (maxWidth - screenWidth) / 2
                if (sideWidth >= MIN_SIDE_PANEL_WIDTH) {
                    // 가로: 게임 화면을 가운데 최대 높이로, 방향키와 숫자키를 양옆에
                    Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        SideKeypad(
                            layout = settings.keypadLayout,
                            size = settings.keypadSize,
                            hapticsEnabled = settings.keypadHaptics,
                            left = true,
                            // 위쪽은 성능 표시·일시정지·설정 아이콘 자리
                            modifier = Modifier.weight(1f).fillMaxHeight().padding(start = 8.dp, end = 8.dp, top = 48.dp, bottom = 8.dp),
                        )
                        screen(Modifier.width(screenWidth).fillMaxHeight(), sidePixel)
                        SideKeypad(
                            layout = settings.keypadLayout,
                            size = settings.keypadSize,
                            hapticsEnabled = settings.keypadHaptics,
                            left = false,
                            modifier = Modifier.weight(1f).fillMaxHeight().padding(start = 8.dp, end = 8.dp, top = 48.dp, bottom = 8.dp),
                        )
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
                            val pixel = settings.screenScale.pixelSize(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), large)
                            screen(Modifier.fillMaxSize(), pixel)
                        }
                        // 넓은 세로 화면(태블릿)에서는 키패드가 끝까지 늘어나지 않게 폭을 제한한다
                        Keypad(
                            layout = settings.keypadLayout,
                            size = settings.keypadSize,
                            hapticsEnabled = settings.keypadHaptics,
                            modifier = Modifier.widthIn(max = MAX_KEYPAD_WIDTH).fillMaxWidth().padding(8.dp),
                        )
                    }
                }
            }

            // 좌상단: 성능 표시 (설정에서 켠 경우)
            performanceText?.let {
                Text(
                    it,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }

            // 우상단: 일시정지 + 설정 (iOS와 동일 구성)
            Row(modifier = Modifier.align(Alignment.TopEnd)) {
                IconButton(onClick = {
                    if (!paused) {
                        paused = true
                        WipiNative.nativeSetPaused(true)
                    }
                }) {
                    Icon(Icons.Filled.Pause, stringResource(R.string.emulator_paused), tint = Color.White.copy(alpha = 0.6f))
                }
                IconButton(onClick = onSettings) {
                    Icon(Icons.Filled.Settings, stringResource(R.string.action_settings), tint = Color.White.copy(alpha = 0.6f))
                }
            }

            textRequest?.let { initial ->
                TextInputDialog(initial) { text ->
                    WipiNative.nativeAnswerTextInput(text)
                    textRequest = null
                }
            }

            if (paused) {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).pointerInput(Unit) {
                        detectTapGestures {
                            paused = false
                            WipiNative.nativeSetPaused(false)
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Filled.PauseCircle, null,
                            tint = Color.White,
                            modifier = Modifier.size(64.dp),
                        )
                        Text(stringResource(R.string.emulator_paused), color = Color.White, fontSize = 18.sp, modifier = Modifier.padding(top = 8.dp))
                        Text(stringResource(R.string.emulator_resume_hint), color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 24.dp)) {
                            FilledTonalButton(onClick = onCheats) {
                                Text(stringResource(R.string.cheat_title))
                            }
                            Button(onClick = onExit) {
                                Text(stringResource(R.string.emulator_exit))
                            }
                        }
                    }
                }
            }
        }
    }

    // ── 게임 라이브러리 화면 (iOS LibraryView가 명세) ──

    @OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
    @Composable
    private fun LibraryScreen(
        games: List<GameEntry>,
        error: String?,
        onDismissError: () -> Unit,
        onPlay: (GameEntry) -> Unit,
        onImport: (Uri) -> Boolean,
        onDelete: (GameEntry) -> Unit,
        declaredScreen: (GameEntry) -> Int,
        onScreenMode: (GameEntry, Int) -> Unit,
        onSettings: () -> Unit,
    ) {
        var importError by remember { mutableStateOf<String?>(null) }
        val readError = stringResource(R.string.import_read_error)
        var deleteTarget by remember { mutableStateOf<GameEntry?>(null) }
        // 길게 누른 게임의 메뉴. menuScreen은 그 게임이 선언한 화면 크기 (0이면 화면 크기 항목을 숨김)
        var menuTarget by remember { mutableStateOf<GameEntry?>(null) }
        var menuScreen by remember { mutableStateOf(0) }

        // zip/jar만 (iOS allowedContentTypes 대응). octet-stream은 파일관리자가 타입을 모르는 경우 대비
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && !onImport(uri)) importError = readError
        }

        // Material 표준: TopAppBar(좌정렬 타이틀 + 우측 액션들)
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.app_name)) },
                    actions = {
                        IconButton(onClick = {
                            picker.launch(arrayOf("application/zip", "application/java-archive", "application/octet-stream"))
                        }) { Icon(Icons.Filled.Add, stringResource(R.string.action_add_game)) }
                        IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, stringResource(R.string.action_settings)) }
                    },
                )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                if (games.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            Icons.Filled.SportsEsports, null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(48.dp),
                        )
                        Text(stringResource(R.string.library_empty_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
                        Text(
                            stringResource(R.string.library_empty_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 100.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.padding(top = 16.dp),
                    ) {
                        items(games, key = { it.id }) { game ->
                            Box {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.combinedClickable(
                                        onClick = { onPlay(game) },
                                        onLongClick = {
                                            menuScreen = declaredScreen(game)
                                            menuTarget = game
                                        },
                                    ),
                                ) {
                                    Box(
                                        modifier = Modifier.size(100.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        game.cover?.let {
                                            Image(
                                                bitmap = it.asImageBitmap(),
                                                contentDescription = null,
                                                filterQuality = FilterQuality.None, // 저해상도 아이콘을 nearest로 확대
                                                modifier = Modifier.fillMaxSize().padding(8.dp),
                                            )
                                        } ?: Icon(
                                            Icons.Filled.SportsEsports, null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(32.dp),
                                        )
                                    }
                                    Text(
                                        game.name,
                                        fontSize = 12.sp,
                                        maxLines = 2,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(top = 4.dp).height(34.dp),
                                    )
                                }

                                // 길게 누르기 메뉴 (iOS contextMenu 대응): 화면 크기 설정 + 삭제
                                DropdownMenu(expanded = menuTarget?.id == game.id, onDismissRequest = { menuTarget = null }) {
                                    if (menuScreen != 0) {
                                        val modes = listOf(
                                            SCREEN_MODE_AUTO to stringResource(R.string.screen_size_auto),
                                            SCREEN_MODE_DECLARED to
                                                stringResource(R.string.screen_size_declared, menuScreen shr 16, menuScreen and 0xffff),
                                            SCREEN_MODE_FRAME to stringResource(R.string.screen_size_frame),
                                        )
                                        for ((mode, label) in modes) {
                                            DropdownMenuItem(
                                                text = { Text(label) },
                                                leadingIcon = {
                                                    if (game.screenMode == mode) Icon(Icons.Filled.Check, null) else Spacer(Modifier.size(24.dp))
                                                },
                                                onClick = {
                                                    menuTarget = null
                                                    onScreenMode(game, mode)
                                                },
                                            )
                                        }
                                        HorizontalDivider()
                                    }
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) },
                                        onClick = {
                                            menuTarget = null
                                            deleteTarget = game
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

                // 실행 에러: 하단 배너, 탭하면 닫힘
                error?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .pointerInput(Unit) { detectTapGestures { onDismissError() } }
                            .padding(12.dp),
                    )
                }
            }
        }

        // 임포트 실패 알럿 (iOS alert 대응)
        importError?.let {
            AlertDialog(
                onDismissRequest = { importError = null },
                title = { Text(stringResource(R.string.import_failed_title)) },
                text = { Text(it) },
                confirmButton = { TextButton(onClick = { importError = null }) { Text(stringResource(R.string.action_ok)) } },
            )
        }

        // 삭제 확인 (iOS contextMenu의 확인 단계 대응 — 세이브까지 지워지므로 필수)
        deleteTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { deleteTarget = null },
                title = { Text(stringResource(R.string.delete_game_title)) },
                text = { Text(stringResource(R.string.delete_game_message, target.name)) },
                confirmButton = {
                    TextButton(onClick = {
                        onDelete(target)
                        deleteTarget = null
                    }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.action_cancel)) } },
            )
        }
    }
}

// ── 키패드 (iOS Keypad와 동일: 배치 3종 + 키 크기, 눌림 피드백 포함) ──

private typealias Key = Pair<String, String>

private val DIRECTION_ROWS = listOf(
    listOf("SOFT_L" to "◁", "UP" to "▲", "SOFT_R" to "▷"),
    listOf("LEFT" to "◀", "OK" to "OK", "RIGHT" to "▶"),
    listOf("CALL" to "📞", "DOWN" to "▼", "CLR" to "CLR"),
)

private val NUMBER_ROWS = listOf(
    listOf("1" to "1", "2" to "2", "3" to "3"),
    listOf("4" to "4", "5" to "5", "6" to "6"),
    listOf("7" to "7", "8" to "8", "9" to "9"),
    listOf("*" to "*", "0" to "0", "#" to "#"),
)

// 게임패드 배치: 기능 키 한 줄 + (방향키 | 숫자키). null은 빈 칸.
private val GAMEPAD_TOP_ROW = listOf(listOf("SOFT_L" to "◁", "CALL" to "📞", "CLR" to "CLR", "SOFT_R" to "▷"))

private val DPAD_ROWS = listOf(
    listOf(null, "UP" to "▲", null),
    listOf("LEFT" to "◀", "OK" to "OK", "RIGHT" to "▶"),
    listOf(null, "DOWN" to "▼", null),
)

private val KEY_SPACING = 4.dp

/** 가로 배치에서 게임 화면 한쪽 옆에 남아야 하는 최소 폭 — 이보다 좁으면 세로 배치(게임 화면 아래 키패드)로 그린다 */
private val MIN_SIDE_PANEL_WIDTH = 150.dp

/** 세로 배치에서 키패드의 최대 폭 — 태블릿에서 키가 옆으로 길게 늘어나지 않게 */
private val MAX_KEYPAD_WIDTH = 480.dp

// 가로 배치의 양옆 패널: 기능 키 두 개 + 방향키 / 숫자키
private val SIDE_DPAD_TOP_ROW = listOf(listOf("SOFT_L" to "◁", "CALL" to "📞"))
private val SIDE_NUMBER_TOP_ROW = listOf(listOf("CLR" to "CLR", "SOFT_R" to "▷"))

/**
 * 가로 배치의 한쪽 패널. 방향키 쪽은 기능 키 한 줄 + 방향키 3줄, 숫자 쪽은 기능 키 한 줄 + 숫자 4줄.
 * 좌우 반전 배치면 양쪽이 바뀐다. 키는 정사각형에 가깝게, 패널 폭과 높이 중 좁은 쪽에 맞춰 크기를 정한다.
 */
@Composable
fun SideKeypad(layout: KeypadLayout, size: KeypadSize, hapticsEnabled: Boolean, left: Boolean, modifier: Modifier = Modifier) {
    val dpad = left != (layout == KeypadLayout.GamepadMirrored)
    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        // 숫자 쪽 기준(5줄)으로 키 한 칸을 정해 양쪽 키 크기를 맞춘다
        val byWidth = (maxWidth - KEY_SPACING * 2) / 3
        val byHeight = (maxHeight - KEY_SPACING * 4) / 5
        val key = minOf(byWidth, byHeight, size.keyHeight.dp * 1.6f)
        val gridWidth = key * 3 + KEY_SPACING * 2
        Column(verticalArrangement = Arrangement.spacedBy(KEY_SPACING), modifier = Modifier.width(gridWidth)) {
            KeyGrid(if (dpad) SIDE_DPAD_TOP_ROW else SIDE_NUMBER_TOP_ROW, hapticsEnabled, Modifier.fillMaxWidth().height(key))
            val rows = if (dpad) DPAD_ROWS else NUMBER_ROWS
            KeyGrid(rows, hapticsEnabled, Modifier.fillMaxWidth().height(key * rows.size + KEY_SPACING * (rows.size - 1)))
        }
    }
}

@Composable
fun Keypad(layout: KeypadLayout, size: KeypadSize, hapticsEnabled: Boolean, modifier: Modifier = Modifier) {
    val keyHeight = size.keyHeight.dp
    fun rowsHeight(rows: Int) = keyHeight * rows + KEY_SPACING * (rows - 1)

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(KEY_SPACING)) {
        if (layout == KeypadLayout.Phone) {
            KeyGrid(DIRECTION_ROWS + NUMBER_ROWS, hapticsEnabled, Modifier.fillMaxWidth().height(rowsHeight(7)))
        } else {
            KeyGrid(GAMEPAD_TOP_ROW, hapticsEnabled, Modifier.fillMaxWidth().height(keyHeight))
            // 방향키 3줄을 숫자키 4줄 높이에 맞춘다 — 그만큼 방향키가 커진다
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().height(rowsHeight(4))) {
                val mirrored = layout == KeypadLayout.GamepadMirrored
                val half = Modifier.weight(1f).fillMaxHeight()
                KeyGrid(if (mirrored) NUMBER_ROWS else DPAD_ROWS, hapticsEnabled, half)
                KeyGrid(if (mirrored) DPAD_ROWS else NUMBER_ROWS, hapticsEnabled, half)
            }
        }
    }
}

/** 키를 격자로 채운다 — 줄과 칸이 주어진 크기를 똑같이 나눠 갖는다 */
@Composable
private fun KeyGrid(rows: List<List<Key?>>, hapticsEnabled: Boolean, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(KEY_SPACING)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(KEY_SPACING), modifier = Modifier.fillMaxWidth().weight(1f)) {
                row.forEach { cell ->
                    val cellModifier = Modifier.weight(1f).fillMaxHeight()
                    if (cell == null) {
                        Spacer(cellModifier)
                    } else {
                        KeyButton(key = cell.first, label = cell.second, hapticsEnabled = hapticsEnabled, modifier = cellModifier)
                    }
                }
            }
        }
    }
}

@Composable
fun KeyButton(key: String, label: String, hapticsEnabled: Boolean, modifier: Modifier = Modifier) {
    var pressed by remember { mutableStateOf(false) }
    val view = androidx.compose.ui.platform.LocalView.current

    Box(
        modifier = modifier
            .background(Color(0xFF404040).copy(alpha = if (pressed) 0.6f else 1f), RoundedCornerShape(8.dp))
            .pointerInput(key) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        // 키 다운 시 가벼운 탭 — 하드웨어 키/게임패드에는 적용하지 않음 (물리 피드백 존재)
                        if (hapticsEnabled) view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                        WipiNative.nativeKeyDown(key)
                        try {
                            awaitRelease()
                        } finally {
                            pressed = false
                            WipiNative.nativeKeyUp(key)
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontSize = 16.sp)
    }
}
