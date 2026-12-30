package com.qingyu.app.ui.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.qingyu.app.domain.model.AppMode
import com.qingyu.app.ui.components.PrimaryWarmButton
import com.qingyu.app.ui.components.SoftCard
import com.qingyu.app.ui.theme.CoralPeach
import com.qingyu.app.ui.theme.MutedBrown
import com.qingyu.app.ui.theme.WarmCream
import com.qingyu.app.ui.vm.AppViewModel
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlineModeScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onOpenTerms: () -> Unit = {},
    onOpenPrivacy: () -> Unit = {}
) {
    val settings by vm.onlineSettings.collectAsState()
    val busy by vm.busy.collectAsState()
    var baseUrl by remember(settings.backendBaseUrl) { mutableStateOf(settings.backendBaseUrl) }
    var username by remember { mutableStateOf(settings.username) }
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var smsPhone by remember { mutableStateOf("") }
    var smsCode by remember { mutableStateOf("") }
    var smsCountdown by remember { mutableIntStateOf(0) }
    var loginTab by remember { mutableIntStateOf(0) }
    var onlineEnabled by remember(settings.mode) {
        mutableStateOf(settings.mode == AppMode.ONLINE)
    }

    LaunchedEffect(smsCountdown) {
        if (smsCountdown <= 0) return@LaunchedEffect
        delay(1000)
        smsCountdown -= 1
    }

    fun persistOnlineThen(block: () -> Unit) {
        vm.saveOnlineSettings(
            settings.copy(
                mode = AppMode.ONLINE,
                backendBaseUrl = baseUrl.trim().ifBlank { settings.backendBaseUrl }
            )
        ) { block() }
    }

    Scaffold(
        containerColor = WarmCream,
        topBar = {
            TopAppBar(
                title = { Text("联机模式") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = WarmCream)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
                .statusBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SoftCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("启用联机模式", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "关闭时使用本地演示，无需后端即可畅玩",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = onlineEnabled,
                        onCheckedChange = { enabled ->
                            onlineEnabled = enabled
                            vm.saveOnlineSettings(
                                settings.copy(
                                    mode = if (enabled) AppMode.ONLINE else AppMode.LOCAL,
                                    backendBaseUrl = baseUrl.trim().ifBlank { settings.backendBaseUrl }
                                )
                            )
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = CoralPeach)
                    )
                }
            }

            SoftCard {
                Text("后端地址", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "模拟器默认 http://10.0.2.2:8000；真机请改为电脑局域网 IP。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CoralPeach,
                        cursorColor = CoralPeach
                    )
                )
                Spacer(Modifier.height(12.dp))
                PrimaryWarmButton(
                    text = "保存地址",
                    onClick = {
                        vm.saveOnlineSettings(
                            settings.copy(
                                mode = if (onlineEnabled) AppMode.ONLINE else AppMode.LOCAL,
                                backendBaseUrl = baseUrl.trim().ifBlank { "http://10.0.2.2:8000" }
                            )
                        )
                    }
                )
            }

            SoftCard {
                Text("账号登录 / 注册", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    if (settings.isLoggedIn) "已登录：${settings.username.ifBlank { settings.userId }}"
                    else "注册或登录后即可使用真实推荐与 WebSocket 聊天",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                TabRow(
                    selectedTabIndex = loginTab,
                    containerColor = WarmCream,
                    contentColor = CoralPeach,
                    indicator = { tabPositions ->
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(tabPositions[loginTab]),
                            color = CoralPeach
                        )
                    }
                ) {
                    Tab(
                        selected = loginTab == 0,
                        onClick = { loginTab = 0 },
                        text = { Text("账号密码") },
                        selectedContentColor = CoralPeach,
                        unselectedContentColor = MutedBrown
                    )
                    Tab(
                        selected = loginTab == 1,
                        onClick = { loginTab = 1 },
                        text = { Text("验证码登录") },
                        selectedContentColor = CoralPeach,
                        unselectedContentColor = MutedBrown
                    )
                }
                Spacer(Modifier.height(12.dp))
                if (loginTab == 0) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("用户名") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = fieldColors()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("手机号（可选）") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = fieldColors()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("密码") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = fieldColors()
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryWarmButton(
                            text = "登录",
                            enabled = !busy && username.isNotBlank() && password.isNotBlank(),
                            onClick = {
                                persistOnlineThen {
                                    vm.login(username.trim(), password, phone.trim())
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        PrimaryWarmButton(
                            text = "注册",
                            enabled = !busy && username.isNotBlank() && password.isNotBlank(),
                            onClick = {
                                persistOnlineThen {
                                    vm.register(username.trim(), password, phone.trim())
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = smsPhone,
                        onValueChange = { smsPhone = it.filter { ch -> ch.isDigit() }.take(11) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("手机号") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        shape = RoundedCornerShape(16.dp),
                        colors = fieldColors()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = smsCode,
                            onValueChange = { smsCode = it.filter { ch -> ch.isDigit() }.take(8) },
                            modifier = Modifier.weight(1f),
                            label = { Text("验证码") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors()
                        )
                        PrimaryWarmButton(
                            text = if (smsCountdown > 0) "${smsCountdown}s" else "获取验证码",
                            enabled = !busy && smsPhone.length >= 11 && smsCountdown == 0,
                            onClick = {
                                persistOnlineThen {
                                    vm.sendSmsCode(smsPhone.trim()) { ok ->
                                        if (ok) smsCountdown = 60
                                    }
                                }
                            },
                            modifier = Modifier.weight(0.9f)
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    PrimaryWarmButton(
                        text = "登录",
                        enabled = !busy && smsPhone.length >= 11 && smsCode.isNotBlank(),
                        onClick = {
                            persistOnlineThen {
                                vm.loginWithSms(smsPhone.trim(), smsCode.trim())
                            }
                        }
                    )
                }
                if (settings.isLoggedIn) {
                    Spacer(Modifier.height(10.dp))
                    PrimaryWarmButton(text = "退出登录", onClick = { vm.logout() })
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "《用户协议》",
                        color = CoralPeach,
                        style = MaterialTheme.typography.bodySmall,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier.clickable(onClick = onOpenTerms)
                    )
                    Text(
                        "《隐私政策》",
                        color = CoralPeach,
                        style = MaterialTheme.typography.bodySmall,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier.clickable(onClick = onOpenPrivacy)
                    )
                }
            }

            SoftCard {
                Text("说明", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "默认仍是离线演示模式。联机模式需要本机或服务器运行 backend（见 README）。JWT 与模式仅保存在本机 DataStore。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = CoralPeach,
    cursorColor = CoralPeach
)
