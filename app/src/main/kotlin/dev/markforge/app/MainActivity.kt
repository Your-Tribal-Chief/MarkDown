package dev.markforge.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.markforge.app.intent.IntentRouter
import dev.markforge.app.ui.AppShell
import dev.markforge.core.data.files.FileRepository
import dev.markforge.core.designsystem.theme.MarkForgeTheme
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

class MainActivity : ComponentActivity() {
    private val mainViewModel: MainViewModel by viewModel()
    private val files: FileRepository by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        setContent {
            val glass by mainViewModel.glass.collectAsStateWithLifecycle()
            MarkForgeTheme(config = glass) {
                AppShell(mainViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        intent ?: return
        val stream: Uri? = intent.streamUri()
        val target = intent.data ?: stream
        val meta = target?.let { runCatching { files.meta(it) }.getOrNull() }
        val action = IntentRouter.route(
            action = intent.action,
            dataUri = intent.data?.toString(),
            streamUri = stream?.toString(),
            mime = intent.type ?: meta?.mime,
            displayName = meta?.displayName,
            sharedText = intent.getStringExtra(Intent.EXTRA_TEXT),
        )
        mainViewModel.onIncoming(action)
    }

    private fun Intent.streamUri(): Uri? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(Intent.EXTRA_STREAM)
        }
}
