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
        return if (asc) sorted else sorted.reversed()
    }

    /** Albums: by date = newest cover, by name = folder name, by size = number of items. */
    fun buckets(list: List<Bucket>, by: Int, asc: Boolean): List<Bucket> {
        val sorted = when (by) {
            1 -> list.sortedBy { it.name.lowercase() }
            2 -> list.sortedBy { it.count }
            else -> list.sortedBy { it.cover?.dateMs ?: 0L }
        }
        return if (asc) sorted else sorted.reversed()
    }
}
