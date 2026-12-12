package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
object HomeRoute

@Serializable
object NewProjectRoute

@Serializable
data class StudioRoute(val projectId: String)

@Serializable
data class ExportConfigRoute(val projectId: String)

@Serializable
object ExportedVideosRoute

@Serializable
object SettingsRoute
