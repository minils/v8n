package app.v8n

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import app.v8n.ui.AppRoot
import app.v8n.ui.V8nTheme

class MainActivity : ComponentActivity() {

    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            V8nTheme {
                AppRoot(vm)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // The user may have installed a voice in the system settings meanwhile.
        vm.checkVoices()
    }

    override fun onStop() {
        super.onStop()
        // Do not keep talking when the app goes to the background.
        if (!isChangingConfigurations) vm.session.value?.player?.pause()
        if (!isChangingConfigurations) vm.speaker.stop()
    }
}
