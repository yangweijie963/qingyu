package com.qingyu.app.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.qingyu.app.ui.components.BrandMark
import com.qingyu.app.ui.components.PrimaryWarmButton
import com.qingyu.app.ui.theme.CoralPeach
import com.qingyu.app.ui.theme.SoftBlush
import com.qingyu.app.ui.theme.SunriseApricot
import com.qingyu.app.ui.theme.WarmCream

@Composable
fun WelcomeScreen(
    initialNickname: String,
    onContinue: (String) -> Unit
) {
    var nickname by remember { mutableStateOf(initialNickname) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(SoftBlush, WarmCream, SunriseApricot.copy(alpha = 0.35f))
                )
            )
            .statusBarsPadding()
            .padding(24.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(Modifier.height(24.dp))
            BrandMark(modifier = Modifier.align(Alignment.CenterHorizontally))
            Column {
                Text(
                    "先给你自己起个称呼",
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "无需注册，本地即可开始。稍后我们会用轻松的对话帮你生成「同频名片」。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(20.dp))
                OutlinedTextField(
                    value = nickname,
                    onValueChange = { if (it.length <= 16) nickname = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    placeholder = { Text("例如：晚风、阿柚、小鹿") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CoralPeach,
                        cursorColor = CoralPeach
                    )
                )
                Spacer(Modifier.height(20.dp))
                PrimaryWarmButton(
                    text = "开始遇见",
                    onClick = { onContinue(nickname.ifBlank { "轻遇旅人" }) }
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
