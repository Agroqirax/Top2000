package nl.agroqirax.top2000.ui.importer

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
import nl.agroqirax.top2000.core.importer.Csv
import nl.agroqirax.top2000.core.importer.ImportedSong
import nl.agroqirax.top2000.core.importer.MatchCandidate
import nl.agroqirax.top2000.core.importer.MatchQuality
import nl.agroqirax.top2000.core.importer.PlaylistTable
import nl.agroqirax.top2000.core.importer.TrackMatcher
import nl.agroqirax.top2000.core.text.TextNormalizer
import nl.agroqirax.top2000.data.db.MatchRow
import nl.agroqirax.top2000.data.repo.FavoritesRepository

enum class ImportStep { CHOOSE, COLUMNS, MATCHING, REVIEW, DONE }

/** One imported song and what it will become: [chosen] is the track to favourite, or null to skip. */
data class ReviewItem(
    val song: ImportedSong,
    val quality: MatchQuality,
    val candidates: List<MatchRow>,
    val chosen: String?,
    val alreadyFavorite: Boolean,
)

data class ImportState(
    val step: ImportStep = ImportStep.CHOOSE,
    val source: String? = null,
    val table: PlaylistTable? = null,
    val columns: PlaylistTable.Columns? = null,
    val items: List<ReviewItem> = emptyList(),
    val added: Int = 0,
    /** String resource of the last problem, shown on the first step. */
    val error: Int? = null,
) {
    val sure get() = items.filter { it.quality == MatchQuality.SURE }
    val unsure get() = items.filter { it.quality == MatchQuality.UNSURE }
    val missing get() = items.filter { it.quality == MatchQuality.NONE }
    val toAdd: Set<String> get() = items.filter { !it.alreadyFavorite }.mapNotNullTo(LinkedHashSet()) { it.chosen }
}

class ImportViewModel(private val app: Application, container: AppContainer) : ViewModel() {
    private val db = container.db
    private val favorites = FavoritesRepository(db, container.clock)
    private val _state = MutableStateFlow(ImportState())
    val state: StateFlow<ImportState> = _state

    fun loadFile(uri: Uri) = viewModelScope.launch {
        try {
            val (name, text) = withContext(Dispatchers.IO) { read(uri) }
            val table = withContext(Dispatchers.Default) { PlaylistTable(Csv.parse(text)) }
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

    fun matchPasted(text: String) = viewModelScope.launch {
        val songs = PlaylistTable.parseLines(text)
        if (songs.isEmpty()) fail(R.string.import_error_empty) else {
            _state.update { it.copy(source = null) }
            match(songs)
        }
    }

    fun choose(index: Int, trackId: String?) = _state.update { s ->
        s.copy(items = s.items.mapIndexed { i, item -> if (i == index) item.copy(chosen = trackId) else item })
    }

    fun addChosen() = viewModelScope.launch {
        val added = favorites.addAll(_state.value.toAdd, source = "csv")
        _state.update { it.copy(step = ImportStep.DONE, added = added) }
    }

    fun restart() = _state.update { ImportState() }

    private suspend fun match(songs: List<ImportedSong>) {
        if (songs.isEmpty()) return fail(R.string.import_error_empty)
        _state.update { it.copy(step = ImportStep.MATCHING, error = null) }
        val rows = db.tracks().matchRows()
        val favoriteIds = db.favorites().ids().toSet()
        val items = withContext(Dispatchers.Default) {
            val byId = rows.associateBy { it.id }
            val matcher = TrackMatcher(rows.map { MatchCandidate(it.id, it.artist, it.title, it.best) })
            // Playlists repeat songs; match each spelling once.
            songs.distinctBy { TextNormalizer.nameKey(it.artist, it.title) }.map { song ->
                val result = matcher.match(song)
                val candidates = result.candidates.mapNotNull { byId[it.id] }
                val chosen = if (result.quality == MatchQuality.SURE) candidates.firstOrNull()?.id else null
                ReviewItem(song, result.quality, candidates, chosen, alreadyFavorite = chosen != null && chosen in favoriteIds)
            }.sortedBy { it.quality.ordinal }
        }
        _state.update { it.copy(step = ImportStep.REVIEW, items = items) }
    }

    private fun fail(message: Int) = _state.update { ImportState(error = message) }

    private fun read(uri: Uri): Pair<String?, String> {
        val resolver = app.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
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
