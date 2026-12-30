package com.qingyu.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.qingyu.app.domain.model.MatchSession
import com.qingyu.app.ui.components.AvatarBubble
import com.qingyu.app.ui.components.SoftCard
import com.qingyu.app.ui.theme.CoralPeach
import com.qingyu.app.ui.theme.WarmCream
import com.qingyu.app.ui.vm.AppViewModel
import com.qingyu.app.util.MediaUrls
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MessagesScreen(
    vm: AppViewModel,
    onOpenChat: (String) -> Unit
) {
    val matches by vm.matches.collectAsState()
    val mediaBase by vm.mediaBaseUrl.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmCream)
            .statusBarsPadding()
            .padding(top = 20.dp)
    ) {
        Text(
            "聊天",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        Text(
            "仅展示互相「想认识」的同频好友",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )
        Spacer(Modifier.height(8.dp))

        if (matches.isEmpty()) {
            SoftCard(modifier = Modifier.padding(20.dp)) {
                Text("还没有互相心动的朋友", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "去「今日推荐」遇见同频的人吧。互相关注后会在这里出现。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(matches, key = { it.matchId }) { match ->
                    MatchRow(
                        match = match,
                        avatarUrl = MediaUrls.resolve(mediaBase, match.peerAvatarUrl),
                        onClick = { onOpenChat(match.matchId) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MatchRow(match: MatchSession, avatarUrl: String?, onClick: () -> Unit) {
    SoftCard(modifier = Modifier.clickable(onClick = onClick)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box {
                AvatarBubble(match.peerNickname, avatarUrl = avatarUrl)
                if (match.unreadCount > 0) {
                    UnreadBadge(
                        count = match.unreadCount,
                        modifier = Modifier.align(Alignment.TopEnd)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    match.peerNickname,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = if (match.unreadCount > 0) FontWeight.SemiBold else FontWeight.Medium
                    )
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    match.lastMessagePreview.ifBlank { match.icebreaker },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                val ts = maxOf(match.lastMessageAt, match.createdAt)
                if (ts > 0) {
                    Text(
                        formatTime(ts),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (match.unreadCount > 0) {
                    Spacer(Modifier.height(6.dp))
                    UnreadBadge(count = match.unreadCount)
                }
            }
        }
    }
}

@Composable
fun UnreadBadge(count: Int, modifier: Modifier = Modifier) {
    val label = if (count > 99) "99+" else count.toString()
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(CoralPeach)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold
        )
    }
}

private fun formatTime(ts: Long): String =
    SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(ts))
