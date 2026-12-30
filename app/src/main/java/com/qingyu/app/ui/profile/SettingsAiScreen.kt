package com.qingyu.app.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.qingyu.app.domain.model.LlmConfig
import com.qingyu.app.ui.components.PrimaryWarmButton
import com.qingyu.app.ui.components.SecondaryWarmButton
import com.qingyu.app.ui.components.SoftCard
import com.qingyu.app.ui.theme.CoralPeach
import com.qingyu.app.ui.theme.WarmCream

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsAiScreen(
    config: LlmConfig,
    onSave: (LlmConfig) -> Unit,
    onBack: () -> Unit
) {
    var baseUrl by remember { mutableStateOf(config.baseUrl) }
    var apiKey by remember { mutableStateOf(config.apiKey) }
    var model by remember { mutableStateOf(config.model) }
    var showKey by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = WarmCream,
        topBar = {
            TopAppBar(
                title = { Text("AI 接口配置") },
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
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SoftCard {
                Text(
                    if (config.isConfigured) "当前：已启用云端 LLM" else "当前：本地演示模式（可完全离线）",
                    style = MaterialTheme.typography.titleMedium,
                    color = CoralPeach
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "未配置时，引导对话与聊天回复均使用内置本地演示引擎。配置 OpenAI 兼容接口后，聊天将优先走云端模型。API Key 仅保存在本机 DataStore，请勿提交到代码仓库。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Base URL") },
                placeholder = { Text("https://api.openai.com/v1") },
                shape = RoundedCornerShape(16.dp),
                colors = fieldColors()
            )
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("API Key") },
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    androidx.compose.material3.TextButton(onClick = { showKey = !showKey }) {
                        Text(if (showKey) "隐藏" else "显示")
                    }
                },
                shape = RoundedCornerShape(16.dp),
                colors = fieldColors()
            )
            OutlinedTextField(
                value = model,
                onValueChange = { model = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Model") },
                placeholder = { Text("gpt-4o-mini") },
                shape = RoundedCornerShape(16.dp),
                colors = fieldColors()
            )

            PrimaryWarmButton("保存配置") {
                onSave(
                    LlmConfig(
                        baseUrl = baseUrl.trim(),
                        apiKey = apiKey.trim(),
                        model = model.trim().ifBlank { "gpt-4o-mini" }
                    )
                )
            }
            SecondaryWarmButton("清除配置，回到本地演示") {
                baseUrl = ""
                apiKey = ""
                model = "gpt-4o-mini"
                onSave(LlmConfig())
            }
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = CoralPeach,
    cursorColor = CoralPeach,
    focusedLabelColor = CoralPeach
)
