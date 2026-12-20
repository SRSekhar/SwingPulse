package com.example

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.security.configureAppCheck
import com.example.ui.navigation.SwingPulseApp
import com.example.ui.theme.SwingPulseTheme
import com.example.ui.viewmodel.MainViewModel

// Extends FragmentActivity so AndroidX BiometricPrompt works cleanly across API levels.
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Step 1: Configure Firebase App Check with launch intent before any UI or Firebase calls.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        val openTab = intent?.getStringExtra("open_tab")

        setContent {
            SwingPulseTheme {
                val vm: MainViewModel = viewModel()
                SwingPulseApp(
                    viewModel = vm,
                    initialTabName = openTab
                )
            }
        }
    }
}
