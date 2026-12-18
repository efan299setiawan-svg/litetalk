package id.litetalk.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LiteTalkScreen() }
    }
}

@Composable
private fun LiteTalkScreen() {
    var liteId by remember { mutableStateOf("LT-000001") }
    var message by remember { mutableStateOf("") }
    val chats = remember {
        mutableStateListOf(
            ChatPreview("LiteTalk System", "Selamat datang di LiteTalk Alpha", "09:41"),
            ChatPreview("Demo Contact", "Percakapan akan muncul di sini", "Kemarin")
        )
    }
    MaterialTheme(colorScheme = darkColorScheme()) {
        Scaffold { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(20.dp)) {
                Text("LiteTalk", style = MaterialTheme.typography.headlineLarge)
                Text("Pesan ringan. Identitas milikmu.", color = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.height(18.dp))
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("LITE ID", style = MaterialTheme.typography.labelMedium)
                        Text(liteId, style = MaterialTheme.typography.headlineMedium)
                        Text("Tampilan prototipe — akun belum terhubung ke server.")
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text("Percakapan", style = MaterialTheme.typography.titleLarge)
                LazyColumn(Modifier.weight(1f)) {
                    items(chats) { chat ->
                        ListItem(
                            headlineContent = { Text(chat.name) },
                            supportingContent = { Text(chat.lastMessage) },
                            trailingContent = { Text(chat.time) }
                        )
                        HorizontalDivider()
                    }
                }
                OutlinedTextField(
                    value = message, onValueChange = { message = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Tulis pesan") },
                    enabled = false,
                    supportingText = { Text("Pengiriman dinonaktifkan sampai Signal Protocol E2EE terintegrasi dan diuji.") }
                )
            }
        }
    }
}

private data class ChatPreview(val name: String, val lastMessage: String, val time: String)
