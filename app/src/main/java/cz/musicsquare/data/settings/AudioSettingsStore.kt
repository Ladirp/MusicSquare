package cz.musicsquare.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.audioDataStore: DataStore<Preferences> by preferencesDataStore(name = "audio_settings")

/** Ukládání ekvalizéru, efektů a vlastních předvoleb (Jetpack DataStore). */
class AudioSettingsStore(context: Context) {

    private val store = context.applicationContext.audioDataStore

    private object Keys {
        val ENABLED = booleanPreferencesKey("eq_enabled")
        val GAINS = stringPreferencesKey("eq_gains")
        val PRESET = stringPreferencesKey("eq_preset")
        val BASS = intPreferencesKey("bass_boost")
        val VIRT = intPreferencesKey("virtualizer")
        val TREBLE = intPreferencesKey("treble")
        val CUSTOM = stringPreferencesKey("custom_presets")
    }

    val state: Flow<AudioEffectsState> = store.data.map { p ->
        AudioEffectsState(
            enabled = p[Keys.ENABLED] ?: true,
            gains = p[Keys.GAINS]?.let(this::parseGains) ?: List(EQ_BAND_FREQUENCIES.size) { 0f },
            presetId = p[Keys.PRESET] ?: BuiltInPresets.FLAT_ID,
            bassBoost = p[Keys.BASS] ?: 0,
            virtualizer = p[Keys.VIRT] ?: 0,
            treble = p[Keys.TREBLE] ?: 0,
            customPresets = p[Keys.CUSTOM]?.let(this::parsePresets) ?: emptyList(),
        )
    }

    suspend fun setEnabled(enabled: Boolean) = store.edit { it[Keys.ENABLED] = enabled }

    /** Ruční změna pásma => předvolba se přepne na "Vlastní". */
    suspend fun setBandGain(index: Int, gainDb: Float) = store.edit { p ->
        val gains = (p[Keys.GAINS]?.let(this::parseGains) ?: List(EQ_BAND_FREQUENCIES.size) { 0f }).toMutableList()
        if (index in gains.indices) gains[index] = gainDb.coerceIn(-EQ_MAX_DB, EQ_MAX_DB)
        p[Keys.GAINS] = gains.joinToString(",")
        p[Keys.PRESET] = BuiltInPresets.CUSTOM_ID
    }

    suspend fun applyPreset(preset: EqPreset) = store.edit { p ->
        p[Keys.GAINS] = preset.gains.joinToString(",")
        p[Keys.PRESET] = preset.id
    }

    suspend fun setBassBoost(strength: Int) = store.edit { it[Keys.BASS] = strength.coerceIn(0, 1000) }

    suspend fun setTreble(strength: Int) = store.edit { it[Keys.TREBLE] = strength.coerceIn(0, 1000) }

    suspend fun setVirtualizer(strength: Int) = store.edit { it[Keys.VIRT] = strength.coerceIn(0, 1000) }

    suspend fun saveCustomPreset(name: String, gains: List<Float>) = store.edit { p ->
        val list = (p[Keys.CUSTOM]?.let(this::parsePresets) ?: emptyList()).toMutableList()
        val preset = EqPreset("user_" + UUID.randomUUID().toString().take(8), name.trim(), gains, false)
        list += preset
        p[Keys.CUSTOM] = serializePresets(list)
        p[Keys.PRESET] = preset.id
    }

    suspend fun renameCustomPreset(id: String, newName: String) = store.edit { p ->
        val list = (p[Keys.CUSTOM]?.let(this::parsePresets) ?: emptyList())
            .map { if (it.id == id) it.copy(name = newName.trim()) else it }
        p[Keys.CUSTOM] = serializePresets(list)
    }

    suspend fun deleteCustomPreset(id: String) = store.edit { p ->
        val list = (p[Keys.CUSTOM]?.let(this::parsePresets) ?: emptyList()).filterNot { it.id == id }
        p[Keys.CUSTOM] = serializePresets(list)
        if (p[Keys.PRESET] == id) p[Keys.PRESET] = BuiltInPresets.CUSTOM_ID
    }

    suspend fun restoreState(s: AudioEffectsState) = store.edit { p ->
        p[Keys.ENABLED] = s.enabled
        val gains = if (s.gains.size == EQ_BAND_FREQUENCIES.size) s.gains else List(EQ_BAND_FREQUENCIES.size) { 0f }
        p[Keys.GAINS] = gains.joinToString(",") { it.coerceIn(-EQ_MAX_DB, EQ_MAX_DB).toString() }
        p[Keys.PRESET] = s.presetId.ifBlank { BuiltInPresets.FLAT_ID }
        p[Keys.BASS] = s.bassBoost.coerceIn(0, 1000)
        p[Keys.VIRT] = s.virtualizer.coerceIn(0, 1000)
        p[Keys.TREBLE] = s.treble.coerceIn(0, 1000)
        p[Keys.CUSTOM] = serializePresets(s.customPresets.filter { it.gains.size == EQ_BAND_FREQUENCIES.size })
    }

    private fun parseGains(s: String): List<Float> {
        val parsed = s.split(',').mapNotNull { it.toFloatOrNull() }
        return if (parsed.size == EQ_BAND_FREQUENCIES.size) parsed else List(EQ_BAND_FREQUENCIES.size) { 0f }
    }

    private fun parsePresets(json: String): List<EqPreset> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val g = o.getJSONArray("gains")
            EqPreset(
                id = o.getString("id"),
                name = o.getString("name"),
                gains = (0 until g.length()).map { g.getDouble(it).toFloat() },
                builtIn = false,
            )
        }.filter { it.gains.size == EQ_BAND_FREQUENCIES.size }
    }.getOrDefault(emptyList())

    private fun serializePresets(list: List<EqPreset>): String {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("gains", JSONArray().apply { p.gains.forEach { put(it.toDouble()) } })
            })
        }
        return arr.toString()
    }
}
