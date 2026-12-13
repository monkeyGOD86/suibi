package com.zhaizonghe.suibi

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zhaizonghe.suibi.ui.SuibiApp
import com.zhaizonghe.suibi.ui.SuibiViewModel
import com.zhaizonghe.suibi.ui.theme.SuibiTheme

class MainActivity : ComponentActivity() {
    private val model by viewModels<SuibiViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            val view = LocalView.current
            SuibiTheme(state.settings) { dark ->
                SideEffect {
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                }
                SuibiApp(model, state)
            }
        }
    }

    override fun onStop() {
        model.editor.flush()
        super.onStop()
    }
}
