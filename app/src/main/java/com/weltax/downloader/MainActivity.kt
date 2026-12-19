package com.weltax.downloader

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.weltax.downloader.ui.WeltaxApp

class MainActivity : ComponentActivity() {
    /** 다른 앱의 "공유 > Weltax" 로 받은 텍스트. 화면이 한 번 소비하면 비운다. */
    private val sharedText = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) readShared(intent)
        setContent {
            WeltaxApp(
                sharedText = sharedText.value,
                onSharedConsumed = { sharedText.value = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readShared(intent)
    }

    private fun readShared(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            sharedText.value = intent.getStringExtra(Intent.EXTRA_TEXT)
        }
    }
}
