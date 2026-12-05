package com.archnote.core.ink

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputEventHandler
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize

/**
 * Pointer input modifier that shares pointer events with sibling composables (Ink skill pattern).
 * Place its container AFTER [androidx.ink.authoring.compose.InProgressStrokes] in a `Box` so it is
 * hit-tested first in `PointerEventPass.Initial` and decides which pointers fall through to wet ink.
 */
fun Modifier.pointerInputWithSiblingFallthrough(
    key: Any? = Unit,
    pointerInputEventHandler: PointerInputEventHandler,
): Modifier = this then PointerInputSiblingFallthroughElement(key, pointerInputEventHandler)

private class PointerInputSiblingFallthroughModifierNode(
    pointerInputEventHandler: PointerInputEventHandler,
) : PointerInputModifierNode, DelegatingNode() {

    var pointerInputEventHandler: PointerInputEventHandler
        get() = delegateNode.pointerInputEventHandler
        set(value) {
            delegateNode.pointerInputEventHandler = value
        }

    val delegateNode = delegate(
        SuspendingPointerInputModifierNode(pointerInputEventHandler),
    )

    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize,
    ) {
        delegateNode.onPointerEvent(pointerEvent, pass, bounds)
    }

    override fun onCancelPointerInput() {
        delegateNode.onCancelPointerInput()
    }

    override fun sharePointerInputWithSiblings(): Boolean = true
}

private data class PointerInputSiblingFallthroughElement(
    val key: Any?,
    val pointerInputEventHandler: PointerInputEventHandler,
) : ModifierNodeElement<PointerInputSiblingFallthroughModifierNode>() {

    override fun create() = PointerInputSiblingFallthroughModifierNode(pointerInputEventHandler)

    override fun update(node: PointerInputSiblingFallthroughModifierNode) {
        node.pointerInputEventHandler = pointerInputEventHandler
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "pointerInputWithSiblingFallthrough"
        properties["key"] = key
    }
}
