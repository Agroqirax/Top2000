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
}
