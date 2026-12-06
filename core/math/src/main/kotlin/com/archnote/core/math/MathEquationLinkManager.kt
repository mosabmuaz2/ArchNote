package com.archnote.core.math

import com.archnote.core.sketch.Rect2D
import kotlin.math.abs
import kotlin.math.max

/**
 * Lightweight in-memory link connecting an equation's `=` strokes and expression strokes
 * to its synthesized handwritten answer strokes (Apple Math Notes live-update behavior).
 */
data class MathEquationLink(
    val groupId: String,
    val pageId: String,
    val equalsStrokeIds: List<String>,
    val expressionStrokeIds: Set<String>,
    val answerStrokeIds: Set<String>,
    val equalsBounds: Rect2D,
    val expressionBounds: Rect2D,
    val lastEvaluatedExpression: String,
    val lastFormattedResult: String,
)

/**
 * Pure-JVM manager for live reactive equation updates:
 * - Links `=` strokes to their synthesized handwritten answer strokes.
 * - Detects when the user edits/adds strokes on the left-hand side of a linked equation so the
 *   old answer strokes can be replaced in place with a freshly synthesized answer.
 * - Respects explicit user deletion of answer strokes or `=` strokes (never resurrects manually
 *   erased answers until the user writes/edits again).
 */
class MathEquationLinkManager {
    private val linksByPage = HashMap<String, MutableList<MathEquationLink>>()

    fun registerLink(link: MathEquationLink) {
        val list = linksByPage.getOrPut(link.pageId) { ArrayList() }
        val eqSet = link.equalsStrokeIds.toSet()
        list.removeAll { existing ->
            existing.groupId == link.groupId || existing.equalsStrokeIds.any { it in eqSet }
        }
        list.add(link)
    }

    fun linksForPage(pageId: String): List<MathEquationLink> =
        linksByPage[pageId]?.toList().orEmpty()

    fun clearPage(pageId: String) {
        linksByPage.remove(pageId)
    }

    fun clearAll() {
        linksByPage.clear()
    }

    /**
     * Handles stroke removal (from `StrokeEraserEngine` or `ScribbleDetector`):
     * - If any `=` stroke of a link was erased -> unlink immediately (no re-eval).
     * - If any answer stroke of a link was erased (without erasing its LHS) -> unlink immediately
     *   and do NOT resurrect the answer.
     * - If LHS expression strokes of a link were erased while `=` and answer remain -> update
     *   the link's `expressionStrokeIds` and return it so the caller can re-evaluate live.
     */
    fun onStrokesRemoved(
        pageId: String,
        removedIds: Set<String>,
    ): List<MathEquationLink> {
        if (removedIds.isEmpty()) return emptyList()
        val list = linksByPage[pageId] ?: return emptyList()
        val affectedForReEval = ArrayList<MathEquationLink>()
        val iterator = list.listIterator()

        while (iterator.hasNext()) {
            val link = iterator.next()
            val equalsErased = link.equalsStrokeIds.any { it in removedIds }
            if (equalsErased) {
                iterator.remove()
                continue
            }

            val exprErased = link.expressionStrokeIds.any { it in removedIds }
            val answerErased = link.answerStrokeIds.any { it in removedIds }

            if (answerErased && !exprErased) {
                // User explicitly erased the answer strokes — respect the deletion!
                iterator.remove()
                continue
            }

            if (exprErased) {
                val remainingAnswer = link.answerStrokeIds - removedIds
                if (remainingAnswer.isEmpty()) {
                    iterator.remove()
                } else {
                    val updated = link.copy(
                        expressionStrokeIds = link.expressionStrokeIds - removedIds,
                        answerStrokeIds = remainingAnswer,
                    )
                    iterator.set(updated)
                    affectedForReEval.add(updated)
                }
            }
        }

        if (list.isEmpty()) {
            linksByPage.remove(pageId)
        }
        return affectedForReEval
    }

    /**
     * Checks whether [newStrokes] were written into the left-hand side of an existing linked
     * equation on [pageId] (whose `=` strokes still exist in [allStrokeIds]).
     */
    fun findLinkEditedByNewStrokes(
        pageId: String,
        newStrokes: List<MathStrokeGeometry>,
        allStrokeIds: Set<String>,
    ): MathEquationLink? {
        if (newStrokes.isEmpty()) return null
        val list = linksByPage[pageId] ?: return null

        var bestLink: MathEquationLink? = null
        var bestDistY = Float.POSITIVE_INFINITY

        for (link in list) {
            if (!link.equalsStrokeIds.all { it in allStrokeIds }) continue
            val eqBounds = link.equalsBounds
            val eqHeight = eqBounds.height.coerceAtLeast(24f)
            val verticalBand = max(eqHeight * 2.6f, 125f)
            val leftReach = minOf(link.expressionBounds.left, eqBounds.left) - max(eqHeight * 4.0f, 220f)

            for (ns in newStrokes) {
                if (ns.id in link.answerStrokeIds || ns.id in link.equalsStrokeIds) continue
                val isLeftOfEquals = ns.bounds.centerX < eqBounds.left + 12f && ns.bounds.right >= leftReach
                val distY = abs(ns.bounds.centerY - eqBounds.centerY)
                val overlapsBand = ns.bounds.bottom >= eqBounds.centerY - verticalBand &&
                    ns.bounds.top <= eqBounds.centerY + verticalBand
                if (isLeftOfEquals && (distY <= verticalBand || overlapsBand)) {
                    if (distY < bestDistY) {
                        bestDistY = distY
                        bestLink = link
                    }
                }
            }
        }
        return bestLink
    }

    /**
     * Prunes links after Undo/Redo so stale stroke references never linger.
     */
    fun pruneToPresentStrokes(pageId: String, presentStrokeIds: Set<String>) {
        val list = linksByPage[pageId] ?: return
        val iterator = list.listIterator()
        while (iterator.hasNext()) {
            val link = iterator.next()
            if (!link.equalsStrokeIds.all { it in presentStrokeIds }) {
                iterator.remove()
                continue
            }
            val presentAnswers = link.answerStrokeIds.intersect(presentStrokeIds)
            if (presentAnswers.isEmpty()) {
                iterator.remove()
                continue
            }
            iterator.set(
                link.copy(
                    expressionStrokeIds = link.expressionStrokeIds.intersect(presentStrokeIds),
                    answerStrokeIds = presentAnswers,
                ),
            )
        }
        if (list.isEmpty()) {
            linksByPage.remove(pageId)
        }
    }
}
