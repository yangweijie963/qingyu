package com.qingyu.app.ui.profile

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
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.qingyu.app.domain.model.AppMode
import com.qingyu.app.ui.components.SoftCard
import com.qingyu.app.ui.components.TagRow
import com.qingyu.app.ui.theme.CoralPeach
import com.qingyu.app.ui.theme.WarmCream
import com.qingyu.app.ui.vm.AppViewModel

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
            Text(persona.nickname.ifBlank { "轻遇旅人" }, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                "${persona.age} 岁 · ${persona.gender.label} · ${persona.city.ifBlank { "城市待完善" }}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
            Text("关于轻遇 V2", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                "默认本地演示零门槛可用；联机模式接入 FastAPI 后端与 WebSocket 实时聊天。API Key 与 JWT 仅保存在本机。",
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
