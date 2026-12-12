package pet

import com.rickclephas.kmp.nativecoroutines.NativeCoroutinesState
import com.rickclephas.kmp.observableviewmodel.MutableStateFlow
import com.rickclephas.kmp.observableviewmodel.ViewModel
import com.rickclephas.kmp.observableviewmodel.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pet.bridge.ClientInfo
import pet.bridge.FileBridgeDiscovery
import pet.bridge.HttpPetBridge
import pet.bridge.appVersion
import pet.bridge.createDesktopHttpClient
import pet.bridge.newClientId
import pet.bridge.platformName
import pet.settings.createPetPreferences
import pet.state.PetController
import pet.state.PetUiState

/**
 * SwiftUI-facing view model. The controller is exposed through the
 * KMP-ObservableViewModel-aware MutableStateFlow so changes propagate to SwiftUI
 * and to Compose.
 */
class PetViewModel : ViewModel() {
    private val controller = PetController(
        scope = viewModelScope.coroutineScope,
        discovery = FileBridgeDiscovery(),
        bridge = HttpPetBridge(createDesktopHttpClient()),
        preferences = createPetPreferences(),
        clientInfo = ClientInfo(
            clientId = newClientId(),
            appVersion = appVersion(),
            platform = platformName(),
        ),
    )

    private val _state = MutableStateFlow(viewModelScope, controller.state.value)

    @NativeCoroutinesState
    val state: StateFlow<PetUiState> = _state.asStateFlow()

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
