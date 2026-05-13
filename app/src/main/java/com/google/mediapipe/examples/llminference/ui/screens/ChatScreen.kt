package com.google.mediapipe.examples.llminference.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.mediapipe.examples.llminference.R
import com.google.mediapipe.examples.llminference.data.ChatMessage
import com.google.mediapipe.examples.llminference.logic.InferenceModel
import com.google.mediapipe.examples.llminference.viewmodel.ChatViewModel
import com.google.mediapipe.examples.llminference.viewmodel.UiState
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun ChatRoute(
    onClose: () -> Unit
) {
    val context = LocalContext.current.applicationContext
    // ViewModel Factory'ye context göndererek oluşturuyoruz
    val chatViewModel: ChatViewModel = viewModel(factory = ChatViewModel.getFactory(context))

    // Ekran açıldığında modeli sıfırla/hazırla
    LaunchedEffect(Unit) {
        val inferenceModel = InferenceModel.getInstance(context)
        chatViewModel.resetInferenceModel(inferenceModel)
    }

    // State'leri ViewModel'den çekiyoruz
    val uiState by chatViewModel.uiState.collectAsStateWithLifecycle()
    val isTextInputEnabled by chatViewModel.isTextInputEnabled.collectAsStateWithLifecycle()

    ChatScreen(
        context = context,
        uiState = uiState,
        textInputEnabled = isTextInputEnabled,
        remainingTokens = chatViewModel.tokensRemaining,
        resetTokenCount = {
            chatViewModel.recomputeSizeInTokens("")
        },
        onSendMessage = { message ->
            chatViewModel.sendMessage(message)
        },
        onChangedMessage = { message ->
            chatViewModel.recomputeSizeInTokens(message)
        },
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
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Bottom
    ) {
        // Üst Bar
        Row(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Model: ${InferenceModel.model.name}",
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = if (tokens >= 0) "$tokens ${stringResource(R.string.tokens_remaining)}" else "",
                style = MaterialTheme.typography.titleSmall
            )
            Row {
                IconButton(
                    onClick = {
                        InferenceModel.getInstance(context).resetSession()
                        uiState.clearMessages()
                        resetTokenCount()
                    },
                    enabled = textInputEnabled
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Clear Chat")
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
                    Icon(Icons.Default.Close, contentDescription = "Close Chat")
                }
            }
        }

        // Mesaj Listesi
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp),
            reverseLayout = true
        ) {
            items(uiState.messages) { chat ->
                ChatItem(chat)
            }
        }

        // Giriş Alanı
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextField(
                value = userMessage,
                onValueChange = {
                    userMessage = it
                    onChangedMessage(it)
                },
                modifier = Modifier.weight(1f).onFocusChanged {
                    if (it.isFocused) onChangedMessage(userMessage)
                },
                label = { Text(stringResource(R.string.chat_label)) },
                enabled = textInputEnabled,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
            )

            IconButton(
                onClick = {
                    if (userMessage.isNotBlank()) {
                        onSendMessage(userMessage)
                        userMessage = ""
                    }
                },
                enabled = textInputEnabled && (tokens > 0 || tokens == -1)
            ) {
                Icon(Icons.AutoMirrored.Default.Send, contentDescription = "Send")
            }
        }
    }
}

@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
fun ChatItem(chatMessage: ChatMessage) {
    val isUser = chatMessage.isFromUser
    val backgroundColor = if (isUser) MaterialTheme.colorScheme.tertiaryContainer
    else MaterialTheme.colorScheme.secondaryContainer
    val alignment = if (isUser) Alignment.End else Alignment.Start
    val shape = if (isUser) RoundedCornerShape(20.dp, 4.dp, 20.dp, 20.dp)
    else RoundedCornerShape(4.dp, 20.dp, 20.dp, 20.dp)

    Column(
        horizontalAlignment = alignment,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp).fillMaxWidth()
    ) {
        Text(
            text = if (isUser) "User" else "Model",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(bottom = 2.dp)
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = backgroundColor),
            shape = shape,
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                if (chatMessage.isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Text(text = chatMessage.message)

                    // Benchmark verilerini burada gösteriyoruz
                    chatMessage.benchmark?.let { bench ->
                        if (!isUser) {
                            Spacer(Modifier.height(8.dp))
                            Divider(color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.2f))
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "${bench.ttftMs}ms | 🚀 ${"%.2f".format(bench.tps)} TPS",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (bench.ramUsageDeltaMb > 0) {
                                Text(
                                    text = "RAM: +${bench.ramUsageDeltaMb}MB",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
