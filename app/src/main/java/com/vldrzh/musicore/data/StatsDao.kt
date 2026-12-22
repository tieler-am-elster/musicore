package com.vldrzh.musicore.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction

/** Everything the statistics screen shows, and the logs behind part of it. */
@Dao
interface StatsDao {
    // ---- The library as it is now

    @Query("SELECT COUNT(*) FROM tracks")
    suspend fun songCount(): Int

    @Query("SELECT COUNT(DISTINCT artistId) FROM tracks")
    suspend fun artistCount(): Int

    @Query("SELECT COUNT(DISTINCT albumId) FROM tracks WHERE albumId IS NOT NULL")
    suspend fun albumCount(): Int

    @Query("SELECT COUNT(*) FROM playlists")
    suspend fun playlistCount(): Int

    @Query("SELECT COUNT(*) FROM track_profiles")
    suspend fun scoredCount(): Int

    @Query(
        """SELECT g.name AS label, COUNT(*) AS n FROM track_tags tt JOIN tags g ON g.id = tt.tagId
        WHERE g.kind = :kind GROUP BY g.id ORDER BY n DESC, g.name COLLATE NOCASE LIMIT :limit""",
    )
    suspend fun topTags(kind: String, limit: Int): List<LabelCount>

    @Query("SELECT COUNT(DISTINCT tt.trackId) FROM track_tags tt JOIN tags g ON g.id = tt.tagId WHERE g.kind = :kind")
    suspend fun taggedCount(kind: String): Int

    @Query("SELECT energy AS value, COUNT(*) AS n FROM track_profiles GROUP BY energy")
    suspend fun energySpread(): List<ScoreCount>

    @Query("SELECT tempo AS value, COUNT(*) AS n FROM track_profiles GROUP BY tempo")
    suspend fun tempoSpread(): List<ScoreCount>

    @Query("SELECT complexity AS value, COUNT(*) AS n FROM track_profiles GROUP BY complexity")
    suspend fun complexitySpread(): List<ScoreCount>

    @Query(
        """SELECT a.name AS label, COUNT(*) AS n FROM tracks t JOIN artists a ON a.id = t.artistId
        GROUP BY a.id ORDER BY n DESC, a.name COLLATE NOCASE LIMIT :limit""",
    )
    suspend fun topArtists(limit: Int): List<LabelCount>

    @Query(
        """SELECT al.title AS label, COUNT(*) AS n, a.name AS sublabel FROM tracks t
        JOIN albums al ON al.id = t.albumId JOIN artists a ON a.id = al.artistId
        GROUP BY al.id ORDER BY n DESC, al.title COLLATE NOCASE LIMIT :limit""",
    )
    suspend fun topAlbums(limit: Int): List<LabelCount>

    @Query(
        """SELECT p.name AS label, COUNT(pt.trackId) AS n FROM playlists p LEFT JOIN playlist_tracks pt ON pt.playlistId = p.id
        GROUP BY p.id ORDER BY n DESC, p.name COLLATE NOCASE LIMIT :limit""",
    )
    suspend fun biggestPlaylists(limit: Int): List<LabelCount>

    /** Structure collections, by the songs of the artists and albums placed in them. */
    @Query(
        """SELECT c.name AS label, COUNT(DISTINCT t.id) AS n FROM collections c
        JOIN collection_categories cc ON cc.collectionId = c.id
        JOIN collection_entries e ON e.categoryId = cc.id
        JOIN tracks t ON (e.albumId IS NOT NULL AND t.albumId = e.albumId) OR (e.albumId IS NULL AND t.artistId = e.artistId)
        GROUP BY c.id ORDER BY n DESC, c.name COLLATE NOCASE LIMIT :limit""",
    )
    suspend fun biggestCollections(limit: Int): List<LabelCount>

    // ---- Growth

    @Query(
        """SELECT CASE WHEN addedAt > 0 THEN strftime('%Y-%m', addedAt / 1000, 'unixepoch', 'localtime') ELSE '' END AS month,
        COUNT(*) AS n FROM track_added GROUP BY month ORDER BY month""",
    )
    suspend fun addedByMonth(): List<MonthCount>

