// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.backend.yandexmusic

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch
import nl.mattix.alpaca.core.yandexapi.YandexAuthStore
import nl.mattix.alpaca.core.yandexapi.YandexMusicApi
import nl.mattix.alpaca.core.yandexapi.YandexQuality

/**
 * Dedicated settings screen for Yandex Music, opened from Yaamp's
 * Preferences > Music sources > Яндекс Музыка without altering the Winamp skin UI.
 */
class YandexSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = YandexAuthStore.get(this)
        val api = YandexMusicApi(store)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                YandexSettingsScreen(
                    store = store,
                    api = api,
                    onClose = ::finish,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun YandexSettingsScreen(
    store: YandexAuthStore,
    api: YandexMusicApi,
    onClose: () -> Unit,
) {
    val settings by store.settings.collectAsState()
    val scope = rememberCoroutineScope()
    var showWebLogin by remember { mutableStateOf(false) }
    var manualToken by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf<String?>(null) }
    var verifying by remember { mutableStateOf(false) }

    fun saveAndVerify(token: String) {
        val clean = token.trim()
        if (clean.isBlank() || verifying) return
        showWebLogin = false
        verifying = true
        statusText = "Проверка аккаунта..."
        scope.launch {
            try {
                val acc = api.getAccountStatus(tokenOverride = clean)
                store.update {
                    it.copy(token = clean, uid = acc.uid, login = acc.login, hasPlus = acc.hasPlus)
                }
                manualToken = ""
                statusText =
                    if (acc.hasPlus) {
                        "Вход выполнен: ${acc.login} (Плюс активен)"
                    } else {
                        "Вход выполнен: ${acc.login} (без Плюса)"
                    }
            } catch (err: Exception) {
                statusText = "Ошибка проверки токена: ${err.message}"
            } finally {
                verifying = false
            }
        }
    }

    if (showWebLogin) {
        YandexOAuthWebView(
            onToken = ::saveAndVerify,
            onCancel = { showWebLogin = false },
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Яндекс Музыка") },
                actions = {
                    OutlinedButton(onClick = onClose, modifier = Modifier.padding(end = 8.dp)) {
                        Text("Готово")
                    }
                },
            )
        },
    ) { pad ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(pad)
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Аккаунт Яндекс ID", style = MaterialTheme.typography.titleMedium)
            if (settings.isSignedIn) {
                Text(
                    text =
                        buildString {
                            append("Подключён: ")
                            append(settings.login.ifBlank { "ID ${settings.uid}" })
                            append(if (settings.hasPlus) " · Яндекс Плюс" else "")
                        },
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedButton(onClick = { store.signOut(); statusText = "Выход выполнен" }) {
                    Text("Выйти из аккаунта")
                }
            } else {
                Button(
                    onClick = { showWebLogin = true },
                    enabled = !verifying,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Войти через Яндекс ID")
                }
                OutlinedTextField(
                    value = manualToken,
                    onValueChange = { manualToken = it },
                    label = { Text("Или вставить OAuth-токен вручную") },
                    singleLine = true,
                    enabled = !verifying,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = { saveAndVerify(manualToken) },
                    enabled = manualToken.isNotBlank() && !verifying,
                ) {
                    Text("Сохранить токен")
                }
            }
            statusText?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

            HorizontalDivider()
            Text("Качество звука (Wi-Fi)", style = MaterialTheme.typography.titleMedium)
            QualityRow(
                selected = settings.wifiQuality,
                onSelect = { q -> store.update { it.copy(wifiQuality = q) } },
            )

            Text("Качество звука (Мобильная сеть)", style = MaterialTheme.typography.titleMedium)
            QualityRow(
                selected = settings.mobileQuality,
                onSelect = { q -> store.update { it.copy(mobileQuality = q) } },
            )

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun QualityRow(
    selected: YandexQuality,
    onSelect: (YandexQuality) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        YandexQuality.entries.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { q ->
                    FilterChip(
                        selected = selected == q,
                        onClick = { onSelect(q) },
                        label = { Text(q.labelRu) },
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YandexOAuthWebView(
    onToken: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val oauthUrl =
        "https://oauth.yandex.ru/authorize?response_type=token&client_id=23cabbbdc6cd418abb4b39c32c41195d"
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Вход в Яндекс ID", style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = onCancel) { Text("Отмена") }
        }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                var delivered = false
                fun deliverOnce(token: String) {
                    if (delivered) return
                    delivered = true
                    onToken(token)
                }
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    webViewClient =
                        object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val url = request?.url?.toString().orEmpty()
                                val token = extractToken(url)
                                if (token != null) {
                                    deliverOnce(token)
                                    return true
                                }
                                return false
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                val token = extractToken(url.orEmpty())
                                if (token != null) deliverOnce(token)
                            }
                        }
                    loadUrl(oauthUrl)
                }
            },
            onRelease = { webView ->
                webView.stopLoading()
                webView.destroy()
            },
        )
    }
}

private fun extractToken(url: String): String? {
    val idx = url.indexOf("access_token=")
    if (idx < 0) return null
    val raw = url.substring(idx + "access_token=".length).substringBefore('&').substringBefore('#')
    return Uri.decode(raw).takeIf { it.isNotBlank() }
}
