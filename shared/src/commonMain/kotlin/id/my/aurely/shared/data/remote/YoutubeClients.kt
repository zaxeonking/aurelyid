package id.my.aurely.shared.data.remote

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class YoutubePlayerClient(
    val name: String,
    val id: String,
    val version: String,
    val userAgent: String,
    val context: JsonObject,
)

private fun clientContext(vararg fields: Pair<String, Any>): JsonObject =
    JsonObject(
        fields.associate { (key, value) ->
            key to
                when (value) {
                    is Number -> JsonPrimitive(value)
                    else -> JsonPrimitive(value.toString())
                }
        },
    )

val YOUTUBE_VISIONOS =
    YoutubePlayerClient(
        name = "VISIONOS",
        id = "101",
        version = "1.02",
        userAgent =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) " +
                "Version/26.0 Safari/605.1.15",
        context =
            clientContext(
                "deviceMake" to "Apple",
                "deviceModel" to "RealityDevice17,1",
                "osName" to "visionOS",
                "osVersion" to "26.5.23O471",
            ),
    )

val YOUTUBE_ANDROID_VR =
    YoutubePlayerClient(
        name = "ANDROID_VR",
        id = "28",
        version = "1.65.10",
        userAgent =
            "com.google.android.apps.youtube.vr.oculus/1.65.10 " +
                "(Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
        context =
            clientContext(
                "deviceMake" to "Oculus",
                "deviceModel" to "Quest 3",
                "androidSdkVersion" to 32,
                "osName" to "Android",
                "osVersion" to "12L",
            ),
    )

val YOUTUBE_ANDROID_SDKLESS =
    YoutubePlayerClient(
        name = "ANDROID",
        id = "3",
        version = "20.10.38",
        userAgent = "com.google.android.youtube/20.10.38 (Linux; U; Android 11) gzip",
        context = clientContext("osName" to "Android", "osVersion" to "11"),
    )

val YOUTUBE_IOS =
    YoutubePlayerClient(
        name = "IOS",
        id = "5",
        version = "20.10.4",
        userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
        context =
            clientContext(
                "deviceMake" to "Apple",
                "deviceModel" to "iPhone16,2",
                "osName" to "iOS",
                "osVersion" to "18.3.2.22D82",
            ),
    )

val YOUTUBE_PLAYER_CLIENTS: List<YoutubePlayerClient> =
    listOf(YOUTUBE_VISIONOS, YOUTUBE_ANDROID_VR, YOUTUBE_ANDROID_SDKLESS, YOUTUBE_IOS)

const val YOUTUBE_REJECT_PAUSE_MS = 10 * 60_000L

fun orderedYoutubeClients(
    rejectedUntilMs: Map<String, Long>,
    nowMs: Long,
): List<YoutubePlayerClient> {
    val (usable, paused) = YOUTUBE_PLAYER_CLIENTS.partition { (rejectedUntilMs[it.userAgent] ?: 0L) <= nowMs }
    return usable + paused
}
