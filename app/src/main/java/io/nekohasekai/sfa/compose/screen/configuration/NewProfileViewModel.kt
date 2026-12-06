
package io.nekohasekai.sfa.compose.screen.configuration

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.sfa.R
import io.nekohasekai.sfa.database.Profile
import io.nekohasekai.sfa.database.ProfileManager
import io.nekohasekai.sfa.database.TypedProfile
import io.nekohasekai.sfa.utils.HTTPClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date

data class NewProfileUiState(
    val name: String = "",
    val profileType: ProfileType = ProfileType.Local,
    val profileSource: ProfileSource = ProfileSource.Import,
    val remoteUrl: String = "",
    val autoUpdate: Boolean = true,
    val autoUpdateInterval: Int = 60,
    val importUri: Uri? = null,
    val importFileName: String? = null,
    val qrsData: ByteArray? = null,
    val rawConfigText: String = "",
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val isSuccess: Boolean = false,
    val createdProfile: Profile? = null,
    val nameError: String? = null,
    val remoteUrlError: String? = null,
    val importError: String? = null,
)

enum class ProfileType {
    Local,
    Remote,
}

enum class ProfileSource {
    CreateNew,
    Import,
}

class NewProfileViewModel(application: Application) :
    AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(NewProfileUiState())
    val uiState: StateFlow<NewProfileUiState> = _uiState.asStateFlow()

    fun initializeFromQRImport(name: String?, url: String?) {
        if (name != null && url != null) {
            _uiState.update {
                it.copy(
                    name = name,
                    profileType = ProfileType.Remote,
                    remoteUrl = url,
                )
            }
        }
    }

    fun initializeFromQRSImport(name: String?, qrsData: ByteArray) {
        _uiState.update {
            it.copy(
                name = name ?: "",
                profileType = ProfileType.Local,
                profileSource = ProfileSource.Import,
                qrsData = qrsData,
            )
        }
    }

    fun updateName(name: String) {
        _uiState.update {
            it.copy(
                name = name,
                nameError = if (name.isNotBlank()) null else it.nameError,
            )
        }
    }

    fun updateProfileType(type: ProfileType) {
        _uiState.update {
            it.copy(profileType = type)
        }
    }

    fun updateProfileSource(source: ProfileSource) {
        _uiState.update {
            it.copy(
                profileSource = source,
                importError = null,
            )
        }
    }

    fun updateConfigText(text: String) {
        _uiState.update {
            it.copy(
                rawConfigText = text,
                importError = if (text.isNotBlank()) null else it.importError,
                importUri = if (text.isNotBlank()) null else it.importUri,
                importFileName = if (text.isNotBlank()) null else it.importFileName,
                qrsData = if (text.isNotBlank()) null else it.qrsData,
            )
        }
    }

    fun updateRemoteUrl(url: String) {
        _uiState.update {
            it.copy(
                remoteUrl = url,
                remoteUrlError = if (url.isNotBlank()) null else it.remoteUrlError,
            )
        }
    }

    fun updateAutoUpdate(enabled: Boolean) {
        _uiState.update {
            it.copy(autoUpdate = enabled)
        }
    }

    fun updateAutoUpdateInterval(interval: String) {
        val intValue = interval.toIntOrNull() ?: 60
        _uiState.update {
            it.copy(autoUpdateInterval = intValue.coerceAtLeast(15))
        }
    }

    fun setImportUri(uri: Uri, fileName: String?) {
        _uiState.update {
            it.copy(
                importUri = uri,
                importFileName = fileName,
                rawConfigText = "",
                qrsData = null,
                importError = null,
                name = if (it.name.isEmpty()) {
                    fileName?.substringBeforeLast(".") ?: "Imported Profile"
                } else {
                    it.name
                },
            )
        }
    }

    fun clearError() {
        _uiState.update {
            it.copy(errorMessage = null)
        }
    }

    fun validateAndCreateProfile(): Boolean {
        val state = _uiState.value
        val context = getApplication<Application>()

        _uiState.update {
            it.copy(
                nameError = null,
                remoteUrlError = null,
                importError = null,
            )
        }

        var hasError = false

        if (state.name.isBlank()) {
            _uiState.update {
                it.copy(
                    nameError = context.getString(
                        R.string.profile_input_required
                    )
                )
            }
            hasError = true
        }

        when (state.profileType) {
            ProfileType.Local -> {
                val hasImportContent =
                    state.rawConfigText.isNotBlank() ||
                    state.importUri != null ||
                    state.qrsData != null

                if (
                    state.profileSource == ProfileSource.Import &&
                    !hasImportContent
                ) {
                    _uiState.update {
                        it.copy(
                            importError = context.getString(
                                R.string.profile_input_required
                            )
                        )
                    }
                    hasError = true
                }
            }

            ProfileType.Remote -> {
                if (state.remoteUrl.isBlank()) {
                    _uiState.update {
                        it.copy(
                            remoteUrlError = context.getString(
                                R.string.profile_input_required
                            )
                        )
                    }
                    hasError = true
                }
            }
        }

        if (hasError) return false

        createProfile()
        return true
    }

    private fun createProfile() {
        viewModelScope.launch {
            val state = _uiState.value

            _uiState.update {
                it.copy(
                    isSaving = true,
                    errorMessage = null,
                )
            }

            try {
                val profile = withContext(Dispatchers.IO) {
                    when (state.profileType) {
                        ProfileType.Local -> createLocalProfile(state)
                        ProfileType.Remote -> createRemoteProfile(state)
                    }
                }

                _uiState.update {
                    it.copy(
                        isSaving = false,
                        isSuccess = true,
                        createdProfile = profile,
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        errorMessage = e.message ?: "Unknown error",
                    )
                }
            }
        }
    }

    private suspend fun createLocalProfile(
        state: NewProfileUiState
    ): Profile {
        val context = getApplication<Application>()

        val typedProfile = TypedProfile().apply {
            type = TypedProfile.Type.Local
        }

        val profile = Profile(
            name = state.name,
            typed = typedProfile
        ).apply {
            userOrder = ProfileManager.nextOrder()
        }

        val fileID = ProfileManager.nextFileID()

        val configDirectory = File(
            context.filesDir,
            "configs"
        ).also {
            it.mkdirs()
        }

        val configFile = File(
            configDirectory,
            "$fileID.json"
        )

        typedProfile.path = configFile.path

        val importedContent = when (state.profileSource) {
            ProfileSource.CreateNew -> "{}"

            ProfileSource.Import -> {
                when {
                    state.rawConfigText.isNotBlank() -> {
                        state.rawConfigText
                    }

                    state.qrsData != null -> {
                        Libbox.decodeProfileContent(
                            state.qrsData
                        ).config
                    }

                    state.importUri != null -> {
                        val uri = state.importUri
                        val source = uri.toString()

                        when {
                            source.startsWith("content://") -> {
                                context.contentResolver
                                    .openInputStream(uri)
                                    ?.bufferedReader()
                                    ?.use { it.readText() }
                                    ?: throw Exception(
                                        "Unable to read selected file."
                                    )
                            }

                            source.startsWith("file://") -> {
                                val path = uri.path
                                    ?: throw Exception(
                                        "Invalid file path."
                                    )
                                File(path).readText()
                            }

                            source.startsWith("http://") ||
                            source.startsWith("https://") -> {
                                HTTPClient().use {
                                    it.getString(source)
                                }
                            }

                            else -> {
                                throw Exception(
                                    "Unsupported source: $source"
                                )
                            }
                        }
                    }

                    else -> {
                        throw Exception(
                            "Please paste text or select a configuration file."
                        )
                    }
                }
            }
        }

        val configContent =
            if (state.profileSource == ProfileSource.Import) {
                ShareLinkParser.convert(importedContent)
            } else {
                importedContent
            }

        Libbox.checkConfig(configContent)

        if (
            state.profileSource == ProfileSource.Import &&
            !Libbox.hasTunInbound(configContent)
        ) {
            throw IllegalStateException(
                "The imported configuration has no valid TUN inbound. " +
                    "The VPN service cannot be started."
            )
        }

        configFile.writeText(configContent)

        ProfileManager.create(
            profile,
            andSelect = true
        )

        return profile
    }

    private suspend fun createRemoteProfile(
        state: NewProfileUiState
    ): Profile {
        val typedProfile = TypedProfile().apply {
            type = TypedProfile.Type.Remote
            remoteURL = state.remoteUrl
            autoUpdate = state.autoUpdate
            autoUpdateInterval = state.autoUpdateInterval
            lastUpdated = Date()
        }

        val profile = Profile(
            name = state.name,
            typed = typedProfile
        ).apply {
            userOrder = ProfileManager.nextOrder()
        }

        val fileID = ProfileManager.nextFileID()

        val context = getApplication<Application>()

        val configDirectory = File(
            context.filesDir,
            "configs"
        ).also {
            it.mkdirs()
        }

        val configFile = File(
            configDirectory,
            "$fileID.json"
        )

        typedProfile.path = configFile.path

        val downloadedContent = HTTPClient().use {
            it.getString(state.remoteUrl)
        }

        // Normalize remote JSON or supported share links through the
        // same converter used by local imports.
        val configContent = ShareLinkParser.convert(downloadedContent)

        // Reject invalid configurations before saving or selecting them.
        Libbox.checkConfig(configContent)

        if (!Libbox.hasTunInbound(configContent)) {
            throw IllegalStateException(
                "The remote configuration has no valid TUN inbound. " +
                    "It cannot be started as an Android VPN."
            )
        }

        configFile.writeText(configContent)

        ProfileManager.create(
            profile,
            andSelect = true
        )

        return profile
    }
}
