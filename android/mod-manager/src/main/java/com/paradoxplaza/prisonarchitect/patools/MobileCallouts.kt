package com.paradoxplaza.prisonarchitect.patools

/** Exposes desktop callouts whose vehicle and crew have mobile v49 implementations. */
internal object MobileCallouts {
    private val vehicles = setOf("FireEngine", "RiotVan", "Ambulance", "TroopTruck")
    private val crew = setOf("Fireman", "RiotGuard", "ArmedGuard", "DogHandler", "Paramedic", "Soldier")
    private val identifiers = Regex("[A-Za-z0-9_]+")
    private val words = Regex("""#[^\r\n]*|"[^"]*"|[^\s#"]+""")

    // Read BEGIN/END structurally so fields of a SpriteBank or another object
    // cannot be mistaken for callout fields. Skip a malformed file as a unit.
    private fun visit(source: ByteArray, consume: (Map<String, String>) -> Unit): Boolean {
        val input = words.findAll(source.toString(Charsets.ISO_8859_1))
            .map { it.value }.filterNot { it.startsWith('#') }.iterator()
        var depth = 0
        var fields: MutableMap<String, String>? = null
        while (input.hasNext()) {
            when (val key = input.next()) {
                "BEGIN" -> {
                    if (!input.hasNext()) return false
                    val kind = input.next()
                    if (depth == 0 && kind == "Callout") fields = linkedMapOf()
                    if (fields != null && !(depth == 0 || depth == 1 && kind == "SpriteBank")) {
                        fields["!unsupported"] = kind
                    }
                    depth++
                }
                "END" -> {
                    if (--depth < 0) return false
                    if (depth == 0) {
                        fields?.let(consume)
                        fields = null
                    }
                }
                else -> if (depth == 1 && fields != null) {
                    if (!input.hasNext()) return false
                    val value = input.next()
                    if (value == "BEGIN" || value == "END") return false
                    if (fields.put(key, value.removeSurrounding("\"")) != null) fields["!unsupported"] = key
                }
            }
        }
        return depth == 0
    }

    private val supported = setOf("Name", "Vehicle", "Entity", "Cost", "MaxNumber", "NumEntities")

    fun merge(base: ByteArray, desktop: ByteArray): ByteArray? {
        val candidates = linkedMapOf<String, String>()
        val valid = visit(desktop) { fields ->
            val name = fields["Name"] ?: return@visit
            if (!identifiers.matches(name) || !supported.containsAll(fields.keys) ||
                fields["Vehicle"] !in vehicles || fields["Entity"] !in crew ||
                (fields["NumEntities"]?.toIntOrNull() ?: 0) <= 0 ||
                (fields["MaxNumber"]?.toIntOrNull() ?: 0) <= 0 ||
                ("Cost" in fields && fields["Cost"]?.toIntOrNull() == null)) return@visit
            candidates[name.lowercase()] = buildString {
                appendLine("BEGIN Callout")
                for ((key, value) in fields) appendLine("    $key $value")
                appendLine("END")
            }
        }
        if (!valid || candidates.isEmpty()) return null
        if (!visit(base) { fields -> fields["Name"]?.let { candidates.remove(it.lowercase()) } }) return null
        if (candidates.isEmpty()) return null
        return base + candidates.values.joinToString("\n", prefix = "\n").toByteArray(Charsets.US_ASCII)
    }
}
