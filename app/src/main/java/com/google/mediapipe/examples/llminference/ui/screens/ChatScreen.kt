package com.google.mediapipe.examples.llminference.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.foundation.background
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
import com.google.mediapipe.examples.llminference.ui.theme.BrandBlue
import com.google.mediapipe.examples.llminference.ui.theme.BrandPurple
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun ChatRoute(
    onClose: () -> Unit
) {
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
        onSendMessage = { chatViewModel.sendMessage(it) },
        onChangedMessage = { chatViewModel.recomputeSizeInTokens(it) },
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // ── Top bar ───────────────────────────────────────────────────────────
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(
                        InferenceModel.model.name.replace("_", " "),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (tokens >= 0) {
                        Text(
                            "$tokens tokens remaining",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row {
                    IconButton(
                        onClick = {
                            InferenceModel.getInstance(context).resetSession()
                            uiState.clearMessages()
                            resetTokenCount()
                        },
                        enabled = textInputEnabled
                    ) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "Clear Chat",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = {
                            InferenceModel.getInstance(context).close()
                            uiState.clearMessages()
                            resetTokenCount()
                            onClose()
                        },
                        enabled = textInputEnabled
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Close Chat",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
        }

        // ── Message list ──────────────────────────────────────────────────────
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            reverseLayout = true
        ) {
            items(uiState.messages) { chat ->
                ChatItem(chat)
            }
        }

        // ── Input area ────────────────────────────────────────────────────────
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp
        ) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = userMessage,
                    onValueChange = {
                        userMessage = it
                        onChangedMessage(it)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged {
                            if (it.isFocused) onChangedMessage(userMessage)
                        },
                    placeholder = {
                        Text(
                            stringResource(R.string.chat_label),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            fontSize = 14.sp
                        )
                    },
                    enabled = textInputEnabled,
                    shape = RoundedCornerShape(22.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedBorderColor = BrandBlue.copy(alpha = 0.7f),
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                    ),
                    minLines = 1,
                    maxLines = 4
                )
                IconButton(
                    onClick = {
                        if (userMessage.isNotBlank()) {
                            onSendMessage(userMessage)
                            userMessage = ""
                        }
                    },
                    enabled = textInputEnabled && (tokens > 0 || tokens == -1) && userMessage.isNotBlank(),
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            if (textInputEnabled && userMessage.isNotBlank()) BrandBlue
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                ) {
                    Icon(
                        Icons.AutoMirrored.Default.Send,
                        contentDescription = "Send",
                        modifier = Modifier.size(20.dp),
                        tint = if (textInputEnabled && userMessage.isNotBlank())
                            Color.White
                        else
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    )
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
    val bubbleColor = if (isUser)
        BrandBlue.copy(alpha = 0.22f)
    else
        MaterialTheme.colorScheme.surfaceVariant
    val shape = if (isUser)
        RoundedCornerShape(22.dp, 6.dp, 22.dp, 22.dp)
    else
        RoundedCornerShape(6.dp, 22.dp, 22.dp, 22.dp)

    Column(
        horizontalAlignment = alignment,
        modifier = Modifier
            .padding(horizontal = 4.dp, vertical = 3.dp)
            .fillMaxWidth()
    ) {
        Text(
            text = if (isUser) "You" else "Model",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 3.dp)
        )

        Box(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .background(bubbleColor, shape)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Column {
                if (chatMessage.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = BrandBlue
                    )
                } else {
                    Text(
                        text = chatMessage.message,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                    chatMessage.benchmark?.let { bench ->
                        if (!isUser) {
                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                            )
                            Spacer(Modifier.height(5.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    "${bench.ttftMs}ms",
                                    fontSize = 10.sp,
                                    color = BrandPurple,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "${"%.1f".format(bench.tps)} TPS",
                                    fontSize = 10.sp,
                                    color = BrandBlue,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (bench.ramUsageDeltaMb > 0) {
                                    Text(
                                        "+${bench.ramUsageDeltaMb}MB",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
