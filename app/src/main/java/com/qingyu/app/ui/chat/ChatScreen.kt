package com.qingyu.app.ui.chat

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.qingyu.app.domain.model.ChatMessage
import com.qingyu.app.ui.components.AvatarBubble
import com.qingyu.app.ui.theme.CoralPeach
import com.qingyu.app.ui.theme.SoftBlush
import com.qingyu.app.ui.theme.SunriseApricot
import com.qingyu.app.ui.theme.WarmCream
import com.qingyu.app.ui.vm.AppViewModel
import com.qingyu.app.util.ActiveChatTracker
import com.qingyu.app.util.MediaUrls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    matchId: String,
    vm: AppViewModel,
    onBack: () -> Unit
) {
    val matchFlow = remember(matchId) { vm.observeMatch(matchId) }
    val messagesFlow = remember(matchId) { vm.observeMessages(matchId) }
    val match by matchFlow.collectAsState()
    val messages by messagesFlow.collectAsState()
    val mediaBase by vm.mediaBaseUrl.collectAsState()
    var input by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    var previewUrl by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val busy by vm.busy.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val canSend = !busy && match?.blocked != true
    val density = LocalDensity.current
    val imeBottom = WindowInsets.ime.getBottom(density)
    val hasMessages = messages.isNotEmpty()

    val pickImage = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            } ?: return@launch
            val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
            vm.sendImageMessage(matchId, bytes, mime)
        }
    }

    DisposableEffect(matchId) {
        ActiveChatTracker.openMatchId = matchId
        onDispose { ActiveChatTracker.openMatchId = null }
    }

    LaunchedEffect(matchId) {
        vm.markConversationRead(matchId)
    }

    LaunchedEffect(messages.size, imeBottom) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
        vm.markConversationRead(matchId)
    }

    Scaffold(
        containerColor = WarmCream,
        // TopAppBar owns status-bar insets; content owns IME + nav bars once.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AvatarBubble(
                            name = match?.peerNickname ?: "遇",
                            avatarUrl = MediaUrls.resolve(mediaBase, match?.peerAvatarUrl),
                            size = 36.dp
                        )
                        Column {
                            Text(match?.peerNickname ?: "聊天")
                            match?.let {
                                Text(
                                    "${it.peerAge} · ${it.peerCity}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "更多")
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = WarmCream
                    ) {
                        DropdownMenuItem(
                            text = { Text("拉黑") },
                            onClick = {
                                menuOpen = false
                                vm.block(matchId, onBack)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("举报") },
                            onClick = {
                                menuOpen = false
                                vm.report(matchId, onBack)
                            }
                        )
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
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
        ) {
            match?.let { session ->
                if (hasMessages) {
                    CompactIcebreakerBar(icebreaker = session.icebreaker)
                } else {
                    ExpandedIcebreakerCard(
                        icebreaker = session.icebreaker,
                        onSend = { vm.sendMessage(matchId, session.icebreaker) }
                    )
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = 16.dp
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    MessageBubble(
                        msg = msg,
                        mediaBase = mediaBase,
                        onPreviewImage = { previewUrl = it }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = {
                        pickImage.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = canSend
                ) {
                    Icon(
                        Icons.Outlined.Image,
                        contentDescription = "发送图片",
                        tint = if (canSend) CoralPeach else CoralPeach.copy(alpha = 0.4f)
                    )
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("说点什么…") },
                    shape = RoundedCornerShape(22.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CoralPeach,
                        cursorColor = CoralPeach
                    ),
                    maxLines = 3
                )
                androidx.compose.material3.Button(
                    onClick = {
                        val t = input
                        input = ""
                        vm.sendMessage(matchId, t)
                    },
                    enabled = input.isNotBlank() && canSend,
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Text("发送")
                }
            }
        }
    }

    previewUrl?.let { url ->
        Dialog(
            onDismissRequest = { previewUrl = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.92f))
                    .clickable { previewUrl = null },
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = url,
                    contentDescription = "图片预览",
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentScale = ContentScale.Fit
                )
            }
        }
    }
}

@Composable
private fun ExpandedIcebreakerCard(
    icebreaker: String,
    onSend: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(SunriseApricot.copy(alpha = 0.5f))
            .padding(12.dp)
    ) {
        Column {
            Text("破冰话题", style = MaterialTheme.typography.labelLarge, color = CoralPeach)
            Spacer(Modifier.height(4.dp))
            Text(icebreaker, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(CoralPeach.copy(alpha = 0.15f))
                    .clickable(onClick = onSend)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("一键发送破冰话题", style = MaterialTheme.typography.labelLarge, color = CoralPeach)
            }
        }
    }
}

@Composable
private fun CompactIcebreakerBar(icebreaker: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(SunriseApricot.copy(alpha = 0.4f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "共同话题",
            style = MaterialTheme.typography.labelMedium,
            color = CoralPeach
        )
        Text(
            icebreaker,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun MessageBubble(
    msg: ChatMessage,
    mediaBase: String,
    onPreviewImage: (String) -> Unit
) {
    val isImage = msg.messageType.equals("image", ignoreCase = true)
    val imageUrl = MediaUrls.resolve(mediaBase, msg.imageUrl ?: msg.content.takeIf { isImage })

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (msg.senderIsMe) Arrangement.End else Arrangement.Start
    ) {
        if (isImage && !imageUrl.isNullOrBlank()) {
            AsyncImage(
                model = imageUrl,
                contentDescription = "图片消息",
                modifier = Modifier
                    .widthIn(max = 220.dp)
                    .heightIn(max = 220.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onPreviewImage(imageUrl) },
                contentScale = ContentScale.Crop
            )
        } else {
            Box(
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (msg.senderIsMe) CoralPeach else SoftBlush)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    if (isImage) "[图片]" else msg.content,
                    color = if (msg.senderIsMe) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
