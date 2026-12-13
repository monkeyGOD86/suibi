package com.zhaizonghe.suibi.data

import org.json.JSONArray
import org.json.JSONObject

internal object BackupJson {
    private const val VERSION = 1
    private const val FORMAT = "suibi"

    fun encode(notes: List<NoteEntity>): ByteArray {
        val array = JSONArray()
        notes.forEach { note ->
            array.put(JSONObject().apply {
                put("id", note.id)
                put("title", note.title)
                put("body", note.body)
                put("imageNames", JSONArray(note.imageNames))
                put("createdAt", note.createdAt)
                put("updatedAt", note.updatedAt)
                put("pinned", note.pinned)
                put("latitude", note.latitude ?: JSONObject.NULL)
                put("longitude", note.longitude ?: JSONObject.NULL)
                put("placeName", note.placeName ?: JSONObject.NULL)
                put("weatherText", note.weatherText ?: JSONObject.NULL)
                put("weatherCode", note.weatherCode ?: JSONObject.NULL)
                put("temperatureC", note.temperatureC ?: JSONObject.NULL)
                put("humidity", note.humidity ?: JSONObject.NULL)
                put("windSpeed", note.windSpeed ?: JSONObject.NULL)
            })
        }
        return JSONObject().apply {
            put("format", FORMAT)
            put("version", VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("count", notes.size)
            put("notes", array)
        }.toString().toByteArray()
    }

    fun decode(bytes: ByteArray): List<NoteEntity> {
        val root = JSONObject(bytes.decodeToString(throwOnInvalidSequence = true))
        require(root.get("format") == FORMAT && root.get("version") == VERSION)
        require(root.longValue("exportedAt") > 0)
        val array = root.getJSONArray("notes")
        require(root.get("count") == array.length())
        val ids = hashSetOf<Long>()
        return List(array.length()) { index ->
            val obj = array.getJSONObject(index)
            val names = obj.getJSONArray("imageNames")
            val photos = List(names.length()) { names.get(it) as String }
            require(photos.distinct().size == photos.size)
            val note = NoteEntity(
                id = obj.longValue("id"),
                title = obj.get("title") as String,
                body = obj.get("body") as String,
                imageNames = photos,
                createdAt = obj.longValue("createdAt"),
                updatedAt = obj.longValue("updatedAt"),
                pinned = obj.get("pinned") as Boolean,
                latitude = obj.number("latitude"),
                longitude = obj.number("longitude"),
                placeName = obj.string("placeName"),
                weatherText = obj.string("weatherText"),
                weatherCode = obj.integer("weatherCode"),
                temperatureC = obj.number("temperatureC"),
                humidity = obj.integer("humidity"),
                windSpeed = obj.number("windSpeed"),
            )
            require(ids.add(note.id) && note.id > 0 && !note.isBlankNote())
            require(note.createdAt > 0 && note.updatedAt > 0)
            require((note.latitude == null) == (note.longitude == null))
            note.latitude?.let { require(it in -90.0..90.0) }
            note.longitude?.let { require(it in -180.0..180.0) }
            note.humidity?.let { require(it in 0..100) }
            note.windSpeed?.let { require(it >= 0) }
            require(note.fitsRow())
            note
        }
    }

    private fun JSONObject.longValue(key: String): Long {
        val value = get(key)
        require(value is Long || value is Int)
        return (value as Number).toLong()
    }

    private fun JSONObject.string(key: String) = if (get(key) === JSONObject.NULL) null else get(key) as String
    private fun JSONObject.integer(key: String) = if (get(key) === JSONObject.NULL) null else get(key) as Int
    private fun JSONObject.number(key: String): Double? = if (get(key) === JSONObject.NULL) null
        else (get(key) as Number).toDouble().also { require(it.isFinite()) }
}
