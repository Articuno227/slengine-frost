package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.BrawlerCatalog

enum class ComfortChoice { COMFORTABLE, LESS_COMFORTABLE, CLEAR }

/** A history action changes only the selected known brawler, never the grade of past drafts. */
internal data class ComfortLists(val comfortable: Set<String>, val lessComfortable: Set<String>) {
    fun choose(rawKey: String, choice: ComfortChoice): ComfortLists {
        val key = BrawlerCatalog.info(rawKey)?.key ?: return this
        val comfort = comfortable.filterNot { BrawlerCatalog.canonicalKey(it) == key }.toSet()
        val less = lessComfortable.filterNot { BrawlerCatalog.canonicalKey(it) == key }.toSet()
        return ComfortLists(
            if (choice == ComfortChoice.COMFORTABLE) comfort + key else comfort,
            if (choice == ComfortChoice.LESS_COMFORTABLE) less + key else less,
        )
    }
}
