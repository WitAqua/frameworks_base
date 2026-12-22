/*
 * Copyright (C) 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.qs.panels.shared.model

/** Represents a tile of type [T] associated with a width and a height, in grid cells */
interface SizedTile<T> {
    val tile: T
    val width: Int
    val height: Int
    val isIcon: Boolean
        get() = width == 1
}

data class SizedTileImpl<T>(
    override val tile: T,
    override val width: Int,
    override val height: Int = 1,
) : SizedTile<T>

/** Grid position of a packed tile, in cells. */
data class TilePlacement(val row: Int, val column: Int)

/**
 * Packs tiles into a grid with [columns] columns, in list order.
 *
 * Each tile goes to the first position at or after the previous tile's position where its width x
 * height rectangle fits. With all heights equal to 1 this matches the plain flow layout; taller
 * tiles leave cells below them that later tiles fill.
 */
fun <T> packTiles(tiles: List<SizedTile<T>>, columns: Int): List<TilePlacement> {
    val occupied = mutableListOf<BooleanArray>()
    fun isFree(row: Int, column: Int, width: Int, height: Int): Boolean {
        for (r in row until row + height) {
            if (r >= occupied.size) continue
            for (c in column until column + width) {
                if (occupied[r][c]) return false
            }
        }
        return true
    }

    var scanRow = 0
    var scanColumn = 0
    return tiles.map { tile ->
        check(tile.width <= columns)
        var row = scanRow
        var column = scanColumn
        while (true) {
            if (column + tile.width > columns) {
                row++
                column = 0
                continue
            }
            if (isFree(row, column, tile.width, tile.height)) break
            column++
        }
        while (occupied.size < row + tile.height) occupied.add(BooleanArray(columns))
        for (r in row until row + tile.height) {
            for (c in column until column + tile.width) {
                occupied[r][c] = true
            }
        }
        scanRow = row
        scanColumn = column
        TilePlacement(row, column)
    }
}

/** Represents a row of [SizedTile] with a maximum width of [columns] */
class TileRow<T>(private val columns: Int) {
    private var availableColumns = columns
    private val _tiles: MutableList<SizedTile<T>> = mutableListOf()
    val tiles: List<SizedTile<T>>
        get() = _tiles.toList()

    fun maybeAddTile(tile: SizedTile<T>): Boolean {
        if (availableColumns - tile.width >= 0) {
            _tiles.add(tile)
            availableColumns -= tile.width
            return true
        }
        return false
    }

    fun findLastIconTile(): SizedTile<T>? {
        return _tiles.findLast { it.width == 1 }
    }

    fun removeTile(tile: SizedTile<T>) {
        _tiles.remove(tile)
        availableColumns += tile.width
    }

    fun clear() {
        _tiles.clear()
        availableColumns = columns
    }

    fun isFull(): Boolean = availableColumns == 0
}

/**
 * Converts a list of [SizedTile] to a sequence of rows based on the number of columns of the grid
 */
fun <T> splitInRowsSequence(tiles: List<SizedTile<T>>, columns: Int): Sequence<List<SizedTile<T>>> =
    sequence {
        val row = TileRow<T>(columns)
        for (tile in tiles) {
            check(tile.width <= columns)
            if (!row.maybeAddTile(tile)) {
                // Couldn't add tile to previous row, create a row with the current tiles
                // and start a new one
                yield(row.tiles)
                row.clear()
                row.maybeAddTile(tile)
            }
        }
        if (row.tiles.isNotEmpty()) {
            yield(row.tiles)
        }
    }
