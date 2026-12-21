package com.jarvis.assistant.engine

/** Default spending categories and the words people use for them. */
object Categories {
    val defaults = listOf(
        "Family", "Petrol", "Food", "Medicines", "Motorcycle", "Travel",
        "Entertainment", "Savings", "Investments", "Other",
    )

    private val synonyms: Map<String, List<String>> = mapOf(
        "Petrol" to listOf("petrol", "fuel", "diesel", "gas station", "पेट्रोल", "ಪೆಟ್ರೋಲ್"),
        "Food" to listOf("food", "lunch", "dinner", "breakfast", "snacks", "groceries", "grocery", "restaurant", "swiggy", "zomato", "tea", "coffee", "खाना", "ಊಟ"),
        "Medicines" to listOf("medicine", "medicines", "medical", "pharmacy", "tablets", "doctor", "insulin", "दवा", "ಔಷಧ"),
        "Motorcycle" to listOf("motorcycle", "bike", "bike service", "service", "tyre", "helmet", "spare parts"),
        "Travel" to listOf("travel", "bus", "train", "cab", "taxi", "uber", "ola", "auto", "metro", "flight", "trip", "toll"),
        "Entertainment" to listOf("entertainment", "movie", "movies", "netflix", "concert", "games", "subscription"),
        "Family" to listOf("family", "home", "household", "parents", "kids", "rent", "परिवार"),
        "Savings" to listOf("savings", "saving", "rd", "fd"),
        "Investments" to listOf("investment", "investments", "sip", "mutual fund", "mutual funds", "stocks", "shares"),
    )

    /**
     * Maps a spoken word or phrase to one of [available] categories, or null.
     * Custom categories match by name; built-in ones also match by synonym.
     */
    fun match(phrase: String?, available: List<String> = defaults): String? {
        if (phrase.isNullOrBlank()) return null
        val p = phrase.lowercase().trim()
        available.firstOrNull { it.lowercase() == p }?.let { return it }
        available.firstOrNull { Regex("\\b${Regex.escape(it.lowercase())}\\b").containsMatchIn(p) }?.let { return it }
        // Longest synonym first so "bike service" beats "service".
        val hits = synonyms.flatMap { (cat, words) -> words.map { it to cat } }
            .filter { (w, _) -> Regex("(?<![\\p{L}])${Regex.escape(w)}(?![\\p{L}])").containsMatchIn(p) }
            .sortedByDescending { it.first.length }
        for ((_, cat) in hits) {
            available.firstOrNull { it.equals(cat, ignoreCase = true) }?.let { return it }
        }
        return null
    }

    /** True if the text mentions any known category word. */
    fun mentions(text: String, available: List<String> = defaults): Boolean = match(text, available) != null
}
