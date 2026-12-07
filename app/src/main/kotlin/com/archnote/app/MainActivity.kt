package com.archnote.app

import android.app.Application
import android.content.ComponentCallbacks2
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.archnote.core.designsystem.ArchNoteTheme
import com.archnote.core.ink.ImageBitmapCache
import com.archnote.core.ink.PdfPageRenderer
import com.archnote.feature.canvas.EditorScreen
import com.archnote.feature.library.LibraryScreen
import com.archnote.feature.settings.SettingsScreen
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.HiltAndroidApp
import kotlinx.serialization.Serializable
import javax.inject.Inject

@HiltAndroidApp
class ArchNoteApplication : Application() {
    @Inject
    lateinit var pdfPageRenderer: PdfPageRenderer

    @Inject
    lateinit var imageBitmapCache: ImageBitmapCache

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::pdfPageRenderer.isInitialized) {
            pdfPageRenderer.trimMemory(level)
        }
        // Only evicts unpinned off-screen bitmaps; active/visible page bitmaps remain strongly pinned
        // and bitmap.recycle() is NEVER called so inserted images never vanish mid-session.
        if (::imageBitmapCache.isInitialized) {
            imageBitmapCache.trimMemory(level)
        }
    }

    @Suppress("DEPRECATION")
    override fun onLowMemory() {
        super.onLowMemory()
        if (::pdfPageRenderer.isInitialized) {
            pdfPageRenderer.trimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        }
        // Preserve strongly pinned active-page bitmaps even under low-memory pressure.
        if (::imageBitmapCache.isInitialized) {
            imageBitmapCache.trimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        }
    }
}

@Serializable
data object LibraryRoute

@Serializable
data class EditorRoute(val notebookId: String, val initialPageIndex: Int = -1)

@Serializable
data object SettingsRoute

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        preferHighestDisplayRefreshRate()
        setContent {
            ArchNoteTheme {
                ArchNoteNavRoot()
            }
        }
    }

    /**
     * HONOR MagicPad 4 optimization: request the highest native display refresh rate
     * (120 Hz / 144 Hz) so front-buffered wet ink and spring animations run at minimum latency.
     */
    private fun preferHighestDisplayRefreshRate() {
        val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else null
        val bestMode = display?.supportedModes
            ?.filter { it.physicalWidth == display.mode.physicalWidth && it.physicalHeight == display.mode.physicalHeight }
            ?.maxByOrNull { it.refreshRate }
        if (bestMode != null) {
            window.attributes = window.attributes.apply {
                preferredDisplayModeId = bestMode.modeId
            }
        }
    }
}

@Composable
private fun ArchNoteNavRoot() {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = LibraryRoute,
    ) {
        composable<LibraryRoute> {
            LibraryScreen(
                onOpenNotebook = { notebookId ->
                    navController.navigate(EditorRoute(notebookId))
                },
                onOpenNotebookAtPage = { notebookId, pageIndex ->
                    navController.navigate(EditorRoute(notebookId, pageIndex))
                },
                onOpenSettings = {
                    navController.navigate(SettingsRoute)
                },
            )
        }
        composable<EditorRoute> {
            EditorScreen(
                onNavigateBack = { navController.popBackStack() },
                onOpenSettings = { navController.navigate(SettingsRoute) },
            )
        }
        composable<SettingsRoute> {
            SettingsScreen(
                onBack = { navController.popBackStack() },
            )
        }
    }
}
