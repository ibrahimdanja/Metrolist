package com.metrolist.innertube.models

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive

data class YouTubeAccount(
    val name: String,
    val email: String? = null,
    val channelHandle: String? = null,
    val byline: String? = null,
    val thumbnailUrl: String? = null,
    val isSelected: Boolean = false,
    val signinUrl: String? = null,
    val pageId: String? = null,
    val dataSyncId: String? = null,
)

fun JsonElement.extractYouTubeAccounts(): List<YouTubeAccount> {
    val accounts = mutableListOf<YouTubeAccount>()

    fun JsonElement?.extractText(): String? {
        val obj = (this as? JsonObject) ?: return null
        obj["simpleText"]?.let { return (it as? JsonPrimitive)?.content }
        val runs = obj["runs"] as? JsonArray ?: return null
        return runs.mapNotNull { (it as? JsonObject)?.get("text")?.jsonPrimitive?.content }
            .joinToString("")
            .takeIf { it.isNotBlank() }
    }

    fun traverse(element: JsonElement) {
        when (element) {
            is JsonObject -> {
                val renderer = element["accountItemRenderer"] as? JsonObject
                if (renderer != null) {
                    val name = renderer["accountName"].extractText()
                    if (!name.isNullOrBlank()) {
                        val byline = renderer["accountByline"].extractText()
                        val channelHandle = renderer["channelHandle"].extractText()
                        val thumbnailUrl =
                            (renderer["accountPhoto"] as? JsonObject)
                                ?.get("thumbnails")
                                ?.let { it as? JsonArray }
                                ?.lastOrNull()
                                ?.let { (it as? JsonObject)?.get("url")?.jsonPrimitive?.content }
                        val isSelected = renderer["isSelected"]?.jsonPrimitive?.booleanOrNull == true
                        val selectActiveIdentity =
                            (renderer["serviceEndpoint"] as? JsonObject)
                                ?.get("selectActiveIdentityEndpoint")
                                ?.let { it as? JsonObject }
                        val signinUrl =
                            selectActiveIdentity
                                ?.get("nextNavigationEndpoint")
                                ?.let { it as? JsonObject }
                                ?.get("urlEndpoint")
                                ?.let { it as? JsonObject }
                                ?.get("url")
                                ?.jsonPrimitive
                                ?.content
                                ?: (renderer["navigationEndpoint"] as? JsonObject)
                                    ?.get("signInEndpoint")
                                    ?.let { it as? JsonObject }
                                    ?.get("nextEndpoint")
                                    ?.let { it as? JsonObject }
                                    ?.get("urlEndpoint")
                                    ?.let { it as? JsonObject }
                                    ?.get("url")
                                    ?.jsonPrimitive
                                    ?.content
                                ?: (renderer["serviceEndpoint"] as? JsonObject)
                                    ?.get("signInEndpoint")
                                    ?.let { it as? JsonObject }
                                    ?.get("nextEndpoint")
                                    ?.let { it as? JsonObject }
                                    ?.get("urlEndpoint")
                                    ?.let { it as? JsonObject }
                                    ?.get("url")
                                    ?.jsonPrimitive
                                    ?.content

                        val supportedTokens = selectActiveIdentity?.get("supportedTokens") as? JsonArray
                        var pageId: String? = null
                        var dataSyncId: String? = null
                        supportedTokens?.forEach { tokenEl ->
                            val tokenObj = tokenEl as? JsonObject ?: return@forEach
                            (tokenObj["pageIdToken"] as? JsonObject)?.get("pageId")?.jsonPrimitive?.content?.let {
                                pageId = it
                            }
                            (tokenObj["datasyncIdToken"] as? JsonObject)?.get("datasyncIdToken")?.jsonPrimitive?.content?.let {
                                dataSyncId = it
                            }
                        }

                        accounts.add(
                            YouTubeAccount(
                                name = name,
                                email = byline?.takeIf { it.contains("@") && !it.startsWith("@") },
                                channelHandle = channelHandle,
                                byline = byline,
                                thumbnailUrl = thumbnailUrl,
                                isSelected = isSelected,
                                signinUrl = signinUrl,
                                pageId = pageId,
                                dataSyncId = dataSyncId,
                            ),
                        )
                    }
                }
                element.values.forEach(::traverse)
            }
            is JsonArray -> element.forEach(::traverse)
            else -> Unit
        }
    }

    traverse(this)
    return accounts
}
