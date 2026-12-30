package com.qingyu.app.ui.profile

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.qingyu.app.domain.model.AppMode
import com.qingyu.app.ui.components.AvatarBubble
import com.qingyu.app.ui.components.SoftCard
import com.qingyu.app.ui.components.TagRow
import com.qingyu.app.ui.theme.CoralPeach
import com.qingyu.app.ui.theme.WarmCream
import com.qingyu.app.ui.vm.AppViewModel
import com.qingyu.app.util.MediaUrls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ProfileScreen(
    vm: AppViewModel,
    onEditPersona: () -> Unit,
    onOpenFilters: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onOpenOnline: () -> Unit,
    onRedoOnboarding: () -> Unit
) {
    val persona by vm.persona.collectAsState()
    val llm by vm.llmConfig.collectAsState()
    val online by vm.onlineSettings.collectAsState()
    val notifications by vm.notificationsEnabled.collectAsState()
    val mediaBase by vm.mediaBaseUrl.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val pickMedia = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            } ?: return@launch
            val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
            vm.updateAvatar(bytes, mime)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        vm.setNotificationsEnabled(granted)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmCream)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("我的", style = MaterialTheme.typography.headlineMedium)
        SoftCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AvatarBubble(
                    name = persona.nickname.ifBlank { "轻遇旅人" },
                    avatarUrl = MediaUrls.resolve(mediaBase, persona.avatarUrl),
                    size = 72.dp,
                    modifier = Modifier.clickable {
                        pickMedia.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(persona.nickname.ifBlank { "轻遇旅人" }, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${persona.age} 岁 · ${persona.gender.label} · ${persona.city.ifBlank { "城市待完善" }}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "点击头像更换",
                        style = MaterialTheme.typography.labelMedium,
                        color = CoralPeach
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                when {
                    online.canUseOnline -> "联机模式 · ${online.username.ifBlank { "已登录" }}"
                    online.mode == AppMode.ONLINE -> "联机模式未登录"
                    else -> "本地演示模式"
                },
                style = MaterialTheme.typography.labelLarge,
                color = CoralPeach
            )
            Spacer(Modifier.height(10.dp))
            Text(
                persona.bio.ifBlank { "完善同频名片，推荐会更准确。" },
                style = MaterialTheme.typography.bodyLarge
            )
            if (persona.tags.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                TagRow(persona.tags)
            }
        }

        SoftCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Notifications, contentDescription = null, tint = CoralPeach)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("通知提醒", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "新匹配与非当前会话的新消息",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = notifications,
                    onCheckedChange = { enabled ->
                        if (enabled && Build.VERSION.SDK_INT >= 33) {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!granted) {
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                return@Switch
                            }
                        }
                        vm.setNotificationsEnabled(enabled)
                    }
                )
            }
        }

        MenuRow(Icons.Outlined.Cloud, "联机模式 / 账号登录", onOpenOnline)
        MenuRow(Icons.Outlined.Edit, "编辑同频名片", onEditPersona)
        MenuRow(Icons.Outlined.Psychology, "重新与 AI 对话更新偏好", onRedoOnboarding)
        MenuRow(Icons.Outlined.FilterAlt, "硬性偏好筛选", onOpenFilters)
        MenuRow(
            Icons.Outlined.SmartToy,
            if (llm.isConfigured) "AI 接口已配置（引导与抽取可用）" else "可选：配置 AI 接口（本地演示可用）",
            onOpenAiSettings
        )

        SoftCard {
            Text("关于轻遇 V3", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                "头像上传、未读提醒与本地通知；联机模式对接 FastAPI。API Key 与 JWT 仅保存在本机。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun MenuRow(icon: ImageVector, title: String, onClick: () -> Unit) {
    SoftCard(modifier = Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = CoralPeach)
            Spacer(Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
