package mx.atoledo.musica

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import mx.atoledo.musica.data.AppSettings
import mx.atoledo.musica.ui.App
import mx.atoledo.musica.ui.MusicaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        // Se cargan antes del primer cuadro para que el tema elegido no parpadee al abrir
        AppSettings.init(this)
        setContent {
            val settings by AppSettings.flow.collectAsState()
            MusicaTheme(settings.theme, settings.pureBlack) {
                // Surface da el color de texto claro por defecto a toda la app
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    App(viewModel())
                }
            }
        }
    }
}
