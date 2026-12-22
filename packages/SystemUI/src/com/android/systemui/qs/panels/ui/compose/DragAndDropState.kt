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

package com.android.systemui.qs.panels.ui.compose

import android.content.ClipData
import android.view.View
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toRect
import com.android.systemui.qs.panels.shared.model.SizedTile
import com.android.systemui.qs.panels.ui.viewmodel.EditTileViewModel
import com.android.systemui.qs.pipeline.shared.TileSpec

/** Holds the [TileSpec] of the tile being moved and receives drag and drop events. */
interface DragAndDropState {
    val draggedCell: SizedTile<EditTileViewModel>?
    val isDraggedCellRemovable: Boolean
    val draggedPosition: Offset
    val dragInProgress: Boolean
    val dragType: DragType?

    fun isMoving(tileSpec: TileSpec): Boolean

    fun onStarted(cell: SizedTile<EditTileViewModel>, dragType: DragType)

    fun onTargeting(target: Int, insertAfter: Boolean)

    fun onMoved(offset: Offset)

    fun movedOutOfBounds()

    fun onDrop()
}

enum class DragType {
    Add,
    Move,
}

/**
 * Registers a composable as a [DragAndDropTarget] to receive drop events. Use this outside the tile
 * grid to catch out of bounds drops.
 *
 * @param dragAndDropState The [DragAndDropState] using the tiles list
 * @param onDrop Action to be executed when a [TileSpec] is dropped on the composable
 */
@Composable
fun Modifier.dragAndDropRemoveZone(
    dragAndDropState: DragAndDropState,
    onDrop: (TileSpec, removalEnabled: Boolean) -> Unit,
): Modifier {
    val target =
        remember(dragAndDropState) {
            object : DragAndDropTarget {
                override fun onMoved(event: DragAndDropEvent) {
                    dragAndDropState.onMoved(event.toOffset())
                }

                override fun onDrop(event: DragAndDropEvent): Boolean {
                    return dragAndDropState.draggedCell?.let {
                        onDrop(it.tile.tileSpec, dragAndDropState.isDraggedCellRemovable)
                        dragAndDropState.onDrop()
                        true
                    } ?: false
                }
            }
        }
    return dragAndDropTarget(
        shouldStartDragAndDrop = { event ->
            event.mimeTypes().contains(QsDragAndDrop.TILESPEC_MIME_TYPE)
        },
        target = target,
    )
}

/** A tile's bounds within the edit grid, for drag targeting. */
data class TileItemRect(val index: Int, val rect: IntRect, val span: Int)

/**
 * Registers a tile list as a [DragAndDropTarget] to receive drop events. Use this on the tile grid
 * to receive drag and drops events.
 *
 * @param itemRects The current tile bounds, relative to the grid's top left corner
 * @param contentOffset The [Offset] of the tile list
 * @param dragAndDropState The [DragAndDropState] using the tiles list
 * @param onDrop Callback when a tile is dropped
 */
@Composable
fun Modifier.dragAndDropTileList(
    itemRects: () -> List<TileItemRect>,
    contentOffset: () -> Offset,
    dragAndDropState: DragAndDropState,
    onDrop: (TileSpec) -> Unit,
): Modifier {
    val currentItemRects by rememberUpdatedState(itemRects)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentIsRtl by rememberUpdatedState(isRtl)
    val target =
        remember(dragAndDropState) {
            object : DragAndDropTarget {
                override fun onEnded(event: DragAndDropEvent) {
                    // Drop the tile if the drag ended with a cell still marked as dragged. This can
                    // happen if no other drag listeners consumed the drop event.
                    onDropInternal()
                }

                override fun onExited(event: DragAndDropEvent) {
                    if (!dragAndDropState.isDraggedCellRemovable) return
                    dragAndDropState.movedOutOfBounds()
                }

                override fun onMoved(event: DragAndDropEvent) {
                    val offset = event.toOffset()
                    dragAndDropState.onMoved(offset)

                    // Drag offset relative to the list's top left corner
                    val relativeDragOffset = offset - contentOffset()
                    tileTargetForOffset(currentItemRects(), relativeDragOffset, currentIsRtl)
                        ?.let { (item, insertAfter) ->
                            dragAndDropState.onTargeting(item.index, insertAfter)
                        }
                }

                override fun onDrop(event: DragAndDropEvent): Boolean {
                    return onDropInternal()
                }

                private fun onDropInternal(): Boolean {
                    return dragAndDropState.draggedCell?.let {
                        onDrop(it.tile.tileSpec)
                        dragAndDropState.onDrop()
                        true
                    } ?: false
                }
            }
        }
    return dragAndDropTarget(
        target = target,
        shouldStartDragAndDrop = { event ->
            event.mimeTypes().contains(QsDragAndDrop.TILESPEC_MIME_TYPE)
        },
    )
}

