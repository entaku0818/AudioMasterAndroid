package com.example.myapplication.data

import androidx.room.Embedded
import androidx.room.Relation

data class PlaylistWithItems(
    @Embedded
    val playlist: Playlist,
    @Relation(
        parentColumn = "id",
        entityColumn = "playlistId"
    )
    val items: List<PlaylistItem>
) {
    val sortedItems: List<PlaylistItem>
        get() = items.sortedBy { it.position }

    val totalDuration: Long
        get() = items.sumOf { it.duration }

    val itemCount: Int
        get() = items.size
}
