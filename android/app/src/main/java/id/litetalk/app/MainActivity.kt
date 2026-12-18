package id.litetalk.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LiteTalkApp() }
    }
}

private suspend fun request(
    method: String,
    path: String,
    body: JSONObject? = null,
    token: String? = null
): JSONObject = withContext(Dispatchers.IO) {
    val url = URL(BuildConfig.BASE_URL.trimEnd('/') + path)
    val connection = url.openConnection() as HttpURLConnection
    try {
        connection.requestMethod = method
        connection.connectTimeout = 15000
        connection.readTimeout = 15000
        connection.setRequestProperty("Accept", "application/json")
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
        }
        if (!token.isNullOrBlank()) {
            connection.setRequestProperty("Authorization", "Bearer $token")
        }
        if (body != null) {
            connection.outputStream.use {
                it.write(body.toString().toByteArray(Charsets.UTF_8))
            }
        }
        val code = connection.responseCode
        val stream = if (code in 200..299)
            connection.inputStream else connection.errorStream
        val raw = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
        val json = try { JSONObject(raw) } catch (_: Exception) {
            JSONObject().put("message", raw)
        }
        if (code !in 200..299) {
            throw Exception(json.optString("message", "HTTP $code"))
        }
        json
    } finally {
        connection.disconnect()
    }
}

private fun findValue(json: JSONObject, vararg keys: String): String? {
    for (key in keys) {
        val value = json.optString(key, "")
        if (value.isNotBlank() && value != "null") return value
    }
    for (key in listOf("user", "data", "account")) {
        val nested = json.optJSONObject(key) ?: continue
        findValue(nested, *keys)?.let { return it }
    }
    return null
}

@Composable
private fun LiteTalkApp() {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences("litetalk_session", 0)
    }
    val scope = rememberCoroutineScope()

    var token by remember { mutableStateOf(prefs.getString("token", "") ?: "") }
    var liteId by remember { mutableStateOf(prefs.getString("liteId", "") ?: "") }
    var username by remember { mutableStateOf(prefs.getString("username", "") ?: "") }
    var inputId by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var searchId by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var registerMode by remember { mutableStateOf(false) }
    var online by remember { mutableStateOf(false) }

    fun authenticate(register: Boolean) {
        if (loading) return
        loading = true
        message = ""
        scope.launch {
            try {
                val payload = JSONObject()
                if (register) {
                    payload.put("username", inputId.trim())
                } else {
                    payload.put("liteId", inputId.trim())
                }
                payload.put("password", password)

                val response = request(
                    "POST",
                    if (register) "/api/auth/register" else "/api/auth/login",
                    payload
                )

                val newToken = findValue(response, "token", "accessToken")
                    ?: throw Exception("Token tidak ditemukan dalam respons server.")

                token = newToken
                val newLiteId = findValue(response, "liteId", "lite_id")
                val newUsername = findValue(response, "username")

                if (newLiteId != null) liteId = newLiteId
                if (newUsername != null) username = newUsername

                if (liteId.isBlank() || username.isBlank()) {
                    val profile = request("GET", "/api/me", token = token)
                    liteId = findValue(profile, "liteId", "lite_id") ?: liteId
                    username = findValue(profile, "username") ?: username
                }

                prefs.edit()
                    .putString("token", token)
                    .putString("liteId", liteId)
                    .putString("username", username)
                    .apply()

                online = true
                password = ""
                message = if (register) "Akun berhasil dibuat." else "Login berhasil."
            } catch (e: Exception) {
                message = e.message ?: "Koneksi gagal."
            } finally {
                loading = false
            }
        }
    }

    fun logout() {
        token = ""
        liteId = ""
        username = ""
        online = false
        result = ""
        prefs.edit().clear().apply()
    }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Scaffold { padding ->
            Column(
                Modifier.fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("LiteTalk", style = MaterialTheme.typography.headlineLarge)
                Text(
                    "Pesan ringan. Identitas milikmu.",
                    color = MaterialTheme.colorScheme.secondary
                )

                if (token.isBlank()) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                if (registerMode) "Buat akun LiteTalk"
                                else "Masuk ke LiteTalk",
                                style = MaterialTheme.typography.titleLarge
                            )

                            OutlinedTextField(
                                value = inputId,
                                onValueChange = { inputId = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = {
                                    Text(if (registerMode) "Username" else "Lite ID")
                                },
                                singleLine = true
                            )

                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Password") },
                                singleLine = true,
                                visualTransformation =
                                    androidx.compose.ui.text.input.PasswordVisualTransformation()
                            )

                            Button(
                                onClick = { authenticate(registerMode) },
                                enabled = !loading &&
                                    inputId.isNotBlank() &&
                                    password.length >= 10,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (loading) "Memproses..." else
                                    if (registerMode) "Daftar" else "Login")
                            }

                            TextButton(
                                onClick = {
                                    registerMode = !registerMode
                                    message = ""
                                }
                            ) {
                                Text(
                                    if (registerMode)
                                        "Sudah punya akun? Login"
                                    else "Belum punya akun? Daftar"
                                )
                            }
                        }
                    }
                } else {
                    Card(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("AKUN KAMU", style = MaterialTheme.typography.labelMedium)
                            Text(liteId, style = MaterialTheme.typography.headlineMedium)
                            Text("@$username")
                            Text(
                                if (online) "Terhubung ke sesi LiteTalk"
                                else "Sesi tersimpan",
                                color = MaterialTheme.colorScheme.secondary
                            )
                            OutlinedButton(onClick = { logout() }) {
                                Text("Logout")
                            }
                        }
                    }

                    Text("Cari pengguna", style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(
                        value = searchId,
                        onValueChange = { searchId = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Masukkan Lite ID") },
                        singleLine = true
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                loading = true
                                try {
                                    val id = searchId.trim().uppercase()
                                    val found = request(
                                        "GET",
                                        "/api/users/$id",
                                        token = token
                                    )
                                    result = buildString {
                                        appendLine("Pengguna ditemukan")
                                        appendLine(findValue(found, "liteId", "lite_id") ?: id)
                                        appendLine(findValue(found, "username") ?: "Pengguna LiteTalk")
                                    }
                                } catch (e: Exception) {
                                    result = e.message ?: "Pencarian gagal."
                                } finally {
                                    loading = false
                                }
                            }
                        },
                        enabled = !loading && searchId.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (loading) "Memuat..." else "Cari")
                    }

                    if (result.isNotBlank()) {
                        Card(Modifier.fillMaxWidth()) {
                            Text(result, Modifier.padding(16.dp))
                        }
                    }

                    HorizontalDivider()
                    Text("Pesan", style = MaterialTheme.typography.titleLarge)
                    Text("Belum ada percakapan.")
                    OutlinedTextField(
                        value = message,
                        onValueChange = { message = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Pesan") },
                        enabled = false,
                        supportingText = {
                            Text("Pengiriman menunggu integrasi dan pengujian E2EE.")
                        }
                    )
                }

                if (message.isNotBlank() && token.isBlank()) {
                    Text(message, color = MaterialTheme.colorScheme.secondary)
                } else if (token.isNotBlank() && message.isNotBlank()) {
                    Text(message, color = MaterialTheme.colorScheme.secondary)
                }

                Text(
                    "LiteTalk Alpha • E2EE belum aktif",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}
