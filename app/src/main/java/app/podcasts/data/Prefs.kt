package app.podcasts.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class Prefs(context: Context) {
    private val p = context.getSharedPreferences("reglages", Context.MODE_PRIVATE)

    private val _autoNext = MutableStateFlow(p.getBoolean("enchainer", true))
    val autoNext: StateFlow<Boolean> = _autoNext
    fun setAutoNext(v: Boolean) {
        _autoNext.value = v
        p.edit().putBoolean("enchainer", v).apply()
    }

    private val _speed = MutableStateFlow(p.getFloat("vitesse", 1f))
    val speed: StateFlow<Float> = _speed
    fun setSpeed(v: Float) {
        _speed.value = v
        p.edit().putFloat("vitesse", v).apply()
    }

    /** Durée minimale affichée dans l'écran « Ajouter ». */
    var minMinutes: Int
        get() = p.getInt("duree_min", 10)
        set(v) = p.edit().putInt("duree_min", v).apply()

    /** Date d'ajout (en secondes) du fichier le plus récent déjà vu dans l'écran « Ajouter ». */
    var seenUpTo: Long
        get() = p.getLong("deja_vu", 0)
        set(v) = p.edit().putLong("deja_vu", v).apply()
}
