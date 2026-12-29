package com.xtreamtv.launcher.data.harness

import kotlinx.serialization.Serializable

@Serializable
data class DeepLinkShortcut(
    val id: String,
    val name: String,
    val description: String = "",
    val uriTemplate: String,
    val packageName: String = "",
    val action: String = "android.intent.action.VIEW",
    val builtIn: Boolean = false
)

data class AppDeepLinkSpec(
    val appName: String,
    val aliases: List<String>,
    val packageCandidates: List<String>,
    val defaultUri: String = "",
    val contentUriTemplate: String = "",
    val searchUriTemplate: String = ""
)

data class DeepLinkLaunchResult(
    val ok: Boolean,
    val resolvedUri: String = "",
    val packageName: String = "",
    val usedRootFallback: Boolean = false,
    val message: String
)
