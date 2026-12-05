package nl.agroqirax.top2000

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import nl.agroqirax.top2000.data.prefs.AppSettings
import nl.agroqirax.top2000.ui.nav.AppNav
import nl.agroqirax.top2000.ui.theme.Top2000Theme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val settingsFlow = container.settings.settings
        setContent {
            // DataStore answers within milliseconds; wait for it so the colours don't flash.
            val settings: AppSettings? by settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            settings?.let { s ->
                Top2000Theme(s) { AppNav() }
            }
        }
    }
}