    // ---- AI spend

    @Query("SELECT COALESCE(SUM(usd), 0.0) FROM ai_spend")
    suspend fun totalSpend(): Double

    @Query("SELECT COUNT(*) FROM ai_spend")
    suspend fun requestCount(): Int

    @Query("SELECT MIN(at) FROM ai_spend")
    suspend fun firstSpendAt(): Long?

    @Query(
        """SELECT strftime('%Y-%m', at / 1000, 'unixepoch', 'localtime') AS month, SUM(usd) AS usd
        FROM ai_spend GROUP BY month ORDER BY month""",
    )
    suspend fun spendByMonth(): List<MonthSpend>

    @Query("SELECT model, COUNT(*) AS n, SUM(usd) AS usd FROM ai_spend GROUP BY model ORDER BY SUM(usd) DESC")
    suspend fun spendByModel(): List<ModelSpend>

    @Insert
    suspend fun insertSpend(entry: AiSpendEntry)

    // ---- Opens

    @Query("SELECT COUNT(*) FROM open_events")
    suspend fun openCount(): Int

    @Query("SELECT COUNT(*) FROM open_events WHERE kind = :kind")
    suspend fun openCount(kind: String): Int

    @Query("SELECT MIN(openedAt) FROM open_events")
    suspend fun firstOpenAt(): Long?

    /** The most opened items of one kind, named as they were last seen. */
    @Query(
        """SELECT COALESCE((SELECT e2.label FROM open_events e2 WHERE e2.kind = e.kind AND e2.key = e.key AND e2.label IS NOT NULL ORDER BY e2.openedAt DESC LIMIT 1), e.key) AS label,
        COUNT(*) AS n,
        (SELECT e2.sublabel FROM open_events e2 WHERE e2.kind = e.kind AND e2.key = e.key AND e2.sublabel IS NOT NULL ORDER BY e2.openedAt DESC LIMIT 1) AS sublabel
        FROM open_events e WHERE e.kind = :kind GROUP BY e.key ORDER BY n DESC, MAX(e.openedAt) DESC LIMIT :limit""",
    )
    suspend fun mostOpened(kind: String, limit: Int): List<LabelCount>

    @Query(
        """SELECT strftime('%Y-%m-%d', openedAt / 1000, 'unixepoch', 'localtime') AS day, COUNT(*) AS n
        FROM open_events WHERE openedAt >= :since GROUP BY day ORDER BY day""",
    )
    suspend fun opensByDay(since: Long): List<DayCount>

    @Insert
    suspend fun insertOpen(event: OpenEvent)

    @Query("SELECT t.title FROM tracks t WHERE t.videoId = :key")
    suspend fun trackTitle(key: String): String?

    @Query("SELECT a.name FROM tracks t JOIN artists a ON a.id = t.artistId WHERE t.videoId = :key")
    suspend fun trackArtist(key: String): String?

    @Query("SELECT title FROM albums WHERE browseId = :key")
    suspend fun albumTitle(key: String): String?

    @Query("SELECT a.name FROM albums al JOIN artists a ON a.id = al.artistId WHERE al.browseId = :key")
    suspend fun albumArtist(key: String): String?

    @Query("SELECT name FROM artists WHERE channelId = :key")
    suspend fun artistName(key: String): String?

    @Query("SELECT name FROM playlists WHERE youtubeId = :key")
    suspend fun playlistName(key: String): String?

    /** Logs one open, naming the item from the library when it is there. */
    @Transaction
    suspend fun logOpen(kind: String, key: String, at: Long) {
        val (label, sublabel) = when (kind) {
            OpenKind.TRACK -> trackTitle(key) to trackArtist(key)
            OpenKind.ALBUM -> albumTitle(key) to albumArtist(key)
            OpenKind.ARTIST -> artistName(key) to null
            else -> playlistName(key) to null
        }
        insertOpen(OpenEvent(kind = kind, key = key, label = label, sublabel = sublabel, openedAt = at))
    }
}
