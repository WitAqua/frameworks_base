/*
 * SPDX-FileCopyrightText: WitAqua
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.systemui.qs.panels.ui.compose.infinitegrid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import com.android.systemui.qs.panels.shared.model.SizedTile
import com.android.systemui.qs.panels.shared.model.packTiles
import kotlin.math.max

/**
 * Grid that packs tiles with width and height spans, in list order.
 *
 * Placement follows [packTiles]. The content lambda receives the tile index, its column, and
 * whether it starts or ends its row.
 */
@Composable
fun <T> VerticalPackingGrid(
    columns: Int,
    columnSpacing: Dp,
    rowSpacing: Dp,
    tiles: List<SizedTile<T>>,
    keys: (index: Int) -> Any = { it },
    modifier: Modifier = Modifier,
    content:
        @Composable
        (index: Int, column: Int, isFirstInRow: Boolean, isLastInRow: Boolean) -> Unit,
) {
    val placements = remember(tiles, columns) { packTiles(tiles, columns) }
    // Fixed row unit: deriving it from measured heights inflates the grid while a
    // tile's height animation is running, so shrinking tiles never fully settle.
    val density = LocalDensity.current
    val rowUnitHeightPx = with(density) { CommonTileDefaults.TileHeight.roundToPx() }
    val rows =
        remember(placements, tiles) {
            placements.indices.maxOfOrNull { placements[it].row + tiles[it].height } ?: 0
        }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Animated placement per tile so packing changes (QQS clamp, size changes)
    // glide instead of jumping. Keyed by tile key; first placement snaps.
    val placementAnims = remember { mutableMapOf<Any, Animatable<IntOffset, AnimationVector2D>>() }

    BoxWithConstraints {
        val gridWidthPx = with(density) { maxWidth.roundToPx() }
        val columnSpacingPx = with(density) { columnSpacing.roundToPx() }
        val rowSpacingPx = with(density) { rowSpacing.roundToPx() }
        val cellWidths = IntArray(columns)
        val cellPositions = IntArray(columns)
        calculateCells(gridWidthPx, columns, columnSpacingPx, cellWidths)
        var position = 0
        for (i in 0 until columns) {
            cellPositions[i] = position
            position += cellWidths[i] + columnSpacingPx
        }
        fun tileWidthPx(index: Int): Int {
            val column = placements[index].column
            return cellPositions[column + tiles[index].width - 1] +
                cellWidths[column + tiles[index].width - 1] - cellPositions[column]
        }
        fun targetOffset(index: Int): IntOffset {
            val placement = placements[index]
            val x =
                if (isRtl) {
                    gridWidthPx - cellPositions[placement.column] - tileWidthPx(index)
                } else {
                    cellPositions[placement.column]
                }
            return IntOffset(x, placement.row * (rowUnitHeightPx + rowSpacingPx))
        }

        Layout(
            {
                tiles.indices.map { index ->
                    key(keys(index)) {
                        val target = targetOffset(index)
                        val anim =
                            placementAnims.getOrPut(keys(index)) {
                                Animatable(target, IntOffset.VectorConverter)
                            }
                        LaunchedEffect(target) {
                            if (anim.value != target) {
                                anim.animateTo(
                                    target,
                                    spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow,
                                    ),
                                )
                            }
                        }
                        Box(
                            Modifier.graphicsLayer {
                                    // Layout places at the target; translate by the
                                    // remaining animated delta.
                                    translationX = (anim.value.x - target.x).toFloat()
                                    translationY = (anim.value.y - target.y).toFloat()
                                }
                                .semantics {
                                    collectionItemInfo =
                                        CollectionItemInfo(
                                            placements[index].row,
                                            tiles[index].height,
                                            placements[index].column,
                                            tiles[index].width,
                                        )
                                }
                        ) {
                            val column = placements[index].column
                            content(
                                index,
                                column,
                                column == 0,
                                column + tiles[index].width == columns,
                            )
                        }
                    }
                }
            },
            modifier.semantics { collectionInfo = CollectionInfo(rows, columns) },
        ) { measurables, constraints ->
            check(measurables.size == tiles.size)
            check(constraints.maxWidth != Constraints.Infinity) { "Width must be constrained" }
            val columnSpacingPx = columnSpacing.roundToPx()
            val rowSpacingPx = rowSpacing.roundToPx()

            val cellWidths = IntArray(columns)
            val cellPositions = IntArray(columns)
            calculateCells(constraints.maxWidth, columns, columnSpacingPx, cellWidths)
            var position = 0
            for (i in 0 until columns) {
                cellPositions[i] = position
                position += cellWidths[i] + columnSpacingPx
            }

            val totalRowGaps = max(0, rows - 1) * rowSpacingPx

            val placeables =
                measurables.mapIndexed { index, measurable ->
                    val tile = tiles[index]
                    val column = placements[index].column
                    val width =
                        cellPositions[column + tile.width - 1] +
                            cellWidths[column + tile.width - 1] - cellPositions[column]
                    val spanHeight =
                        rowUnitHeightPx * tile.height + rowSpacingPx * (tile.height - 1)
                    // Measure at exactly the span height so tiles do not
                    // stretch to the panel height.
                    measurable.measure(
                        Constraints(
                            minWidth = width,
                            maxWidth = width,
                            minHeight = spanHeight,
                            maxHeight = spanHeight,
                        )
                    )
                }

            val rowUnitHeight = rowUnitHeightPx
            val totalHeight = if (rows == 0) 0 else rows * rowUnitHeight + totalRowGaps

            val isRtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
            layout(constraints.maxWidth, totalHeight) {
                placeables.forEachIndexed { index, placeable ->
                    val placement = placements[index]
                    // Physical placement: placeRelative makes descendant bounds (used by the
                    // expandable transition) report logical LTR coordinates in RTL.
                    val x =
                        if (isRtl) {
                            constraints.maxWidth - cellPositions[placement.column] - placeable.width
                        } else {
                            cellPositions[placement.column]
                        }
                    placeable.place(x, placement.row * (rowUnitHeight + rowSpacingPx))
                }
            }
        }
    }
}

private fun calculateCells(gridSize: Int, slotCount: Int, spacingPx: Int, outArray: IntArray) {
    val gridSizeWithoutSpacing = gridSize - spacingPx * (slotCount - 1)
    val slotSize = gridSizeWithoutSpacing / slotCount
    val remainingPixels = gridSizeWithoutSpacing % slotCount
    outArray.indices.forEach { index ->
        outArray[index] = slotSize + if (index < remainingPixels) 1 else 0
    }
}
