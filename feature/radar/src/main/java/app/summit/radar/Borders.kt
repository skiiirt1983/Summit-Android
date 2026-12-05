package app.summit.radar

import android.content.Context

/**
 * Country and province/state border lines (Natural Earth, public domain; clipped to North America and simplified), as lists of
 * lon,lat pairs. International borders are drawn dashed, provincial and state borders dotted.
 */
object Borders {
    class Lines(val international: List<FloatArray>, val provincial: List<FloatArray>)

    private var cached: Lines? = null

    fun load(ctx: Context): Lines = cached ?: Lines(read(ctx, "borders_international.txt"), read(ctx, "borders_provincial.txt")).also { cached = it }

    private fun read(ctx: Context, name: String): List<FloatArray> =
        ctx.assets.open(name).bufferedReader().useLines { seq ->
            seq.filter { it.isNotBlank() }.map { line ->
                val parts = line.trim().split(' ')
                val a = FloatArray(parts.size * 2)
                parts.forEachIndexed { i, p ->
                    val c = p.indexOf(',')
                    a[i * 2] = p.substring(0, c).toFloat()
                    a[i * 2 + 1] = p.substring(c + 1).toFloat()
                }
                a
            }.toList()
        }

    /** The lines that touch the box [lat0, lon0, lat1, lon1], as 0..1 coordinates across and down the picture. */
    fun fit(lines: List<FloatArray>, box: DoubleArray): List<FloatArray> {
        val w = box[3] - box[1]; val h = box[2] - box[0]
        val out = ArrayList<FloatArray>()
        for (l in lines) {
            var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
            for (i in l.indices step 2) { minX = minOf(minX, l[i]); maxX = maxOf(maxX, l[i]); minY = minOf(minY, l[i + 1]); maxY = maxOf(maxY, l[i + 1]) }
            if (maxX < box[1] || minX > box[3] || maxY < box[0] || minY > box[2]) continue
            val a = FloatArray(l.size)
            for (i in l.indices step 2) {
                a[i] = ((l[i] - box[1]) / w).toFloat()
                a[i + 1] = ((box[2] - l[i + 1]) / h).toFloat()
            }
            out += a
        }
        return out
    }
}
