package com.example.myapplication.ui.playlist

import android.app.Application
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.Playlist
import com.example.myapplication.data.PlaylistItem
import com.example.myapplication.data.PlaylistRepository
import com.example.myapplication.data.PlaylistWithItems
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class RepeatMode {
    OFF,      // No repeat
    ALL,      // Repeat all items
    ONE       // Repeat current item
}

data class PlaybackState(
    val isPlaying: Boolean = false,
    val currentItemIndex: Int = -1,
    val currentItem: PlaylistItem? = null,
    val currentPosition: Long = 0L,
    val duration: Long = 0L,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleEnabled: Boolean = false,
    val playbackSpeed: Float = 1.0f
)

class PlaylistViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getDatabase(application)
    private val repository = PlaylistRepository(database.playlistDao())

    val allPlaylists: StateFlow<List<Playlist>> = repository.allPlaylists
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val allPlaylistsWithItems: StateFlow<List<PlaylistWithItems>> = repository.allPlaylistsWithItems
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _selectedPlaylist = MutableStateFlow<PlaylistWithItems?>(null)
    val selectedPlaylist: StateFlow<PlaylistWithItems?> = _selectedPlaylist.asStateFlow()

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private var shuffledIndices: List<Int> = emptyList()
    private var currentPlaylistItems: List<PlaylistItem> = emptyList()

    // Dialog states
    private val _showCreateDialog = MutableStateFlow(false)
    val showCreateDialog: StateFlow<Boolean> = _showCreateDialog.asStateFlow()

    private val _showDeleteConfirmDialog = MutableStateFlow<Playlist?>(null)
    val showDeleteConfirmDialog: StateFlow<Playlist?> = _showDeleteConfirmDialog.asStateFlow()

    fun loadPlaylist(playlistId: String) {
        viewModelScope.launch {
            repository.getPlaylistWithItems(playlistId).collect { playlistWithItems ->
                _selectedPlaylist.value = playlistWithItems
                playlistWithItems?.let {
                    currentPlaylistItems = it.sortedItems
                    if (_playbackState.value.shuffleEnabled) {
                        generateShuffledIndices()
                    }
                }
            }
        }
    }

    fun createPlaylist(name: String, description: String? = null) {
        viewModelScope.launch {
            repository.createPlaylist(name, description)
            _showCreateDialog.value = false
        }
    }

    fun updatePlaylist(playlist: Playlist) {
        viewModelScope.launch {
            repository.updatePlaylist(playlist)
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
            _showDeleteConfirmDialog.value = null
        }
    }

    fun addItemToPlaylist(
        playlistId: String,
        audioFilePath: String,
        title: String,
        artist: String? = null
    ) {
        viewModelScope.launch {
            val duration = getAudioDuration(audioFilePath)
            repository.addItemToPlaylist(
                playlistId = playlistId,
                audioFilePath = audioFilePath,
                title = title,
                artist = artist,
                duration = duration
            )
        }
    }

    fun removeItemFromPlaylist(itemId: String) {
        viewModelScope.launch {
            repository.removeItemFromPlaylist(itemId)
        }
    }

    fun reorderItems(playlistId: String, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            val items = currentPlaylistItems.toMutableList()
            if (fromIndex in items.indices && toIndex in items.indices) {
                val item = items.removeAt(fromIndex)
                items.add(toIndex, item)
                currentPlaylistItems = items
                _selectedPlaylist.value = _selectedPlaylist.value?.copy(
                    items = items
                )
                repository.reorderItems(playlistId, items)

                // Update current index if playing
                val state = _playbackState.value
                if (state.currentItemIndex >= 0) {
                    val newIndex = when {
                        state.currentItemIndex == fromIndex -> toIndex
                        fromIndex < state.currentItemIndex && toIndex >= state.currentItemIndex ->
                            state.currentItemIndex - 1
                        fromIndex > state.currentItemIndex && toIndex <= state.currentItemIndex ->
                            state.currentItemIndex + 1
                        else -> state.currentItemIndex
                    }
                    _playbackState.value = state.copy(currentItemIndex = newIndex)
                }
            }
        }
    }

    // Playback controls
    fun play(index: Int = 0) {
        if (currentPlaylistItems.isEmpty()) return

        val actualIndex = if (_playbackState.value.shuffleEnabled && shuffledIndices.isNotEmpty()) {
            shuffledIndices.getOrNull(index) ?: index
        } else {
            index
        }

        val item = currentPlaylistItems.getOrNull(actualIndex) ?: return

        stopPlayback()

        mediaPlayer = MediaPlayer().apply {
            try {
                setDataSource(item.audioFilePath)
                prepare()
                start()

                setOnCompletionListener {
                    onPlaybackComplete()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                return
            }
        }

        _playbackState.value = _playbackState.value.copy(
            isPlaying = true,
            currentItemIndex = index,
            currentItem = item,
            duration = mediaPlayer?.duration?.toLong() ?: 0L
        )

        startPositionUpdater()
    }

    fun pause() {
        mediaPlayer?.pause()
        _playbackState.value = _playbackState.value.copy(isPlaying = false)
    }

    fun resume() {
        mediaPlayer?.start()
        _playbackState.value = _playbackState.value.copy(isPlaying = true)
    }

    fun togglePlayPause() {
        if (_playbackState.value.isPlaying) {
            pause()
        } else if (_playbackState.value.currentItemIndex >= 0) {
            resume()
        } else {
            play(0)
        }
    }

    fun seekTo(position: Long) {
        mediaPlayer?.seekTo(position.toInt())
        _playbackState.value = _playbackState.value.copy(currentPosition = position)
    }

    fun playNext() {
        val state = _playbackState.value
        val nextIndex = state.currentItemIndex + 1

        if (nextIndex < currentPlaylistItems.size) {
            play(nextIndex)
        } else if (state.repeatMode == RepeatMode.ALL) {
            if (state.shuffleEnabled) {
                generateShuffledIndices()
            }
            play(0)
        } else {
            stopPlayback()
        }
    }

    fun playPrevious() {
        val state = _playbackState.value
        val currentPosition = mediaPlayer?.currentPosition ?: 0

        // If more than 3 seconds into song, restart it
        if (currentPosition > 3000) {
            seekTo(0)
        } else {
            val prevIndex = state.currentItemIndex - 1
            if (prevIndex >= 0) {
                play(prevIndex)
            } else if (state.repeatMode == RepeatMode.ALL) {
                play(currentPlaylistItems.size - 1)
            } else {
                seekTo(0)
            }
        }
    }

    fun setRepeatMode(mode: RepeatMode) {
        _playbackState.value = _playbackState.value.copy(repeatMode = mode)
    }

    fun toggleRepeatMode() {
        val currentMode = _playbackState.value.repeatMode
        val nextMode = when (currentMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        setRepeatMode(nextMode)
    }

    fun toggleShuffle() {
        val newShuffleState = !_playbackState.value.shuffleEnabled
        _playbackState.value = _playbackState.value.copy(shuffleEnabled = newShuffleState)

        if (newShuffleState) {
            generateShuffledIndices()
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        _playbackState.value = _playbackState.value.copy(playbackSpeed = speed)
        mediaPlayer?.playbackParams = mediaPlayer?.playbackParams?.setSpeed(speed) ?: return
    }

    private fun generateShuffledIndices() {
        val currentIndex = _playbackState.value.currentItemIndex
        val indices = currentPlaylistItems.indices.toMutableList()

        // If currently playing, keep current song at current position
        if (currentIndex >= 0 && currentIndex < indices.size) {
            indices.removeAt(currentIndex)
            indices.shuffle()
            indices.add(currentIndex, currentIndex)
        } else {
            indices.shuffle()
        }

        shuffledIndices = indices
    }

    private fun onPlaybackComplete() {
        val state = _playbackState.value

        when (state.repeatMode) {
            RepeatMode.ONE -> {
                seekTo(0)
                resume()
            }
            RepeatMode.ALL, RepeatMode.OFF -> {
                playNext()
            }
        }
    }

    private fun stopPlayback() {
        mediaPlayer?.apply {
            stop()
            release()
        }
        mediaPlayer = null
        _playbackState.value = _playbackState.value.copy(
            isPlaying = false,
            currentPosition = 0L
        )
    }

    private fun startPositionUpdater() {
        viewModelScope.launch {
            while (_playbackState.value.isPlaying) {
                mediaPlayer?.let {
                    _playbackState.value = _playbackState.value.copy(
                        currentPosition = it.currentPosition.toLong()
                    )
                }
                kotlinx.coroutines.delay(100)
            }
        }
    }

    private fun getAudioDuration(filePath: String): Long {
        return try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(filePath)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            retriever.release()
            duration?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            0L
        }
    }

    // Dialog controls
    fun showCreatePlaylistDialog() {
        _showCreateDialog.value = true
    }

    fun hideCreatePlaylistDialog() {
        _showCreateDialog.value = false
    }

    fun showDeleteConfirmDialog(playlist: Playlist) {
        _showDeleteConfirmDialog.value = playlist
    }

    fun hideDeleteConfirmDialog() {
        _showDeleteConfirmDialog.value = null
    }

    override fun onCleared() {
        super.onCleared()
        mediaPlayer?.release()
        mediaPlayer = null
    }
}
