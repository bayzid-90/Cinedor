package com.example.ui.components

/** The five Fan Cards and what each one really gives. [wire] is how Firebase and the Admin app write it. */
enum class Plan(val wire: String, val label: String, val quality: Int, val downloads: Int, val phones: Int) {
    FREE("free", "Free", 0, 1, 0),
    BASIC("basic", "Basic", 1440, 2, 1),
    PRO("pro", "Pro", Int.MAX_VALUE, 3, 2),
    PRO_MAX("promax", "Pro Max", Int.MAX_VALUE, 5, 4),
    LIFETIME("lifetime", "Lifetime", Int.MAX_VALUE, 5, 4);

    companion object {
        /** Codes made before there were plans opened everything: they count as Pro. */
        fun of(wire: String?): Plan = entries.firstOrNull { it.wire == wire && it != FREE } ?: PRO
        val paid get() = entries.filter { it != FREE }
    }
}
