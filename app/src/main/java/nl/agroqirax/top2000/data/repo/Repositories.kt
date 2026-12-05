package nl.agroqirax.top2000.data.repo

import nl.agroqirax.top2000.data.AppClock
import nl.agroqirax.top2000.data.db.AppDatabase
import nl.agroqirax.top2000.data.db.FavoriteEntity

class FavoritesRepository(private val db: AppDatabase, private val clock: AppClock) {
    fun observeIds() = db.favorites().observeIds()
    fun observeIsFavorite(trackId: String) = db.favorites().observeIsFavorite(trackId)
    fun favoritesIn(year: Int) = db.favorites().favoritesIn(year)

    suspend fun setFavorite(trackId: String, favorite: Boolean) {
        if (favorite) {
            db.favorites().insert(FavoriteEntity(trackId = trackId, addedAt = clock.now()))
        } else {
            db.favorites().delete(trackId)
        }
    }

    suspend fun toggle(trackId: String, currentlyFavorite: Boolean) = setFavorite(trackId, !currentlyFavorite)

    /** Adds [trackIds] as favourites; returns how many weren't favourites yet. */
    suspend fun addAll(trackIds: Collection<String>, source: String): Int {
        val now = clock.now()
        return db.favorites().insertAll(trackIds.map { FavoriteEntity(trackId = it, addedAt = now, source = source) }).count { it != -1L }
    }
}
