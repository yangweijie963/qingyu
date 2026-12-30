package com.qingyu.app.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.qingyu.app.domain.model.UserPersona
import com.qingyu.app.ui.components.FadeInContent
import com.qingyu.app.ui.components.PrimaryWarmButton
import com.qingyu.app.ui.components.SecondaryWarmButton
import com.qingyu.app.ui.components.SoftCard
import com.qingyu.app.ui.components.TagRow
import com.qingyu.app.ui.theme.WarmCream

@Composable
fun PersonaReviewScreen(
    persona: UserPersona,
    onEdit: () -> Unit,
    onConfirm: () -> Unit
) {
    FadeInContent(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmCream)
            .statusBarsPadding()
            .padding(20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("你的同频名片", style = MaterialTheme.typography.headlineMedium)
            Text(
                "可以随时修改。确认后将据此为你精选今日推荐。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            SoftCard {
                Text(persona.nickname, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(4.dp))
                Text(
                    "${persona.age} 岁 · ${persona.gender.label} · ${persona.city.ifBlank { "城市待完善" }}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Text(persona.bio, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(12.dp))
                if (persona.tags.isNotEmpty()) TagRow(persona.tags)
                Spacer(Modifier.height(12.dp))
                MetaLine("沟通风格", persona.communicationStyle)
                Spacer(Modifier.height(6.dp))
                MetaLine("希望遇见", persona.lookingFor)
                if (persona.interests.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    MetaLine("兴趣", persona.interests.joinToString("、"))
                }
            }
            SecondaryWarmButton(text = "编辑名片", onClick = onEdit)
            PrimaryWarmButton(text = "开始今日推荐", onClick = onConfirm)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun MetaLine(label: String, value: String) {
    if (value.isBlank()) return
    Text(
        "$label：$value",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
