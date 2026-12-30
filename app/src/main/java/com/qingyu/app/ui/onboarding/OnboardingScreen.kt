package com.qingyu.app.ui.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.qingyu.app.data.ai.LocalAiEngine
import com.qingyu.app.domain.model.OnboardingTurn
import com.qingyu.app.ui.components.PrimaryWarmButton
import com.qingyu.app.ui.theme.CoralPeach
import com.qingyu.app.ui.theme.InkBrown
import com.qingyu.app.ui.theme.SoftBlush
import com.qingyu.app.ui.theme.WarmCream
import com.qingyu.app.ui.vm.AppViewModel

@Composable
fun OnboardingScreen(
    nickname: String,
    vm: AppViewModel,
    onBack: (() -> Unit)? = null,
    onFinished: (List<OnboardingTurn>) -> Unit
) {
    val turns = remember { mutableStateListOf<OnboardingTurn>() }
    var input by remember { mutableStateOf("") }
    var questionIndex by remember { mutableIntStateOf(0) }
    var awaitingAssistant by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()
    val total = LocalAiEngine.onboardingTotalTurns()

    LaunchedEffect(Unit) {
        vm.requestOnboardingReply(nickname, emptyList(), 0) { reply ->
            turns.add(OnboardingTurn("assistant", reply))
            awaitingAssistant = false
        }
    }

    LaunchedEffect(turns.size) {
        if (turns.isNotEmpty()) {
            listState.animateScrollToItem(turns.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmCream)
            .statusBarsPadding()
            .imePadding()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onBack != null) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "返回",
                            tint = InkBrown
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(
                            start = if (onBack != null) 0.dp else 8.dp,
                            end = 8.dp
                        )
                ) {
                    Text("同频对话", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "轻松聊几句，帮你生成可编辑的同频名片",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { ((questionIndex).toFloat() / total).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(50)),
                color = CoralPeach,
                trackColor = SoftBlush
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(turns) { turn ->
                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn() + slideInVertically { it / 3 }
                ) {
                    ChatBubble(turn)
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(18.dp),
                placeholder = { Text("用自然语言说说就好…") },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CoralPeach,
                    cursorColor = CoralPeach
                ),
                enabled = !awaitingAssistant
            )
            Spacer(Modifier.height(12.dp))
            PrimaryWarmButton(
                text = if (questionIndex >= total - 1) "生成同频名片" else "发送",
                enabled = input.isNotBlank() && !awaitingAssistant,
                onClick = {
                    val answer = input.trim()
                    turns.add(OnboardingTurn("user", answer))
                    input = ""
                    val nextIndex = questionIndex + 1
                    if (nextIndex >= total) {
                        onFinished(turns.toList())
                    } else {
                        awaitingAssistant = true
                        questionIndex = nextIndex
                        vm.requestOnboardingReply(nickname, turns.toList(), nextIndex) { reply ->
                            turns.add(OnboardingTurn("assistant", reply))
                            awaitingAssistant = false
                        }
                    }
                }
            )
            if (questionIndex >= 2) {
                TextButton(
                    onClick = { onFinished(turns.toList()) },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("聊得差不多了，直接生成")
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(turn: OnboardingTurn) {
    val mine = turn.role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(if (mine) CoralPeach else SoftBlush)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Text(
                turn.content,
                color = if (mine) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
}
