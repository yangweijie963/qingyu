package com.qingyu.app.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.qingyu.app.domain.model.RecommendationCard
import com.qingyu.app.ui.components.AvatarBubble
import com.qingyu.app.ui.components.PrimaryWarmButton
import com.qingyu.app.ui.components.SoftCard
import com.qingyu.app.ui.components.TagRow
import com.qingyu.app.ui.theme.CoralPeach
import com.qingyu.app.ui.theme.InkBrown
import com.qingyu.app.ui.theme.MutedBrown
import com.qingyu.app.ui.theme.SoftBlush
import com.qingyu.app.ui.theme.SunriseApricot
import com.qingyu.app.ui.theme.WarmCream
import com.qingyu.app.ui.vm.AppViewModel
import com.qingyu.app.util.MediaUrls

@Composable
fun HomeScreen(
    vm: AppViewModel,
    onOpenChat: (String) -> Unit
) {
    val recs by vm.recommendations.collectAsState()
    val loading by vm.loadingRecs.collectAsState()
    val exhausted by vm.dailyExhausted.collectAsState()
    val mutual by vm.mutualMatch.collectAsState()
    val persona by vm.persona.collectAsState()
    val online by vm.onlineSettings.collectAsState()
    val mediaBase by vm.mediaBaseUrl.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmCream)
            .statusBarsPadding()
    ) {
        LazyColumn(
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("今日推荐", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "你好，${persona.nickname.ifBlank { "朋友" }}，为你精选同频朋友",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            if (online.canUseOnline) "联机模式 · 每日一批" else "本地演示 · 每日一批",
                            style = MaterialTheme.typography.labelMedium,
                            color = CoralPeach
                        )
                    }
                    IconButton(onClick = { vm.forceNewBatch() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新一批", tint = CoralPeach)
                    }
                }
            }

            if (loading && recs.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = CoralPeach)
                    }
                }
            } else if (recs.isEmpty() || exhausted) {
                item {
                    SoftCard {
                        Text("今日推荐已看完", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "今天的同频推荐已经全部看过啦。可以手动刷新优先拉取尚未展示过的朋友，或到「我的」调整偏好后再来。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(16.dp))
                        PrimaryWarmButton("刷新一批（优先未看过）", onClick = { vm.forceNewBatch() })
                        if (!online.canUseOnline) {
                            Spacer(Modifier.height(8.dp))
                            TextButton(onClick = { vm.resetSwipesAndRefresh() }) {
                                Text("演示：清空划卡记录后重来")
                            }
                        }
                    }
                }
            } else {
                items(recs, key = { it.profile.id }) { card ->
                    RecommendationCardView(
                        card = card,
                        mediaBase = mediaBase,
                        avatarUrl = MediaUrls.resolve(mediaBase, card.profile.avatarUrl),
                        onLike = { vm.onLike(card) },
                        onSkip = { vm.onSkip(card) }
                    )
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }

        mutual?.let { session ->
            MatchDialog(
                nickname = session.peerNickname,
                onChat = {
                    val id = session.matchId
                    vm.dismissMatchDialog()
                    onOpenChat(id)
                },
                onDismiss = { vm.dismissMatchDialog() }
            )
        }
    }
}

@Composable
private fun RecommendationCardView(
    card: RecommendationCard,
    mediaBase: String,
    avatarUrl: String? = null,
    onLike: () -> Unit,
    onSkip: () -> Unit
) {
    val photoUrls = card.profile.photos.mapNotNull { MediaUrls.resolve(mediaBase, it) }
    SoftCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AvatarBubble(
                    name = card.profile.nickname,
                    avatarUrl = avatarUrl,
                    size = 56.dp
                )
                Column {
                    Text(card.profile.nickname, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${card.profile.age} 岁 · ${card.profile.city}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(SoftBlush)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    "同频 ${card.matchScore.toInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                    color = CoralPeach,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        if (photoUrls.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            PhotoPager(photoUrls)
        }
        Spacer(Modifier.height(12.dp))
        Text(card.profile.bio, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(10.dp))
        TagRow(card.profile.tags.ifEmpty { card.profile.interests })
        Spacer(Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SoftBlush)
                .padding(12.dp)
        ) {
            Column {
                Text("同频理由", style = MaterialTheme.typography.labelLarge, color = CoralPeach)
                Spacer(Modifier.height(4.dp))
                Text(card.matchReason, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SunriseApricot.copy(alpha = 0.45f))
                .padding(12.dp)
        ) {
            Column {
                Text("破冰话题", style = MaterialTheme.typography.labelLarge, color = InkBrown)
                Spacer(Modifier.height(4.dp))
                Text(card.icebreaker, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedAction(
                onClick = onSkip,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Outlined.SkipNext, contentDescription = null)
                Text("  跳过")
            }
            PrimaryWarmButton(
                text = "想认识",
                onClick = onLike,
                modifier = Modifier.weight(1.2f)
            )
        }
    }
}

@Composable
private fun PhotoPager(photoUrls: List<String>) {
    val pagerState = rememberPagerState(pageCount = { photoUrls.size })
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(RoundedCornerShape(16.dp))
        ) { page ->
            AsyncImage(
                model = photoUrls[page],
                contentDescription = "生活照 ${page + 1}",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }
        if (photoUrls.size > 1) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                photoUrls.indices.forEach { index ->
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .size(if (index == pagerState.currentPage) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (index == pagerState.currentPage) CoralPeach
                                else MutedBrown.copy(alpha = 0.35f)
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun OutlinedAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    androidx.compose.material3.OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(52.dp),
        shape = RoundedCornerShape(28.dp)
    ) {
        content()
    }
}

@Composable
private fun MatchDialog(
    nickname: String,
    onChat: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        AnimatedVisibility(visible = true, enter = fadeIn() + scaleIn(initialScale = 0.92f)) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(28.dp))
                    .background(
                        Brush.verticalGradient(listOf(CoralPeach, SunriseApricot))
                    )
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("同频相遇！", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.height(8.dp))
                Text(
                    "你和 $nickname 互相心动了",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.95f)
                )
                Spacer(Modifier.height(20.dp))
                PrimaryWarmButton(
                    text = "去聊天",
                    onClick = onChat
                )
                TextButton(onClick = onDismiss) {
                    Text("稍后再说", color = InkBrown)
                }
            }
        }
    }
}
