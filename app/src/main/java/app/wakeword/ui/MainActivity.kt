package app.wakeword.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.lifecycleScope
import app.wakeword.data.SettingsRepository
import app.wakeword.service.ListenerService
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val repository by lazy { SettingsRepository(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val dark = isSystemInDarkTheme()
            val context = LocalContext.current
            val colors = when {
                android.os.Build.VERSION.SDK_INT >= 31 ->
                    if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

                dark -> darkColorScheme()
                else -> lightColorScheme()
            }
            MaterialTheme(colorScheme = colors) { SettingsScreen(repository) }
        }
    }

    override fun onResume() {
        super.onResume()
        // Restarts listening if Android stopped the service or a permission was just granted.
        lifecycleScope.launch {
            if (repository.current().enabled && ListenerService.hasMicPermission(this@MainActivity)) {
                ListenerService.startFromForeground(this@MainActivity)
            }
        }
    }
}
