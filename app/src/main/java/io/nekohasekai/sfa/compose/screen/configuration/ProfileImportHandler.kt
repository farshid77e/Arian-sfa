
package io.nekohasekai.sfa.compose.screen.configuration

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.ProfileContent
import io.nekohasekai.sfa.R
import io.nekohasekai.sfa.database.Profile
import io.nekohasekai.sfa.database.ProfileManager
import io.nekohasekai.sfa.database.TypedProfile
import io.nekohasekai.sfa.utils.HTTPClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date

class ProfileImportHandler(private val context: Context) {
    sealed class ImportResult {
        data class Success(val profile: Profile) : ImportResult()
        data class Error(val message: String) : ImportResult()
    }

    sealed class QRCodeParseResult {
        data class RemoteProfile(val name: String, val host: String, val url: String) : QRCodeParseResult()
        data class LocalProfile(val name: String) : QRCodeParseResult()
        data class Error(val message: String) : QRCodeParseResult()
    }

    sealed class QRSParseResult {
        data class Success(val name: String) : QRSParseResult()
        data class Error(val message: String) : QRSParseResult()
    }

    sealed class UriParseResult {
        data class Success(val name: String) : UriParseResult()
        data class Error(val message: String) : UriParseResult()
    }

    private fun normalizeAndValidate(raw: String): String {
        val config = ShareLinkParser.convert(raw)
        Libbox.checkConfig(config)

        if (!Libbox.hasTunInbound(config)) {
            throw IllegalStateException(
                "Configuration has no valid TUN inbound."
            )
        }

        return config
    }

    suspend fun importFromUri(uri: Uri): ImportResult =
        withContext(Dispatchers.IO) {
            try {
                val data = context.contentResolver
                    .openInputStream(uri)
                    ?.use { it.readBytes() }
                    ?: return@withContext ImportResult.Error(
                        context.getString(R.string.error_empty_file)
                    )

                val filename = getFileNameFromUri(uri)
                val dataString = data.toString(Charsets.UTF_8)

                if (
                    isJsonConfiguration(dataString) ||
                    isShareLinkText(dataString)
                ) {
                    return@withContext importTextConfiguration(
                        dataString,
                        filename
                    )
                }

                val content = try {
                    Libbox.decodeProfileContent(data)
                } catch (e: Exception) {
                    return@withContext ImportResult.Error(
                        context.getString(
                            R.string.error_decode_profile,
                            e.message
                        )
                    )
                }

                importProfile(content)
            } catch (e: Exception) {
                ImportResult.Error(e.message ?: "Unknown error")
            }
        }

    suspend fun parseUri(uri: Uri): UriParseResult =
        withContext(Dispatchers.IO) {
            try {
                val data = context.contentResolver
                    .openInputStream(uri)
                    ?.use { it.readBytes() }
                    ?: return@withContext UriParseResult.Error(
                        context.getString(R.string.error_empty_file)
                    )

                val filename = getFileNameFromUri(uri)
                val dataString = data.toString(Charsets.UTF_8)

                if (
                    isJsonConfiguration(dataString) ||
                    isShareLinkText(dataString)
                ) {
                    return@withContext UriParseResult.Success(filename)
                }

                val content = try {
                    Libbox.decodeProfileContent(data)
                } catch (e: Exception) {
                    return@withContext UriParseResult.Error(
                        context.getString(
                            R.string.error_decode_profile,
                            e.message
                        )
                    )
                }

                UriParseResult.Success(content.name)
            } catch (e: Exception) {
                UriParseResult.Error(e.message ?: "Unknown error")
            }
        }

    suspend fun parseQRCode(data: String): QRCodeParseResult =
        withContext(Dispatchers.IO) {
            try {
                if (data.startsWith("sing-box://import-remote-profile")) {
                    val info = Libbox.parseRemoteProfileImportLink(data)

                    return@withContext QRCodeParseResult.RemoteProfile(
                        name = info.name,
                        host = info.host,
                        url = info.url
                    )
                }

                if (
                    data.startsWith("http://") ||
                    data.startsWith("https://")
                ) {
                    return@withContext QRCodeParseResult.RemoteProfile(
                        name = extractProfileNameFromUrl(data),
                        host = extractHostFromUrl(data),
                        url = data
                    )
                }

                if (
                    isJsonConfiguration(data) ||
                    isShareLinkText(data)
                ) {
                    return@withContext QRCodeParseResult.LocalProfile(
                        "Imported Profile"
                    )
                }

                val content = Libbox.decodeProfileContent(
                    data.toByteArray()
                )

                QRCodeParseResult.LocalProfile(content.name)
            } catch (e: Exception) {
                QRCodeParseResult.Error(e.message ?: "Unknown error")
            }
        }

    suspend fun importFromQRCode(data: String): ImportResult =
        withContext(Dispatchers.IO) {
            try {
                if (data.startsWith("sing-box://import-remote-profile")) {
                    val info = Libbox.parseRemoteProfileImportLink(data)
                    return@withContext importRemoteProfile(
                        info.name,
                        info.url
                    )
                }

                if (
                    data.startsWith("http://") ||
                    data.startsWith("https://")
                ) {
                    return@withContext importRemoteProfile(
                        extractProfileNameFromUrl(data),
                        data
                    )
                }

                if (
                    isJsonConfiguration(data) ||
                    isShareLinkText(data)
                ) {
                    return@withContext importTextConfiguration(
                        data,
                        "Imported Profile"
                    )
                }

                val content = Libbox.decodeProfileContent(
                    data.toByteArray()
                )

                importProfile(content)
            } catch (e: Exception) {
                ImportResult.Error(e.message ?: "Unknown error")
            }
        }

