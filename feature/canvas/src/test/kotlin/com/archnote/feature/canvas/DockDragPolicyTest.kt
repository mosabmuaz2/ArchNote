package com.archnote.feature.canvas

import com.archnote.core.model.DockAnchor
import org.junit.Assert.assertEquals
import org.junit.Test

class DockDragPolicyTest {

    @Test
    fun `resolves LEFT, RIGHT, and BOTTOM zones cleanly in landscape tablet viewport`() {
        val vpW = 2560f
        val vpH = 1600f

        assertEquals(DockAnchor.LEFT, DockDragPolicy.resolveSnapAnchor(180f, 800f, vpW, vpH))
        assertEquals(DockAnchor.RIGHT, DockDragPolicy.resolveSnapAnchor(2380f, 800f, vpW, vpH))
        assertEquals(DockAnchor.BOTTOM, DockDragPolicy.resolveSnapAnchor(1280f, 1460f, vpW, vpH))
    }

    @Test
    fun `resolves BOTTOM when released near center-bottom and side edges when hugged to side`() {
        val vpW = 1600f
        val vpH = 2560f

        assertEquals(DockAnchor.BOTTOM, DockDragPolicy.resolveSnapAnchor(800f, 2300f, vpW, vpH))
        assertEquals(DockAnchor.LEFT, DockDragPolicy.resolveSnapAnchor(120f, 1100f, vpW, vpH))
        assertEquals(DockAnchor.RIGHT, DockDragPolicy.resolveSnapAnchor(1490f, 1200f, vpW, vpH))
    }
}
