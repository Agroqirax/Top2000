package nl.agroqirax.top2000.ui.importer

import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.ExperimentalCoroutinesApi
import nl.agroqirax.top2000.data.db.SearchRow
import nl.agroqirax.top2000.ui.components.notYetFavorites
import nl.agroqirax.top2000.ui.components.ListedSong
import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.core.importer.ImportedSong
import nl.agroqirax.top2000.core.importer.MatchCandidate
import nl.agroqirax.top2000.core.importer.MatchQuality
import nl.agroqirax.top2000.core.importer.PlaylistTable
import nl.agroqirax.top2000.core.importer.TrackMatcher
import nl.agroqirax.top2000.core.text.TextNormalizer
import nl.agroqirax.top2000.data.repo.FavoritesRepository

enum class ImportStep { CHOOSE, COLUMNS, MATCHING, REVIEW }

data class ImportState(
    val step: ImportStep = ImportStep.CHOOSE,
    val source: String? = null,
    val table: PlaylistTable? = null,
    val columns: PlaylistTable.Columns? = null,
    /** String resource of the last problem, shown on the first step. */
    val error: Int? = null,
)

/** The imported songs held against the latest edition's list ([year]), as on a vote list. */
data class ImportReview(val year: Int? = null, val songs: List<ListedSong> = emptyList())

/**
 * Turns a playlist export into favourites: each song in it that's surely a Top 2000 song can be
 * liked, or all at once. Songs it isn't sure about count as not found: a guess was nearly always
 * another song (a title taken for an artist, a namesake).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ImportViewModel(private val app: Application, container: AppContainer, shared: Uri? = null) : ViewModel() {
    private val db = container.db
    private val favorites = FavoritesRepository(db, container.clock)
    private val _state = MutableStateFlow(ImportState())
    val state: StateFlow<ImportState> = _state

    /** Each imported song, in the playlist's order, with the Top 2000 song it is. */
    private val matches = MutableStateFlow<List<Pair<ImportedSong, String?>>>(emptyList())

    val review: StateFlow<ImportReview> = db.editions().observeLatest().map { it?.year }.distinctUntilChanged()
        .flatMapLatest { year -> if (year == null) flowOf(ImportReview()) else combine(matches, db.tracks().searchRows(year)) { m, rows ->
            val byId = rows.associateBy { it.trackId }
            ImportReview(year, m.map { (song, id) -> ListedSong(song.artist, song.title, null, id?.let(byId::get)) })
        } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ImportReview())

    init {
        shared?.let(::loadFile)
    }

    fun loadFile(uri: Uri) = viewModelScope.launch {
        try {
            val (name, text) = withContext(Dispatchers.IO) { read(uri) }
            val table = withContext(Dispatchers.Default) { PlaylistTable.read(text) }
            if (table.rows.isEmpty()) return@launch fail(R.string.import_error_empty)
            val detected = table.detected
            if (detected != null) {
                _state.update { it.copy(source = name, table = table, columns = detected) }
                match(table.songs(detected))
            } else {
                val guess = PlaylistTable.Columns(title = 0, artist = if (table.columnCount > 1) 1 else 0, hasHeader = false)
                _state.update { ImportState(step = ImportStep.COLUMNS, source = name, table = table, columns = guess) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Reading $uri failed", e)
            fail(R.string.import_error_read)
        }
    }

    fun setColumns(columns: PlaylistTable.Columns) = _state.update { it.copy(columns = columns) }

    fun confirmColumns() {
        val s = _state.value
        val table = s.table ?: return
        val columns = s.columns ?: return
        viewModelScope.launch { match(table.songs(columns)) }
    }

    fun likeAll() = viewModelScope.launch { favorites.addAll(review.value.songs.notYetFavorites(), source = "csv") }

    fun toggleFavorite(row: SearchRow) = viewModelScope.launch { favorites.toggle(row.trackId, row.isFavorite) }

    fun restart() {
        matches.value = emptyList()
        _state.update { ImportState() }
    }

    private suspend fun match(songs: List<ImportedSong>) {
        if (songs.isEmpty()) return fail(R.string.import_error_empty)
        _state.update { it.copy(step = ImportStep.MATCHING, error = null) }
        val rows = db.tracks().matchRows()
        matches.value = withContext(Dispatchers.Default) {
            val matcher = TrackMatcher(rows.map { MatchCandidate(it.id, it.artist, it.title, it.best) })
            // Playlists repeat songs; match each spelling once.
            songs.distinctBy { TextNormalizer.nameKey(it.artist, it.title) }.map { song ->
                val result = matcher.match(song)
                song to result.best?.id?.takeIf { result.quality == MatchQuality.SURE }
            }
        }
        _state.update { it.copy(step = ImportStep.REVIEW) }
    }

    private fun fail(message: Int) = _state.update { ImportState(error = message) }

    private fun read(uri: Uri): Pair<String?, String> {
        val resolver = app.contentResolver
        // Text shared to the app comes as a file of ours, which has no display name.
        val name = if (uri.scheme == "file") {
            app.getString(R.string.share_text_name)
        } else {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }
        val bytes = resolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                require(out.size() <= MAX_BYTES) { "File too large" }
            }
            out.toByteArray()
        } ?: error("Cannot open $uri")
        return name to decode(bytes)
    }

    /** UTF-8 (with or without BOM), UTF-16 with BOM, or Windows-1252 from old Excel versions. */
    private fun decode(bytes: ByteArray): String {
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return String(bytes, Charsets.UTF_16LE).removePrefix("\uFEFF")
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return String(bytes, Charsets.UTF_16BE).removePrefix("\uFEFF")
        val decoder = Charsets.UTF_8.newDecoder()
        return try {
            decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        } catch (_: java.nio.charset.CharacterCodingException) {
            String(bytes, charset("windows-1252"))
        }
    }

    private companion object {
        const val TAG = "Import"
        const val MAX_BYTES = 5 * 1024 * 1024
    }
}