    suspend fun parseQRSData(data: ByteArray): QRSParseResult =
        withContext(Dispatchers.IO) {
            try {
                val content = Libbox.decodeProfileContent(data)
                QRSParseResult.Success(content.name)
            } catch (e: Exception) {
                QRSParseResult.Error(
                    context.getString(
                        R.string.error_decode_profile,
                        e.message
                    )
                )
            }
        }

    suspend fun importFromQRSData(data: ByteArray): ImportResult =
        withContext(Dispatchers.IO) {
            try {
                importProfile(Libbox.decodeProfileContent(data))
            } catch (e: Exception) {
                ImportResult.Error(e.message ?: "Unknown error")
            }
        }

    private suspend fun importProfile(
        content: ProfileContent
    ): ImportResult {
        val typedProfile = TypedProfile()

        when (content.type) {
            Libbox.ProfileTypeLocal -> {
                typedProfile.type = TypedProfile.Type.Local
            }

            Libbox.ProfileTypeiCloud -> {
                return ImportResult.Error(
                    context.getString(R.string.icloud_profile_unsupported)
                )
            }

            Libbox.ProfileTypeRemote -> {
                typedProfile.type = TypedProfile.Type.Remote
                typedProfile.remoteURL = content.remotePath
                typedProfile.autoUpdate = content.autoUpdate
                typedProfile.autoUpdateInterval =
                    content.autoUpdateInterval
                typedProfile.lastUpdated = Date()
            }
        }

        val rawConfig = when (content.type) {
            Libbox.ProfileTypeLocal -> content.config

            Libbox.ProfileTypeRemote -> {
                require(content.remotePath.isNotBlank()) {
                    "Remote profile URL is missing."
                }

                HTTPClient().use {
                    it.getString(content.remotePath)
                }
            }

            else -> throw IllegalStateException(
                "Unsupported profile type."
            )
        }

        val config = normalizeAndValidate(rawConfig)

        val profile = Profile(
            name = content.name,
            typed = typedProfile
        ).apply {
            userOrder = ProfileManager.nextOrder()
        }

        saveProfile(profile, config)

        return ImportResult.Success(profile)
    }

    private suspend fun importRemoteProfile(
        name: String,
        url: String
    ): ImportResult {
        return try {
            require(url.startsWith("http://") || url.startsWith("https://")) {
                "Invalid remote profile URL."
            }

            val downloaded = HTTPClient().use {
                it.getString(url)
            }

            val config = normalizeAndValidate(downloaded)

            val typedProfile = TypedProfile().apply {
                type = TypedProfile.Type.Remote
                remoteURL = url
                autoUpdate = true
                autoUpdateInterval = 60
                lastUpdated = Date()
            }

            val profile = Profile(
                name = name,
                typed = typedProfile
            ).apply {
                userOrder = ProfileManager.nextOrder()
            }

            saveProfile(profile, config)

            ImportResult.Success(profile)
        } catch (e: Exception) {
            ImportResult.Error(e.message ?: "Remote import failed")
        }
    }

    private suspend fun importTextConfiguration(
        raw: String,
        profileName: String
    ): ImportResult {
        return try {
            val config = normalizeAndValidate(raw)

            val typedProfile = TypedProfile().apply {
                type = TypedProfile.Type.Local
            }

            val profile = Profile(
                name = profileName.ifEmpty { "Imported Profile" },
                typed = typedProfile
            ).apply {
                userOrder = ProfileManager.nextOrder()
            }

            saveProfile(profile, config)

            ImportResult.Success(profile)
        } catch (e: Exception) {
            ImportResult.Error(
                context.getString(
                    R.string.error_invalid_configuration,
                    e.message
                )
            )
        }
    }

    private suspend fun saveProfile(
        profile: Profile,
        config: String
    ) {
        val directory = File(
            context.filesDir,
            "configs"
        ).also {
            it.mkdirs()
        }

        val file = File(
            directory,
            "${ProfileManager.nextFileID()}.json"
        )

        file.writeText(config)
        profile.typed.path = file.path

        ProfileManager.create(
            profile,
            andSelect = true
        )
    }

    private fun isJsonConfiguration(content: String): Boolean {
        val trimmed = content.trimStart()
        return trimmed.startsWith("{") || trimmed.startsWith("[")
    }

    private fun isShareLinkText(content: String): Boolean {
        return Regex(
            "(?i)^\\s*(vless|trojan|vmess|ss|shadowsocks|hysteria2|hy2|tuic)://"
        ).containsMatchIn(content)
    }

    private fun extractProfileNameFromUrl(url: String): String {
        return url.substringAfterLast("/")
            .substringBeforeLast(".")
            .takeIf { it.isNotEmpty() }
            ?: "Remote Profile"
    }

    private fun extractHostFromUrl(url: String): String =
        try {
            Uri.parse(url).host ?: url
        } catch (_: Exception) {
            url
        }

    private fun getFileNameFromUri(uri: Uri): String {
        var filename = "Imported Profile"

        context.contentResolver.query(
            uri,
            null,
            null,
            null,
            null
        )?.use { cursor ->
            val index = cursor.getColumnIndex(
                OpenableColumns.DISPLAY_NAME
            )

            if (index >= 0 && cursor.moveToFirst()) {
                filename = cursor.getString(index)
                    ?.substringBeforeLast(".")
                    ?.takeIf { it.isNotEmpty() }
                    ?: filename
            }
        }

        if (filename == "Imported Profile") {
            uri.lastPathSegment?.let { segment ->
                filename = segment
                    .substringBeforeLast(".")
                    .takeIf { it.isNotEmpty() }
                    ?: filename
            }
        }

        return filename
    }
}
