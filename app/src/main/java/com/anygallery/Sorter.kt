package com.anygallery

/** Sorting for the grid. by: 0 date, 1 name, 2 size. */
object Sorter {
    val names = listOf("Date", "Name", "Size")

    fun items(list: List<MediaItem>, by: Int, asc: Boolean): List<MediaItem> {
        val sorted = when (by) {
            1 -> list.sortedBy { it.name.lowercase() }
            2 -> list.sortedBy { it.size }
            else -> list.sortedBy { it.dateMs }
        }
        // What: newest / biggest first. How: Kotlin's asReversed(), not reversed().
        // Why: reversed() can bind to a Java method that only exists on Android 15+, closing older phones.
        return if (asc) sorted else sorted.asReversed()
    }

    /** Albums: by date = newest cover, by name = folder name, by size = number of items. */
    fun buckets(list: List<Bucket>, by: Int, asc: Boolean): List<Bucket> {
        val sorted = when (by) {
            1 -> list.sortedBy { it.name.lowercase() }
            2 -> list.sortedBy { it.count }
            else -> list.sortedBy { it.cover?.dateMs ?: 0L }
        }
        // What: newest / biggest first. How: Kotlin's asReversed(), not reversed().
        // Why: reversed() can bind to a Java method that only exists on Android 15+, closing older phones.
        return if (asc) sorted else sorted.asReversed()
    }
}
