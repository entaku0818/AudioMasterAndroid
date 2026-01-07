package com.example.myapplication.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "playlist_items",
    foreignKeys = [
        ForeignKey(
            entity = Playlist::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["playlistId"])]
)
data class PlaylistItem(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val playlistId: String,
    val audioFilePath: String,
    val title: String,
    val artist: String? = null,
    val duration: Long = 0L, // in milliseconds
    val position: Int, // order in playlist
    val addedAt: Long = System.currentTimeMillis()
)
