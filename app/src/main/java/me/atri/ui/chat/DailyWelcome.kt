package me.atri.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.atri.ui.components.AtriAvatar
import me.atri.ui.components.CircleRevealOverlay
import me.atri.ui.components.TypewriterText
import me.atri.ui.components.rememberCircleRevealState

@Composable
fun DailyWelcome(
    state: ChatViewModel.WelcomeUiState,
    avatarPath: String,
    onStartChat: () -> Unit
) {
    var startTypewriter by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val revealState = rememberCircleRevealState()
    var capturedGreeting by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.isLoading) {
        if (!state.isLoading) {
            capturedGreeting = state.greeting.ifBlank { "你好，哥哥，我一直在等你出现。" }
            delay(100)
            startTypewriter = true
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = 32.dp)
                    .padding(top = 24.dp, bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(32.dp))

                AtriAvatar(
                    avatarPath = avatarPath,
                    size = 180.dp,
                    showGlow = true,
                    placeholderText = "纱雾"
                )

                Spacer(modifier = Modifier.height(32.dp))

                if (capturedGreeting == null) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(vertical = 16.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    TypewriterText(
                        text = capturedGreeting!!,
                        enabled = startTypewriter
                    ) { displayedText ->
                        Text(
                            text = displayedText,
                            style = MaterialTheme.typography.headlineMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(56.dp))

                Box(
                    modifier = Modifier.onGloballyPositioned { coordinates ->
                        val position = coordinates.positionInRoot()
                        val size = coordinates.size
                        revealState.centerOffset = Offset(
                            position.x + size.width / 2f,
                            position.y + size.height / 2f
                        )
                    }
                ) {
                    Button(
                        onClick = {
                            scope.launch {
                                revealState.reveal { onStartChat() }
                            }
                        },
                        modifier = Modifier
                            .width(220.dp)
                            .height(52.dp),
                        shape = MaterialTheme.shapes.extraLarge,
                        enabled = capturedGreeting != null
                    ) {
                        Text("开始今天的对话")
                    }
                }

                Spacer(modifier = Modifier.weight(1f))
            }
        }

        CircleRevealOverlay(state = revealState)
    }
}