private fun DragAndDropEvent.toOffset(): Offset {
    return toAndroidDragEvent().run { Offset(x, y) }
}

/**
 * Finds the tile to target for a pointer at [offset] in grid coordinates, and whether to insert
 * after it. Falls back to the nearest tile so empty cells, gaps and the area past the last tile
 * are valid drop positions too.
 */
fun tileTargetForOffset(
    itemRects: List<TileItemRect>,
    offset: Offset,
    isRtl: Boolean,
): Pair<TileItemRect, Boolean>? {
    val item =
        itemRects.firstOrNull { it.rect.toRect().contains(offset) }
            ?: itemRects.minByOrNull { distanceSquared(it.rect, offset) }
            ?: return null
    return item to insertAfter(item, offset, isRtl)
}

private fun distanceSquared(rect: IntRect, offset: Offset): Float {
    val dx = maxOf(rect.left - offset.x, 0f, offset.x - rect.right)
    val dy = maxOf(rect.top - offset.y, 0f, offset.y - rect.bottom)
    return dx * dx + dy * dy
}

private fun insertAfter(item: TileItemRect, offset: Offset, isRtl: Boolean): Boolean {
    // Insert after the target when aiming past it: below it, or at its end side.
    if (offset.y > item.rect.bottom) return true
    if (offset.y < item.rect.top) return false
    val itemCenter = item.rect.left + item.rect.width * .5
    return if (isRtl) offset.x < itemCenter else offset.x > itemCenter
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.dragAndDropTileSource(
    sizedTile: SizedTile<EditTileViewModel>,
    dragAndDropState: DragAndDropState,
    dragType: DragType,
    onDragStart: () -> Unit,
): Modifier {
    val dragState by rememberUpdatedState(dragAndDropState)
    @Suppress("DEPRECATION") // b/368361871
    return dragAndDropSource(
        block = {
            detectDragGesturesAfterLongPress(
                onDrag = { _, _ -> },
                onDragStart = {
                    check(!dragState.dragInProgress)

                    dragState.onStarted(sizedTile, dragType)
                    onDragStart()

                    // The tilespec from the ClipData transferred isn't actually needed as we're
                    // moving a tile within the same application. We're using a custom MIME type to
                    // limit the drag event to QS.
                    startTransfer(
                        DragAndDropTransferData(
                            ClipData(
                                QsDragAndDrop.CLIPDATA_LABEL,
                                arrayOf(QsDragAndDrop.TILESPEC_MIME_TYPE),
                                ClipData.Item(sizedTile.tile.tileSpec.spec),
                            ),
                            flags = View.DRAG_FLAG_OPAQUE,
                        )
                    )
                },
                onDragEnd = {
                    check(dragState.dragInProgress)

                    // onDragEnd is only called if the drag is ended before a drag and drop session
                    // is started. In this case, we clear the drag state.
                    dragState.onDrop()
                },
            )
        }
    )
}

private object QsDragAndDrop {
    const val CLIPDATA_LABEL = "tilespec"
    const val TILESPEC_MIME_TYPE = "qstile/tilespec"
}
