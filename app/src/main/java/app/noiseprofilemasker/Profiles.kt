package app.noiseprofilemasker

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A saved profile: a mix (gains), and for profiles made from a recording, the measured noise spectrum, the
 * suggestion it produced and the recording itself (noise.wav). Stored as files/profiles/<id>/profile.json.
 */
class Profile(
    val id: String,
    val name: String,
    val created: Long,
    val seconds: Int?,
    val source: String?,
    val rmsDbfs: Float?,
    val noise: FloatArray?,
    val suggested: FloatArray?,
    var gains: FloatArray,
)

object Profiles {
    private fun root(ctx: Context) = File(ctx.filesDir, "profiles").apply { mkdirs() }
    fun dir(ctx: Context, id: String) = File(root(ctx), id)
    fun sample(ctx: Context, id: String) = File(dir(ctx, id), "noise.wav")
    fun newId() = System.currentTimeMillis().toString(36)

    fun all(ctx: Context): List<Profile> =
        root(ctx).listFiles()?.mapNotNull { load(ctx, it.name) }?.sortedByDescending { it.created } ?: emptyList()

    fun load(ctx: Context, id: String): Profile? = runCatching {
        val o = JSONObject(File(dir(ctx, id), "profile.json").readText())
        Profile(
            o.getString("id"), o.getString("name"), o.getLong("created"),
            if (o.has("seconds")) o.getInt("seconds") else null,
            o.optString("source").ifEmpty { null },
            if (o.has("rmsDbfs")) o.getDouble("rmsDbfs").toFloat() else null,
            o.optJSONArray("noise")?.floats(), o.optJSONArray("suggested")?.floats(),
            o.getJSONArray("gains").floats(),
        )
    }.getOrNull()

    fun save(ctx: Context, p: Profile) {
        val d = dir(ctx, p.id).apply { mkdirs() }
        val o = JSONObject().apply {
            put("id", p.id); put("name", p.name); put("created", p.created)
            p.seconds?.let { put("seconds", it) }
            p.source?.let { put("source", it) }
            p.rmsDbfs?.let { put("rmsDbfs", it.toDouble()) }
            p.noise?.let { put("noise", it.json()) }
            p.suggested?.let { put("suggested", it.json()) }
            put("gains", p.gains.json())
            put("bands", Bands.CENTRES.fold(JSONArray()) { a, f -> a.put(f) })
        }
        File(d, "profile.json").writeText(o.toString(1))
    }

    fun delete(ctx: Context, id: String) = dir(ctx, id).deleteRecursively()

    private fun JSONArray.floats() = FloatArray(length()) { getDouble(it).toFloat() }
    private fun FloatArray.json() = JSONArray().also { a -> forEach { a.put(it.toDouble()) } }
}
