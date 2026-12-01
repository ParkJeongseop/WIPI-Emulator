// 하드웨어 버튼 지정: 키보드 키·게임패드 버튼(Android 키 코드) → 휴대폰 키.
// 설정의 "버튼 지정" 화면에서 휴대폰 키를 고른 뒤 버튼을 누르면 그 버튼이 그 키가 된다 (iOS ControlsView와 같은 흐름).
// 게임패드 왼쪽 스틱은 방향키 고정이다.

package com.parkjeongseop.wipi

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

object ButtonMap {
    /** 지정할 수 있는 휴대폰 키 (화면 순서) */
    val phoneKeys = listOf(
        "UP", "DOWN", "LEFT", "RIGHT", "OK", "CLR", "SOFT_L", "SOFT_R", "CALL", "HANGUP",
        "1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#",
    )

    /** 기본 배치: 키보드는 wie_cli 배치, 게임패드는 iOS GCController 매핑과 같다 */
    val defaults: Map<Int, String> = mapOf(
        KeyEvent.KEYCODE_DPAD_UP to "UP",
        KeyEvent.KEYCODE_DPAD_DOWN to "DOWN",
        KeyEvent.KEYCODE_DPAD_LEFT to "LEFT",
        KeyEvent.KEYCODE_DPAD_RIGHT to "RIGHT",
        KeyEvent.KEYCODE_DPAD_CENTER to "OK",
        KeyEvent.KEYCODE_ENTER to "OK",
        KeyEvent.KEYCODE_SPACE to "OK",
        KeyEvent.KEYCODE_1 to "1",
        KeyEvent.KEYCODE_2 to "2",
        KeyEvent.KEYCODE_3 to "3",
        KeyEvent.KEYCODE_Q to "4",
        KeyEvent.KEYCODE_W to "5",
        KeyEvent.KEYCODE_E to "6",
        KeyEvent.KEYCODE_A to "7",
        KeyEvent.KEYCODE_S to "8",
        KeyEvent.KEYCODE_D to "9",
        KeyEvent.KEYCODE_Z to "*",
        KeyEvent.KEYCODE_X to "0",
        KeyEvent.KEYCODE_C to "#",
        KeyEvent.KEYCODE_4 to "4",
        KeyEvent.KEYCODE_5 to "5",
        KeyEvent.KEYCODE_6 to "6",
        KeyEvent.KEYCODE_7 to "7",
        KeyEvent.KEYCODE_8 to "8",
        KeyEvent.KEYCODE_9 to "9",
        KeyEvent.KEYCODE_0 to "0",
        KeyEvent.KEYCODE_STAR to "*",
        KeyEvent.KEYCODE_POUND to "#",
        KeyEvent.KEYCODE_DEL to "CLR",
        KeyEvent.KEYCODE_SHIFT_LEFT to "SOFT_L",
        KeyEvent.KEYCODE_SHIFT_RIGHT to "SOFT_R",
        KeyEvent.KEYCODE_F1 to "CALL",
        KeyEvent.KEYCODE_F2 to "HANGUP",
        KeyEvent.KEYCODE_BUTTON_A to "OK",
        KeyEvent.KEYCODE_BUTTON_B to "CLR",
        KeyEvent.KEYCODE_BUTTON_X to "*",
        KeyEvent.KEYCODE_BUTTON_Y to "#",
        KeyEvent.KEYCODE_BUTTON_L1 to "SOFT_L",
        KeyEvent.KEYCODE_BUTTON_R1 to "SOFT_R",
    )

    /** 시스템이 쓰는 키는 지정하지 않는다 (뒤로·홈·음량·전원) */
    fun assignable(keyCode: Int): Boolean = keyCode != KeyEvent.KEYCODE_UNKNOWN && keyCode !in setOf(
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_APP_SWITCH, KeyEvent.KEYCODE_POWER,
        KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE,
    )

