package app.pageos.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.pageos.reader.LineSpacing
import app.pageos.reader.PageMargins
import app.pageos.reader.ReaderFont
import app.pageos.reader.ReaderPrefs
import app.pageos.ui.theme.PageTheme
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.readerStore: DataStore<Preferences> by preferencesDataStore("reader_prefs")

/** Global reader settings (spec: not per book). Single source of truth for the Aa sheet, pinch and the engine. */
@Singleton
class ReaderPrefsRepository @Inject constructor(@ApplicationContext context: Context) {
    private val store = context.readerStore

    val prefs: Flow<ReaderPrefs> = store.data.map { it.toPrefs() }.distinctUntilChanged()

    suspend fun update(transform: (ReaderPrefs) -> ReaderPrefs) {
        store.edit { p ->
            val next = transform(p.toPrefs()).let { it.copy(fontScale = ReaderPrefs.clampScale(it.fontScale)) }
            p[FONT] = next.font.name
            p[SCALE] = next.fontScale
            p[LINE] = next.lineSpacing.name
            p[MARGINS] = next.margins.name
            p[JUSTIFY] = next.justify
            p[THEME] = next.theme.name
            if (next.brightness == null) p.remove(BRIGHTNESS) else p[BRIGHTNESS] = next.brightness
        }
    }

    private fun Preferences.toPrefs(): ReaderPrefs {
        val d = ReaderPrefs()
        return ReaderPrefs(
            font = enumOr(this[FONT], d.font),
            fontScale = this[SCALE] ?: d.fontScale,
            lineSpacing = enumOr(this[LINE], d.lineSpacing),
            margins = enumOr(this[MARGINS], d.margins),
            justify = this[JUSTIFY] ?: d.justify,
            theme = enumOr(this[THEME], d.theme),
            brightness = this[BRIGHTNESS],
        )
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default

    private companion object {
        val FONT = stringPreferencesKey("font")
        val SCALE = doublePreferencesKey("font_scale")
        val LINE = stringPreferencesKey("line_spacing")
        val MARGINS = stringPreferencesKey("margins")
        val JUSTIFY = booleanPreferencesKey("justify")
        val THEME = stringPreferencesKey("theme")
        val BRIGHTNESS = floatPreferencesKey("brightness")
    }
}
