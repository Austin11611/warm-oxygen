package com.warmoxygen.app

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.warmoxygen.app.ui.WarmOxygenApp
import com.warmoxygen.app.ui.components.SharedImportPayload
import com.warmoxygen.app.viewmodel.OxygenViewModel
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private val incomingShareFlow = MutableStateFlow<SharedImportPayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )

        extractSharedPayload(intent)?.let { incomingShareFlow.value = it }

        val app = application as WarmOxygenApplication

        setContent {
            val vm: OxygenViewModel = viewModel(
                factory = OxygenViewModel.Factory(app.repository)
            )
            WarmOxygenApp(
                viewModel = vm,
                activity = this,
                incomingShareFlow = incomingShareFlow,
                onConsumeIncomingShare = { incomingShareFlow.value = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSharedPayload(intent)?.let { incomingShareFlow.value = it }
    }

    private fun extractSharedPayload(intent: Intent?): SharedImportPayload? {
        if (intent?.action != Intent.ACTION_SEND) return null
        val type = intent.type ?: return null
        return when {
            type.startsWith("image/") -> {
                val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                uri?.let { SharedImportPayload.SharedImage(it) }
            }
            type.startsWith("text/") -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
                if (!text.isNullOrBlank()) SharedImportPayload.SharedText(text) else null
            }
            else -> null
        }
    }
}
