package com.example.data.eq

import com.example.data.local.EqPresetDao
import com.example.data.local.EqPresetEntity
import com.example.domain.model.BuiltInEqPresets
import com.example.domain.model.EqFilterType
import com.example.domain.model.EqMode
import com.example.domain.model.EqPreset
import com.example.domain.model.EqPresetCategory
import com.example.domain.model.EqSourceFormat
import com.example.domain.model.ParametricFilter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Room-backed repository managing Built-in, Custom, and Imported EQ presets.
 * Handles seeding, duplicate-name disambiguation, rename, duplicate, and deletion.
 */
class EqPresetRepository(
    private val eqPresetDao: EqPresetDao,
) {
    val allPresets: Flow<List<EqPreset>> = eqPresetDao.observeAllPresets().map { entities ->
        entities.map { it.toDomain() }
    }

    suspend fun ensureBuiltInPresetsSeeded() {
        val entities = BuiltInEqPresets.all.mapIndexed { idx, preset ->
            preset.copy(createdAt = idx.toLong(), updatedAt = idx.toLong()).toEntity()
        }
        eqPresetDao.insertAllIgnore(entities)
    }

    suspend fun savePreset(preset: EqPreset, avoidDuplicateName: Boolean = true): EqPreset {
        val existingNames = eqPresetDao.getAllPresetsSnapshot().map { it.name }.toSet()
        val finalName = if (avoidDuplicateName) {
            EqParsingUtils.resolveUniquePresetName(preset.name, existingNames)
        } else {
            preset.name.trim().ifBlank { "EQ Preset" }
        }
        val now = System.currentTimeMillis()
        val saved = preset.copy(
            id = preset.id.ifBlank { "eq_${UUID.randomUUID().toString().replace("-", "").take(12)}" },
            name = finalName,
            createdAt = if (preset.createdAt > 0L) preset.createdAt else now,
            updatedAt = now,
        )
        eqPresetDao.upsertPreset(saved.toEntity())
        return saved
    }

    suspend fun renamePreset(id: String, newName: String): String? {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return null
        val target = eqPresetDao.findById(id) ?: return null
        if (target.category == EqPresetCategory.BUILT_IN.name) return target.name
        val otherNames = eqPresetDao.getAllPresetsSnapshot()
            .filter { it.id != id }
            .map { it.name }
            .toSet()
        val resolved = EqParsingUtils.resolveUniquePresetName(trimmed, otherNames)
        eqPresetDao.renamePreset(id, resolved, System.currentTimeMillis())
        return resolved
    }

    suspend fun duplicatePreset(preset: EqPreset): EqPreset {
        val existingNames = eqPresetDao.getAllPresetsSnapshot().map { it.name }.toSet()
        val newName = EqParsingUtils.resolveUniquePresetName("${preset.name} Copy", existingNames)
        val now = System.currentTimeMillis()
        val targetCategory = if (preset.category == EqPresetCategory.BUILT_IN) {
            EqPresetCategory.CUSTOM
        } else {
            preset.category
        }
        val copy = preset.copy(
            id = "eq_${UUID.randomUUID().toString().replace("-", "").take(12)}",
            name = newName,
            category = targetCategory,
            createdAt = now,
            updatedAt = now,
        )
        eqPresetDao.upsertPreset(copy.toEntity())
        return copy
    }

    suspend fun deletePreset(id: String) {
        val target = eqPresetDao.findById(id) ?: return
        if (target.category == EqPresetCategory.BUILT_IN.name) return
        eqPresetDao.deletePreset(id)
    }

    companion object {
        fun encodeBandsJson(bands: List<Float>): String =
            JSONArray().apply { bands.forEach { put(it.toDouble()) } }.toString()

        fun decodeBandsJson(json: String): List<Float> = try {
            val arr = JSONArray(json)
            List(10) { idx -> arr.optDouble(idx, 0.0).toFloat() }
        } catch (_: Throwable) {
            List(10) { 0f }
        }

        fun encodeFiltersJson(filters: List<ParametricFilter>): String =
            JSONArray().apply {
                filters.forEach { f ->
                    put(
                        JSONObject().apply {
                            put("id", f.id)
                            put("frequencyHz", f.frequencyHz.toDouble())
                            put("gainDb", f.gainDb.toDouble())
                            put("qFactor", f.qFactor.toDouble())
                            put("type", f.type.name)
                            put("enabled", f.enabled)
                        }
                    )
                }
            }.toString()

        fun decodeFiltersJson(json: String): List<ParametricFilter> = try {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val type = EqFilterType.fromToken(obj.optString("type", "PEAKING")) ?: EqFilterType.PEAKING
                    add(
                        ParametricFilter(
                            id = obj.optString("id", "f_$i").ifBlank { "f_$i" },
                            frequencyHz = obj.optDouble("frequencyHz", 1000.0).toFloat(),
                            gainDb = obj.optDouble("gainDb", 0.0).toFloat(),
                            qFactor = obj.optDouble("qFactor", 1.41).toFloat(),
                            type = type,
                            enabled = obj.optBoolean("enabled", true),
                        )
                    )
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }

        fun encodeWarningsJson(warnings: List<String>): String =
            JSONArray().apply { warnings.forEach { put(it) } }.toString()

        fun decodeWarningsJson(json: String): List<String> = try {
            val arr = JSONArray(json)
            List(arr.length()) { idx -> arr.optString(idx) }.filter { it.isNotBlank() }
        } catch (_: Throwable) {
            emptyList()
        }

        fun EqPreset.toEntity(): EqPresetEntity = EqPresetEntity(
            id = id,
            name = name,
            category = category.name,
            mode = mode.name,
            preampDb = preampDb,
            graphicBandsJson = encodeBandsJson(normalizedBands10),
            parametricFiltersJson = encodeFiltersJson(parametricFilters),
            sourceFormat = sourceFormat?.name,
            sourceApp = sourceApp,
            originalBandCount = originalBandCount,
            originalConfigRaw = originalConfigRaw,
            warningsJson = encodeWarningsJson(warnings),
            createdAt = createdAt,
            updatedAt = updatedAt,
        )

        fun EqPresetEntity.toDomain(): EqPreset = EqPreset(
            id = id,
            name = name,
            category = EqPresetCategory.entries.firstOrNull { it.name == category } ?: EqPresetCategory.CUSTOM,
            mode = EqMode.entries.firstOrNull { it.name == mode } ?: EqMode.GRAPHIC,
            preampDb = preampDb,
            graphicBands10 = decodeBandsJson(graphicBandsJson),
            parametricFilters = decodeFiltersJson(parametricFiltersJson),
            sourceFormat = EqSourceFormat.fromStoredName(sourceFormat),
            sourceApp = sourceApp,
            originalBandCount = originalBandCount,
            originalConfigRaw = originalConfigRaw,
            warnings = decodeWarningsJson(warningsJson),
            createdAt = createdAt,
            updatedAt = updatedAt,
        )
    }
}
