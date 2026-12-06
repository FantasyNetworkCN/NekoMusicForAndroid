package com.neko.music.data.manager

import com.neko.music.data.api.TogetherPlaylist
import com.neko.music.data.api.TogetherPlaylistItem
import com.neko.music.data.api.TogetherTrack
import com.neko.music.data.model.Music
import org.junit.Assert.assertEquals
import org.junit.Test

class TogetherQueueAppendTest {
    @Test
    fun `保留歌曲顺序并跳过已有歌曲 重复歌曲和不可播放歌曲`() {
        val playlist = roomPlaylist(1..2)
        val tracks = listOf(
            music(2),
            music(6),
            music(-1),
            music(5, playable = false),
            music(3),
            music(6),
            music(4),
        )

        assertEquals(listOf(6, 3, 4), playlist.appendableTrackIds(tracks))
    }

    @Test
    fun `仅追加房间剩余容量内的歌曲`() {
        val playlist = roomPlaylist(1..198)
        val tracks = listOf(music(1), music(202), music(202), music(201), music(203))

        assertEquals(listOf(202, 201), playlist.appendableTrackIds(tracks))
    }

    @Test
    fun `房间播放列表已满时不追加歌曲`() {
        assertEquals(emptyList<Int>(), roomPlaylist(1..200).appendableTrackIds(listOf(music(201))))
    }

    private fun roomPlaylist(ids: IntRange) = TogetherPlaylist(
        items = ids.map { TogetherPlaylistItem(entryId = "q_$it", track = TogetherTrack(id = it)) },
    )

    private fun music(id: Int, playable: Boolean = true) = Music(
        id = id,
        title = "",
        artist = "",
        album = "",
        duration = 0,
        playable = playable,
    )
}
