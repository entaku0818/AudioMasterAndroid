package com.example.myapplication.data

import kotlinx.coroutines.flow.Flow

class PlaylistRepository(private val playlistDao: PlaylistDao) {

    val allPlaylists: Flow<List<Playlist>> = playlistDao.getAllPlaylists()

    val allPlaylistsWithItems: Flow<List<PlaylistWithItems>> = playlistDao.getAllPlaylistsWithItems()

    fun getPlaylistWithItems(playlistId: String): Flow<PlaylistWithItems?> {
        return playlistDao.getPlaylistWithItems(playlistId)
    }

    fun getItemsForPlaylist(playlistId: String): Flow<List<PlaylistItem>> {
        return playlistDao.getItemsForPlaylist(playlistId)
    }

    suspend fun createPlaylist(name: String, description: String? = null): Playlist {
        val playlist = Playlist(name = name, description = description)
        playlistDao.insertPlaylist(playlist)
        return playlist
    }

    suspend fun updatePlaylist(playlist: Playlist) {
        playlistDao.updatePlaylist(playlist.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deletePlaylist(playlistId: String) {
        playlistDao.deletePlaylistById(playlistId)
    }

    suspend fun addItemToPlaylist(
        playlistId: String,
        audioFilePath: String,
        title: String,
        artist: String? = null,
        duration: Long = 0L
    ): PlaylistItem {
        val position = playlistDao.getNextPosition(playlistId)
        val item = PlaylistItem(
            playlistId = playlistId,
            audioFilePath = audioFilePath,
            title = title,
            artist = artist,
            duration = duration,
            position = position
        )
        playlistDao.insertItem(item)
        playlistDao.updatePlaylistTimestamp(playlistId)
        return item
    }

    suspend fun removeItemFromPlaylist(itemId: String) {
        val item = playlistDao.getItemById(itemId)
        if (item != null) {
            playlistDao.deleteItemById(itemId)
            playlistDao.updatePlaylistTimestamp(item.playlistId)
        }
    }

    suspend fun reorderItems(playlistId: String, items: List<PlaylistItem>) {
        val updatedItems = items.mapIndexed { index, item ->
            item.copy(position = index)
        }
        playlistDao.updateItems(updatedItems)
        playlistDao.updatePlaylistTimestamp(playlistId)
    }

    suspend fun moveItem(playlistId: String, fromIndex: Int, toIndex: Int) {
        val itemsFlow = playlistDao.getItemsForPlaylist(playlistId)
        // This will be handled in the ViewModel with the current list state
    }

    suspend fun updateItem(item: PlaylistItem) {
        playlistDao.updateItem(item)
        playlistDao.updatePlaylistTimestamp(item.playlistId)
    }
}
