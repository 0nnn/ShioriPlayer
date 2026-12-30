package com.asahi.shiori.ui.components

import com.asahi.shiori.ui.strings.ShioriLanguage
import com.asahi.shiori.ui.strings.resolveShioriStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShioriIconsTest {

    @Test
    fun allInlinedIconsParseWithoutError() {
        val allIcons = listOf(
            ShioriIcons.ShioriMark,
            ShioriIcons.LibraryMusic,
            ShioriIcons.PlaylistPlay,
            ShioriIcons.ViewSidebar,
            ShioriIcons.Album,
            ShioriIcons.ExpandMore,
            ShioriIcons.History,
            ShioriIcons.MusicNote,
            ShioriIcons.DeleteOutline,
            ShioriIcons.MoreHoriz,
            ShioriIcons.AutoAwesome,
            ShioriIcons.Mic,
            ShioriIcons.Translate,
            ShioriIcons.PlaylistAdd,
            ShioriIcons.Image,
            ShioriIcons.Timer,
            ShioriIcons.ContentCopy,
            ShioriIcons.Visibility,
            ShioriIcons.VisibilityOff,
            ShioriIcons.Play,
            ShioriIcons.Pause,
            ShioriIcons.SkipNext,
            ShioriIcons.SkipPrevious,
            ShioriIcons.Shuffle,
            ShioriIcons.Repeat,
            ShioriIcons.RepeatOne,
            ShioriIcons.Favorite,
            ShioriIcons.FavoriteBorder,
            ShioriIcons.Star,
            ShioriIcons.StarBorder,
            ShioriIcons.Person,
            ShioriIcons.Settings,
            ShioriIcons.Search,
            ShioriIcons.Close,
            ShioriIcons.Add,
            ShioriIcons.Refresh,
            ShioriIcons.ArrowBack,
            ShioriIcons.ChevronRight,
            ShioriIcons.Folder,
            ShioriIcons.QueueMusic,
            ShioriIcons.Lyrics,
            ShioriIcons.VolumeUp,
            ShioriIcons.VolumeOff,
            ShioriIcons.Devices,
            ShioriIcons.Check,
            ShioriIcons.Sort,
            ShioriIcons.Edit,
            ShioriIcons.MoreVert,
            ShioriIcons.AccountCircle,
            ShioriIcons.Back,
            ShioriIcons.ActionNext,
            ShioriIcons.ButtonPlay,
            ShioriIcons.ButtonShuffle,
            ShioriIcons.TipsMinus,
            ShioriIcons.TipsPlus,
            ShioriIcons.PlaylistPlaceholderNew,
            ShioriIcons.PlaylistPlaceholderDefault,
            ShioriIcons.Info,
            ShioriIcons.Share,
            ShioriNowPlayingIcons.Play,
            ShioriNowPlayingIcons.Pause,
            ShioriNowPlayingIcons.Rewind,
            ShioriNowPlayingIcons.FastForward,
            ShioriNowPlayingIcons.MiniPlay,
            ShioriNowPlayingIcons.MiniPause,
            ShioriNowPlayingIcons.MiniFastForward,
            ShioriNowPlayingIcons.Lyrics,
            ShioriNowPlayingIcons.LyricsOn,
            ShioriNowPlayingIcons.Queue,
            ShioriNowPlayingIcons.QueueOn,
            ShioriNowPlayingIcons.Shuffle,
            ShioriNowPlayingIcons.Repeat,
            ShioriNowPlayingIcons.RepeatOne,
            ShioriNowPlayingIcons.Favorite,
            ShioriNowPlayingIcons.Favorited,
            ShioriNowPlayingIcons.More,
            ShioriNowPlayingIcons.AirPlay,
            ShioriNowPlayingIcons.Earphone,
            ShioriNowPlayingIcons.VolumeLow,
            ShioriNowPlayingIcons.VolumeFull,
            ShioriNowPlayingIcons.QualityLossless,
            ShioriNowPlayingIcons.DolbyAtmos,
            ShioriNowPlayingIcons.Fullscreen,
            ShioriNowPlayingIcons.FullscreenExit
        )
        for (icon in allIcons) {
            assertTrue("${icon.name} should contain vector nodes", icon.root.size > 0)
        }
    }

    @Test
    fun stringsResolveAcrossAllSupportedLocales() {
        assertEquals("栞联", resolveShioriStrings(ShioriLanguage.ZH_CN).navConnect)
        assertEquals("栞聯", resolveShioriStrings(ShioriLanguage.ZH_TW).navConnect)
        assertEquals("ホーム", resolveShioriStrings(ShioriLanguage.JA).navHome)
        assertEquals("Home", resolveShioriStrings(ShioriLanguage.EN).navHome)
        assertEquals("主页", resolveShioriStrings(ShioriLanguage.AUTO, "zh-CN").navHome)
        assertEquals("首頁", resolveShioriStrings(ShioriLanguage.AUTO, "zh-Hant-TW").navHome)
        assertEquals("ホーム", resolveShioriStrings(ShioriLanguage.AUTO, "ja-JP").navHome)
        assertEquals("Home", resolveShioriStrings(ShioriLanguage.AUTO, "en-US").navHome)
    }
}
