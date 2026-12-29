package ir.neo.util

fun wildcardMatch(
    pattern: String,
    input: String,
): Boolean {
    if (pattern.isEmpty()) return true
    val p = pattern.lowercase()
    val s = input.lowercase()
    val parts = p.split('*').filter { it.isNotEmpty() }
    if (parts.isEmpty()) return true
    var searchFrom = 0
    for (part in parts) {
        val idx = s.indexOf(part, startIndex = searchFrom)
        if (idx < 0) return false
        searchFrom = idx + part.length
    }
    return true
}
