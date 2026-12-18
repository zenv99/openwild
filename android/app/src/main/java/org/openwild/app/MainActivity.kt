package org.openwild.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.openwild.app.ui.OpenWildRoot

class MainActivity : ComponentActivity() {
    private var unlockUri by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        unlockUri = intent?.dataString
        enableEdgeToEdge()
        setContent {
            OpenWildRoot(
                unlockUri = unlockUri,
                onUnlockUriConsumed = { unlockUri = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.dataString?.let { unlockUri = it }
    }
}
