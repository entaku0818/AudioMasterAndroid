package com.example.myapplication.ui.playlist

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.myapplication.ui.theme.MyApplicationTheme

class PlaylistActivity : ComponentActivity() {

    private var pendingPlaylistId: String? = null
    private var onAudioSelected: ((String, String, String?) -> Unit)? = null

    private val audioPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            result.data?.data?.let { uri ->
                val cursor = contentResolver.query(
                    uri,
                    arrayOf(
                        MediaStore.Audio.Media.DISPLAY_NAME,
                        MediaStore.Audio.Media.ARTIST,
                        MediaStore.Audio.Media.DATA
                    ),
                    null,
                    null,
                    null
                )
                cursor?.use {
                    if (it.moveToFirst()) {
                        val displayName = it.getString(0) ?: "Unknown"
                        val artist = it.getString(1)
                        val filePath = it.getString(2) ?: uri.toString()
                        onAudioSelected?.invoke(filePath, displayName, artist)
                    }
                }
            }
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            launchAudioPicker()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MyApplicationTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    PlaylistNavigation(
                        onAddAudioToPlaylist = { playlistId, callback ->
                            pendingPlaylistId = playlistId
                            onAudioSelected = callback
                            requestAudioPermissionAndPick()
                        }
                    )
                }
            }
        }
    }

    private fun requestAudioPermissionAndPick() {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

        when {
            ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED -> {
                launchAudioPicker()
            }
            else -> {
                permissionLauncher.launch(permission)
            }
        }
    }

    private fun launchAudioPicker() {
        val intent = Intent(Intent.ACTION_PICK).apply {
            type = "audio/*"
        }
        audioPickerLauncher.launch(intent)
    }
}

sealed class PlaylistScreen(val route: String) {
    object List : PlaylistScreen("playlist_list")
    object Detail : PlaylistScreen("playlist_detail/{playlistId}") {
        fun createRoute(playlistId: String) = "playlist_detail/$playlistId"
    }
    object Player : PlaylistScreen("playlist_player/{playlistId}/{initialIndex}") {
        fun createRoute(playlistId: String, initialIndex: Int = 0) =
            "playlist_player/$playlistId/$initialIndex"
    }
}

@Composable
fun PlaylistNavigation(
    onAddAudioToPlaylist: (String, (String, String, String?) -> Unit) -> Unit
) {
    val navController = rememberNavController()
    val viewModel: PlaylistViewModel = viewModel()

    var showAddItemDialog by remember { mutableStateOf(false) }
    var currentPlaylistIdForAdd by remember { mutableStateOf<String?>(null) }

    NavHost(
        navController = navController,
        startDestination = PlaylistScreen.List.route
    ) {
        composable(PlaylistScreen.List.route) {
            PlaylistListScreen(
                viewModel = viewModel,
                onPlaylistClick = { playlistId ->
                    navController.navigate(PlaylistScreen.Detail.createRoute(playlistId))
                },
                onPlayPlaylist = { playlistId ->
                    navController.navigate(PlaylistScreen.Player.createRoute(playlistId, 0))
                }
            )
        }

        composable(
            route = PlaylistScreen.Detail.route,
            arguments = listOf(
                navArgument("playlistId") { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val playlistId = backStackEntry.arguments?.getString("playlistId") ?: return@composable

            PlaylistDetailScreen(
                viewModel = viewModel,
                playlistId = playlistId,
                onNavigateBack = { navController.popBackStack() },
                onPlayItem = { index ->
                    navController.navigate(PlaylistScreen.Player.createRoute(playlistId, index))
                },
                onAddItem = {
                    currentPlaylistIdForAdd = playlistId
                    onAddAudioToPlaylist(playlistId) { filePath, title, artist ->
                        viewModel.addItemToPlaylist(playlistId, filePath, title, artist)
                    }
                }
            )

            if (showAddItemDialog && currentPlaylistIdForAdd == playlistId) {
                AddItemDialog(
                    onDismiss = {
                        showAddItemDialog = false
                        currentPlaylistIdForAdd = null
                    },
                    onAdd = { filePath, title, artist ->
                        viewModel.addItemToPlaylist(playlistId, filePath, title, artist)
                        showAddItemDialog = false
                        currentPlaylistIdForAdd = null
                    }
                )
            }
        }

        composable(
            route = PlaylistScreen.Player.route,
            arguments = listOf(
                navArgument("playlistId") { type = NavType.StringType },
                navArgument("initialIndex") { type = NavType.IntType; defaultValue = 0 }
            )
        ) { backStackEntry ->
            val playlistId = backStackEntry.arguments?.getString("playlistId") ?: return@composable
            val initialIndex = backStackEntry.arguments?.getInt("initialIndex") ?: 0

            PlaylistPlayerScreen(
                viewModel = viewModel,
                playlistId = playlistId,
                initialIndex = initialIndex,
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
