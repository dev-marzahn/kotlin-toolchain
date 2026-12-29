package org.jetbrains.amper.android.packaging

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.readText
import kotlin.io.path.writeText

private const val WEB_CLIENT_TYPE = 3

private val lenientJson = Json { ignoreUnknownKeys = true }

@Serializable
private class GoogleServices(
    @SerialName("project_info") val project: ProjectInfo,
    @SerialName("client") val clients: List<Client>,
)

@Serializable
private class ProjectInfo(
    @SerialName("project_number") val number: String,
    @SerialName("project_id") val id: String? = null,
    @SerialName("storage_bucket") val storageBucket: String? = null,
    @SerialName("firebase_url") val firebaseUrl: String? = null,
)

@Serializable
private class Client(
    @SerialName("client_info") val info: ClientInfo,
    @SerialName("oauth_client") val oauthClients: List<OAuthClient> = emptyList(),
    @SerialName("api_key") val apiKeys: List<ApiKey> = emptyList(),
    val services: Services? = null,
)

@Serializable
private class ClientInfo(
    @SerialName("mobilesdk_app_id") val appId: String,
    @SerialName("android_client_info") val android: AndroidClientInfo? = null,
)

@Serializable
private class AndroidClientInfo(@SerialName("package_name") val packageName: String)

@Serializable
private class OAuthClient(
    @SerialName("client_id") val id: String? = null,
    @SerialName("client_type") val type: Int? = null,
)

@Serializable
private class ApiKey(@SerialName("current_key") val currentKey: String)

@Serializable
private class Services(@SerialName("analytics_service") val analytics: AnalyticsService? = null)

@Serializable
private class AnalyticsService(@SerialName("analytics_property") val property: AnalyticsProperty? = null)

@Serializable
private class AnalyticsProperty(@SerialName("tracking_id") val trackingId: String? = null)

fun writeGoogleServicesResources(configuration: Path, applicationId: String, resourceDirectory: Path) {
    val services = lenientJson.decodeFromString<GoogleServices>(configuration.readText())
    val client = services.clients.firstOrNull { it.info.android?.packageName == applicationId }
        ?: throw AndroidPackagingException("No matching client found for package name '$applicationId' in $configuration")

    val values = (resourceDirectory / "values").createDirectories()
    (values / "values.xml").writeText(stringResources(services.project, client))
}

private fun stringResources(project: ProjectInfo, client: Client): String {
    val apiKey = client.apiKeys.firstOrNull()?.currentKey
    val strings = mapOf(
        "google_app_id" to client.info.appId,
        "gcm_defaultSenderId" to project.number,
        "project_id" to project.id,
        "google_storage_bucket" to project.storageBucket,
        "firebase_database_url" to project.firebaseUrl,
        "google_api_key" to apiKey,
        "google_crash_reporting_api_key" to apiKey,
        "default_web_client_id" to client.oauthClients.firstOrNull { it.type == WEB_CLIENT_TYPE }?.id,
        "ga_trackingId" to client.services?.analytics?.property?.trackingId,
    )
    val elements = strings.entries.mapNotNull { [name, value] ->
        value?.let { """    <string name="$name" translatable="false">${it.escapedForXml()}</string>""" }
    }
    return elements.joinToString("\n", prefix = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n", postfix = "\n</resources>\n")
}

private fun String.escapedForXml(): String = replace("&", "&amp;").replace("<", "&lt;")
