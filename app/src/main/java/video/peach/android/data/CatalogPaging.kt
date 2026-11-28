package video.peach.android.data

import org.json.JSONArray
import org.json.JSONObject

/** Peach 在 count=1 时返回 has_more:null，必须用 total 推导下一页。 */
object CatalogPaging {
    private val collections = listOf("items", "groups", "rows")

    fun count(payload: JSONObject): Int = collections.firstNotNullOfOrNull { payload.optJSONArray(it)?.length() } ?: 0

    fun next(payload: JSONObject, offset: Int, limit: Int): Int? {
        val received = count(payload)
        if (received == 0) return null
        val end = offset + received
        val hasMore = payload.opt("has_more") as? Boolean
        if (hasMore != null) return if (hasMore) end else null
        val total = (payload.opt("total") as? Number)?.toInt()
        return if (total != null) end.takeIf { it < total } else end.takeIf { received >= limit }
    }

    fun append(previous: JSONObject, incoming: JSONObject): JSONObject {
        val merged = JSONObject()
        val keys = incoming.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            merged.put(k, incoming.get(k))
        }
        for (key in collections) {
            val before = previous.optJSONArray(key) ?: continue
            val after = incoming.optJSONArray(key) ?: continue
            val seen = HashSet<String>(before.length() + after.length())
            val values = JSONArray()
            for (array in listOf(before, after)) for (index in 0 until array.length()) {
                val row = array.get(index)
                val identity = if (row is JSONObject) row.itemIdentity() else row.toString()
                if (seen.add(identity)) values.put(row)
            }
            merged.put(key, values)
        }
        return merged
    }

    fun primaryRows(payload: JSONObject?, page: String): List<JSONObject> {
        if (payload == null) return emptyList()
        val primary = payload.optJSONArray("items")?.objects().orEmpty()
        val list = if (primary.isNotEmpty()) {
            if (page == ApiRoutes.FOLLOW) primary.map { JSONObject(it.toString()).put("_follow", true) } else primary
        } else if (page == ApiRoutes.FOLLOW) {
            payload.optJSONArray("groups")?.objects().orEmpty().flatMap { group ->
                val members = listOfNotNull(group.optJSONObject("primary")) +
                    group.optJSONArray("variants")?.objects().orEmpty() +
                    group.optJSONArray("duplicates")?.objects().orEmpty()
                members.distinctBy { it.text("id") }.map {
                    JSONObject(it.toString()).put("_follow", true).put("_release_key", group.text("release_key"))
                }
            }
        } else {
            payload.optJSONArray("rows")?.objects().orEmpty()
        }
        return list.distinctBy { it.itemIdentity() }
    }

    fun itemKey(row: JSONObject, isIndex: Boolean): String {
        val prefix = if (isIndex) "idx" else "media"
        val id = row.text("id", "entity_id", "release_key", "k", "canonical_name", "name", "code", "path")
        return if (id.isNotBlank()) "$prefix:$id" else "$prefix:${row.hashCode()}"
    }
}
