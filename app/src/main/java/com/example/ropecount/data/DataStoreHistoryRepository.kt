package com.example.ropecount.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ropecount.domain.HistoryRepository
import com.example.ropecount.domain.SessionRecord
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

private val Context.historyDataStore by preferencesDataStore(name = "rope_count_history")

/** 用 DataStore Preferences 保存最近 50 条训练记录，JSON 数组格式。 */
class DataStoreHistoryRepository(private val context: Context) : HistoryRepository {

    private val sessionsKey = stringPreferencesKey("sessions_json")

    override suspend fun save(record: SessionRecord) {
        val all = list().toMutableList()
        all.add(0, record)
        context.historyDataStore.edit { preferences ->
            preferences[sessionsKey] = encode(all.take(MAX_RECORDS))
        }
    }

    override suspend fun list(): List<SessionRecord> {
        val raw = context.historyDataStore.data.first()[sessionsKey] ?: return emptyList()
        return try {
            decode(JSONArray(raw))
        } catch (e: Exception) {
            emptyList()
        }
    }

    override suspend fun clear() {
        context.historyDataStore.edit { it.remove(sessionsKey) }
    }

    private fun encode(records: List<SessionRecord>): String {
        val array = JSONArray()
        records.forEach { record ->
            array.put(
                JSONObject()
                    .put("id", record.id)
                    .put("timestampMs", record.timestampMs)
                    .put("count", record.count)
                    .put("ropeTurns", record.ropeTurns)
                    .put("durationMs", record.durationMs)
                    .put("avgSpeed", record.avgSpeed)
                    .put("calories", record.calories)
                    .put("formScore", record.formScore)
                    .put("formAdvice", record.formAdvice)
            )
        }
        return array.toString()
    }

    private fun decode(array: JSONArray): List<SessionRecord> =
        (0 until array.length()).map { i ->
            val obj = array.getJSONObject(i)
            SessionRecord(
                id = obj.getLong("id"),
                timestampMs = obj.getLong("timestampMs"),
                count = obj.getInt("count"),
                ropeTurns = obj.getInt("ropeTurns"),
                durationMs = obj.getLong("durationMs"),
                avgSpeed = obj.getInt("avgSpeed"),
                calories = obj.getDouble("calories"),
                formScore = obj.getInt("formScore"),
                formAdvice = obj.optString("formAdvice")
            )
        }

    private companion object {
        const val MAX_RECORDS = 50
    }
}
