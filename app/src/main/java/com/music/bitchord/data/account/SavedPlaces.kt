package com.music.bitchord.data.account

/** The room left between two neighbours of a list, for songs added there later. */
private const val STEP = 1024.0

/**
 * A place in its list for each of [ids], so that two phones can add to one list
 * without sending all of it again. [known] places stay as they are while their order
 * is still the same; new entries go between their neighbours. A rearranged list is
 * numbered afresh.
 */
internal fun placesFor(ids: List<String>, known: Map<String, Double>): Map<String, Double> {
    val kept = ids.mapNotNull { known[it] }
    val inOrder = kept.zipWithNext().all { (a, b) -> a < b }
    if (!inOrder) return ids.withIndex().associate { (index, id) -> id to index * STEP }
    val places = LinkedHashMap<String, Double>()
    var index = 0
    var before: Double? = null
    while (index < ids.size) {
        val place = known[ids[index]]
        if (place != null) {
            places[ids[index++]] = place
            before = place
            continue
        }
        var end = index
        while (end < ids.size && known[ids[end]] == null) end++
        val count = end - index
        val after = ids.getOrNull(end)?.let(known::get)
        for (step in 1..count) {
            places[ids[index + step - 1]] = when {
                before != null && after != null -> before + (after - before) * step / (count + 1)
                after != null -> after - STEP * (count + 1 - step)
                before != null -> before + STEP * step
                else -> STEP * (step - 1)
            }
        }
        before = places[ids[end - 1]]
        index = end
    }
    // Hundreds of songs put into one gap: no room left between two of them.
    return if (places.values.zipWithNext().all { (a, b) -> a < b }) places else ids.withIndex().associate { (at, id) -> id to at * STEP }
}
