package com.asahi.shiori.ui.strings

data class PlaybackHistoryStrings(
    val sectionTitle: String,
    val searchNotAsPlaylist: String,
    val historyTitle: String,
    val useHistory: String,
    val ratioThreshold: String,
    val durationThreshold: String,
    val rulesDesc: String,
    val clearHistory: String,
    val clearHistoryConfirm: String,
    val clearedNotice: String
)

internal val ZhCnPlaybackHistoryStrings = PlaybackHistoryStrings(
    sectionTitle = "播放",
    searchNotAsPlaylist = "搜索结果不作为播放列表",
    historyTitle = "听歌历史记录",
    useHistory = "使用听歌历史记录",
    ratioThreshold = "播放比例阈值",
    durationThreshold = "播放时长阈值",
    rulesDesc = "达到任一阈值后，即会记录该歌曲。",
    clearHistory = "清空听歌历史记录",
    clearHistoryConfirm = "确定清空所有听歌历史记录吗？此操作无法撤销。",
    clearedNotice = "已清空听歌历史记录"
)

internal val ZhTwPlaybackHistoryStrings = PlaybackHistoryStrings(
    sectionTitle = "播放",
    searchNotAsPlaylist = "搜尋結果不作為播放清單",
    historyTitle = "聽歌歷史記錄",
    useHistory = "使用聽歌歷史記錄",
    ratioThreshold = "播放比例閾值",
    durationThreshold = "播放時長閾值",
    rulesDesc = "達到任一閾值後，即會記錄該歌曲。",
    clearHistory = "清空聽歌歷史記錄",
    clearHistoryConfirm = "確定清空所有聽歌歷史記錄嗎？此操作無法復原。",
    clearedNotice = "已清空聽歌歷史記錄"
)

internal val JaPlaybackHistoryStrings = PlaybackHistoryStrings(
    sectionTitle = "再生",
    searchNotAsPlaylist = "検索結果を再生キューにしない",
    historyTitle = "再生履歴",
    useHistory = "再生履歴を使用",
    ratioThreshold = "再生割合のしきい値",
    durationThreshold = "再生時間のしきい値",
    rulesDesc = "いずれかのしきい値に達すると履歴に記録されます。",
    clearHistory = "再生履歴を消去",
    clearHistoryConfirm = "すべての再生履歴を消去しますか？この操作は取り消せません。",
    clearedNotice = "再生履歴を消去しました"
)

internal val EnPlaybackHistoryStrings = PlaybackHistoryStrings(
    sectionTitle = "Playback",
    searchNotAsPlaylist = "Do Not Queue Search Results as Playlist",
    historyTitle = "Listening History",
    useHistory = "Use Listening History",
    ratioThreshold = "Playback Ratio Threshold",
    durationThreshold = "Playback Duration Threshold",
    rulesDesc = "A track is recorded once either threshold is reached.",
    clearHistory = "Clear Listening History",
    clearHistoryConfirm = "Clear all listening history records? This cannot be undone.",
    clearedNotice = "Listening history cleared"
)
