package wakelamp

import com.rickclephas.kmp.nativecoroutines.NativeCoroutinesState
import com.rickclephas.kmp.observableviewmodel.MutableStateFlow
import com.rickclephas.kmp.observableviewmodel.ViewModel
import com.rickclephas.kmp.observableviewmodel.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import wakelamp.bridge.ClientInfo
import wakelamp.bridge.FileBridgeDiscovery
import wakelamp.bridge.HttpWakeLampBridge
import wakelamp.bridge.appVersion
import wakelamp.bridge.createDesktopHttpClient
import wakelamp.bridge.currentProcessId
import wakelamp.bridge.newClientId
import wakelamp.bridge.platformName
import wakelamp.settings.createWakeLampPreferences
import wakelamp.state.WakeLampController
import wakelamp.state.WakeLampUiState

/**
 * SwiftUI-facing view model. The controller is exposed through the
 * KMP-ObservableViewModel-aware MutableStateFlow so changes propagate to SwiftUI
 * and to Compose.
 */
class WakeLampViewModel : ViewModel() {
    private val controller = WakeLampController(
        scope = viewModelScope.coroutineScope,
        discovery = FileBridgeDiscovery(),
        bridge = HttpWakeLampBridge(createDesktopHttpClient()),
        preferences = createWakeLampPreferences(),
        clientInfo = ClientInfo(
            clientId = newClientId(),
            appVersion = appVersion(),
            platform = platformName(),
            pid = currentProcessId(),
        ),
    )

    private val _state = MutableStateFlow(viewModelScope, controller.state.value)

    @NativeCoroutinesState
    val state: StateFlow<WakeLampUiState> = _state.asStateFlow()

    init {
        viewModelScope.coroutineScope.launch {
            controller.state.collect { _state.value = it }
        }
        controller.start()
    }

    fun toggleFrame() {
        controller.toggleFrame()
    }

    fun cycleQueueVisibility() {
        controller.cycleQueueVisibility()
    }

    fun cycleQueueMode() {
        controller.cycleQueueMode()
    }

    /** Independent queue layer switch; the border has its own [toggleFrame]. */
    fun setQueueVisible(visible: Boolean) {
        controller.setQueueVisible(visible)
    }

    fun cycleQueuePlacement() {
        controller.cycleQueuePlacement()
    }

    fun toggleLayout() {
        controller.toggleLayout()
    }

    fun cycleSize() {
        controller.cycleSize()
    }

    fun refresh() {
        controller.refreshNow()
    }

    /** Explicit shutdown for the Compose application; also invoked from onCleared. */
    fun shutdown() {
        controller.stop()
    }

    override fun onCleared() {
        controller.stop()
    }
}