    /** 저장 형식: "키코드=휴대폰키"를 ;로 잇는다. 저장된 값이 없으면 기본 배치 */
    fun decode(text: String?): Map<Int, String> = text?.split(';')?.mapNotNull { entry ->
        val (code, key) = entry.split('=', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
        code.toIntOrNull()?.takeIf { key in phoneKeys }?.let { it to key }
    }?.toMap() ?: defaults

    fun encode(map: Map<Int, String>): String = map.entries.joinToString(";") { "${it.key}=${it.value}" }

    /** 버튼 이름: KEYCODE_BUTTON_A → "BUTTON A", KEYCODE_Q → "Q" */
    fun buttonLabel(keyCode: Int): String = KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_").replace('_', ' ')
}

/** 버튼 지정 중이면 MainActivity.dispatchKeyEvent가 키 입력을 게임 대신 여기로 넘긴다 */
object KeyCapture {
    var listener: ((Int) -> Unit)? = null
}

@Composable
fun phoneKeyLabel(key: String): String = when (key) {
    "UP" -> "▲"
    "DOWN" -> "▼"
    "LEFT" -> "◀"
    "RIGHT" -> "▶"
    "SOFT_L" -> stringResource(R.string.phone_key_soft_left)
    "SOFT_R" -> stringResource(R.string.phone_key_soft_right)
    "CALL" -> stringResource(R.string.phone_key_call)
    "HANGUP" -> stringResource(R.string.phone_key_hangup)
    else -> key
}

@Composable
fun ControlsPage(settings: Settings, onBack: () -> Unit) {
    var capturing by remember { mutableStateOf<String?>(null) }
    val map = settings.buttonMap

    fun assigned(key: String) = map.filterValues { it == key }.keys.sorted().map(ButtonMap::buttonLabel)

    SettingsScaffold(title = stringResource(R.string.controls_title), onBack = onBack) { modifier ->
        Box(modifier = modifier.fillMaxSize()) {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                item {
                    Text(
                        stringResource(R.string.controls_footer),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                items(ButtonMap.phoneKeys) { key ->
                    val buttons = assigned(key)
                    ListItem(
                        headlineContent = { Text(phoneKeyLabel(key)) },
                        supportingContent = {
                            Text(if (buttons.isEmpty()) stringResource(R.string.controls_none) else buttons.joinToString(", "))
                        },
                        modifier = Modifier.clickable { capturing = key },
                    )
                }
                item {
                    TextButton(onClick = { settings.buttonMap = ButtonMap.defaults }, modifier = Modifier.padding(8.dp)) {
                        Text(stringResource(R.string.controls_reset))
                    }
                }
            }

            // 지정 대기: 다이얼로그 창은 키 입력을 가져가므로 화면 안 오버레이로 띄운다
            capturing?.let { key ->
                DisposableEffect(key) {
                    KeyCapture.listener = { code ->
                        settings.buttonMap = settings.buttonMap + (code to key)
                        capturing = null
                    }
                    onDispose { KeyCapture.listener = null }
                }
                Box(
                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).clickable { capturing = null },
                    contentAlignment = Alignment.Center,
                ) {
                    Card(modifier = Modifier.padding(32.dp).clickable(enabled = false) {}) {
                        Column(modifier = Modifier.padding(24.dp)) {
                            Text(
                                stringResource(R.string.controls_press, phoneKeyLabel(key)),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            val buttons = assigned(key)
                            if (buttons.isNotEmpty()) {
                                Text(
                                    stringResource(R.string.controls_current, buttons.joinToString(", ")),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                if (buttons.isNotEmpty()) {
                                    TextButton(onClick = {
                                        settings.buttonMap = settings.buttonMap.filterValues { it != key }
                                        capturing = null
                                    }) { Text(stringResource(R.string.controls_clear)) }
                                }
                                TextButton(onClick = { capturing = null }) { Text(stringResource(R.string.action_cancel)) }
                            }
                        }
                    }
                }
            }
        }
    }
}
