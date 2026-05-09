package com.google.mediapipe.examples.llminference.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.mediapipe.examples.llminference.R
import com.google.mediapipe.examples.llminference.data.ChatMessage
import com.google.mediapipe.examples.llminference.logic.InferenceModel
import com.google.mediapipe.examples.llminference.viewmodel.ChatViewModel
import com.google.mediapipe.examples.llminference.viewmodel.UiState
import com.google.mediapipe.examples.llminference.ui.theme.*
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun ChatRoute(onClose: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val chatViewModel: ChatViewModel = viewModel(factory = ChatViewModel.getFactory(context))

    LaunchedEffect(Unit) {
        val inferenceModel = InferenceModel.getInstance(context)
        chatViewModel.resetInferenceModel(inferenceModel)
    }

    val uiState by chatViewModel.uiState.collectAsStateWithLifecycle()
    val isTextInputEnabled by chatViewModel.isTextInputEnabled.collectAsStateWithLifecycle()

    ChatScreen(
        context = context,
        uiState = uiState,
        textInputEnabled = isTextInputEnabled,
        remainingTokens = chatViewModel.tokensRemaining,
        resetTokenCount = { chatViewModel.recomputeSizeInTokens("") },
        onSendMessage = { message -> chatViewModel.sendMessage(message) },
        onChangedMessage = { message -> chatViewModel.recomputeSizeInTokens(message) },
        onClose = onClose
    )
}

@Composable
fun ChatScreen(
    context: Context,
    uiState: UiState,
    textInputEnabled: Boolean,
    remainingTokens: StateFlow<Int>,
    resetTokenCount: () -> Unit,
    onSendMessage: (String) -> Unit,
    onChangedMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    var userMessage by rememberSaveable { mutableStateOf("") }
    val tokens by remainingTokens.collectAsStateWithLifecycle(initialValue = -1)
    val sendEnabled = textInputEnabled && userMessage.isNotBlank() && (tokens > 0 || tokens == -1)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkNavy)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {

            // ── Header ────────────────────────────────────────────────────
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DarkSurface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "AI Assistant",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = InferenceModel.model.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TealPrimary
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (tokens >= 0) {
                            Text(
                                text = "$tokens ${stringResource(R.string.tokens_remaining)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                modifier = Modifier.padding(end = 10.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                InferenceModel.getInstance(context).resetSession()
                                uiState.clearMessages()
                                resetTokenCount()
                            },
                            enabled = textInputEnabled,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(DarkCard)
                        ) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = "Clear Chat",
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        IconButton(
                            onClick = {
                                InferenceModel.getInstance(context).close()
                                uiState.clearMessages()
                                resetTokenCount()
                                onClose()
                            },
                            enabled = textInputEnabled,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(DarkCard)
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Close Chat",
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                // Gradient accent line
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(TealDark, TealPrimary, TealLight)
                            )
                        )
                )
            }

            // ── Message list ──────────────────────────────────────────────
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                reverseLayout = true,
                contentPadding = PaddingValues(vertical = 16.dp)
            ) {
                items(uiState.messages) { chat ->
                    ChatItem(chat)
                }
            }

            // ── Input area ────────────────────────────────────────────────
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DarkSurface)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(DarkBorder)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextField(
                        value = userMessage,
                        onValueChange = {
                            userMessage = it
                            onChangedMessage(it)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(24.dp))
                            .onFocusChanged { if (it.isFocused) onChangedMessage(userMessage) },
                        placeholder = {
                            Text(stringResource(R.string.chat_label), color = TextMuted)
                        },
                        enabled = textInputEnabled,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = DarkCard,
                            unfocusedContainerColor = DarkCard,
                            disabledContainerColor = DarkCard,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent,
                            cursorColor = TealPrimary,
                        ),
                        singleLine = false,
                        maxLines = 4,
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (sendEnabled)
                                    Brush.linearGradient(listOf(TealDark, TealPrimary))
                                else
                                    Brush.linearGradient(listOf(DarkCard, DarkCard))
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        IconButton(
                            onClick = {
                                if (userMessage.isNotBlank()) {
                                    onSendMessage(userMessage)
                                    userMessage = ""
                                }
                            },
                            enabled = sendEnabled,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Icon(
                                Icons.AutoMirrored.Default.Send,
                                contentDescription = "Send",
                                tint = if (sendEnabled) Color.White else TextMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
fun ChatItem(chatMessage: ChatMessage) {
    val isUser = chatMessage.isFromUser
    val alignment = if (isUser) Alignment.End else Alignment.Start

    Column(
        horizontalAlignment = alignment,
        modifier = Modifier
            .padding(vertical = 4.dp)
            .fillMaxWidth()
    ) {
        Text(
            text = if (isUser) "You" else "AI",
            style = MaterialTheme.typography.labelSmall,
            color = if (isUser) TealPrimary else TextSecondary,
            modifier = Modifier.padding(bottom = 4.dp, start = 4.dp, end = 4.dp)
        )

        if (isUser) {
            Box(
                modifier = Modifier
                    .widthIn(max = 280.dp)
                    .clip(RoundedCornerShape(20.dp, 4.dp, 20.dp, 20.dp))
                    .background(Brush.linearGradient(listOf(TealDark, TealPrimary)))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                if (chatMessage.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                } else {
                    Text(
                        text = chatMessage.message,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .clip(RoundedCornerShape(4.dp, 20.dp, 20.dp, 20.dp))
                    .border(
                        1.dp,
                        TealPrimary.copy(alpha = 0.2f),
                        RoundedCornerShape(4.dp, 20.dp, 20.dp, 20.dp)
                    )
                    .background(DarkCard)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Column {
                    if (chatMessage.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = TealPrimary
                        )
                    } else {
                        Text(
                            text = chatMessage.message,
                            color = TextPrimary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        chatMessage.benchmark?.let { bench ->
                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider(color = DarkBorder)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "${bench.ttftMs}ms · ${"%.1f".format(bench.tps)} TPS",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = TealPrimary
                            )
                            if (bench.ramUsageDeltaMb > 0) {
                                Text(
                                    text = "RAM: +${bench.ramUsageDeltaMb}MB",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
