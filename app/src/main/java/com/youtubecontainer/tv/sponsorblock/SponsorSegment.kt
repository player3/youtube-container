package com.youtubecontainer.tv.sponsorblock

import org.json.JSONArray
import org.json.JSONObject

data class SponsorSegment(
    val uuid: String,
    val category: String,
    val startTime: Double,
    val endTime: Double,
    val actionType: String = "skip"
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("uuid", uuid)
        put("category", category)
        put("start", startTime)
        put("end", endTime)
        put("actionType", actionType)
    }

    companion object {
        fun listToJson(segments: List<SponsorSegment>): String {
            val arr = JSONArray()
            for (seg in segments) {
                arr.put(seg.toJsonObject())
            }
            return arr.toString()
        }
    }
}
