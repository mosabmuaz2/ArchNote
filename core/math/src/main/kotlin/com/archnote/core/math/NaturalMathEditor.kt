package com.archnote.core.math

import com.archnote.core.model.NaturalMathNode

enum class MathSlotId {
    NUMERATOR,
    DENOMINATOR,
    RADICAND,
    ROOT_INDEX,
    BASE,
    EXPONENT,
    ABS_INNER,
    DERIV_EXPR,
    DERIV_EVAL_AT,
    INTEG_LOWER,
    INTEG_UPPER,
    INTEG_BODY,
}

data class SlotStep(
    val nodeIndex: Int,
    val slotId: MathSlotId,
)

data class SlotPath(
    val steps: List<SlotStep> = emptyList(),
) {
    fun child(nodeIndex: Int, slotId: MathSlotId): SlotPath =
        SlotPath(steps + SlotStep(nodeIndex, slotId))

    fun parent(): SlotPath =
        if (steps.isEmpty()) ROOT else SlotPath(steps.dropLast(1))

    val isRoot: Boolean get() = steps.isEmpty()

    companion object {
        val ROOT = SlotPath(emptyList())
    }
}

/**
 * Immutable 2D math document holding the AST [root], the active [path] into nested template slots,
 * and the [cursorIndex] within the active slot list.
 */
data class NaturalMathDocument(
    val root: List<NaturalMathNode> = emptyList(),
    val path: SlotPath = SlotPath.ROOT,
    val cursorIndex: Int = 0,
) {
    val isEmpty: Boolean get() = root.isEmpty()
}

/**
 * Pure-Kotlin immutable editor, navigator, and serializer for [NaturalMathDocument].
 */
object NaturalMathEditor {

    fun childSlotOrder(node: NaturalMathNode): List<MathSlotId> = when (node) {
        is NaturalMathNode.Token -> emptyList()
        is NaturalMathNode.Fraction -> listOf(MathSlotId.NUMERATOR, MathSlotId.DENOMINATOR)
        is NaturalMathNode.Sqrt -> listOf(MathSlotId.RADICAND)
        is NaturalMathNode.NthRoot -> listOf(MathSlotId.ROOT_INDEX, MathSlotId.RADICAND)
        is NaturalMathNode.Power -> listOf(MathSlotId.BASE, MathSlotId.EXPONENT)
        is NaturalMathNode.Abs -> listOf(MathSlotId.ABS_INNER)
        is NaturalMathNode.Derivative -> listOf(MathSlotId.DERIV_EXPR, MathSlotId.DERIV_EVAL_AT)
        is NaturalMathNode.Integral -> listOf(MathSlotId.INTEG_LOWER, MathSlotId.INTEG_UPPER, MathSlotId.INTEG_BODY)
    }

    fun getChildSlot(node: NaturalMathNode, slotId: MathSlotId): List<NaturalMathNode>? = when (node) {
        is NaturalMathNode.Fraction -> when (slotId) {
            MathSlotId.NUMERATOR -> node.numerator
            MathSlotId.DENOMINATOR -> node.denominator
            else -> null
        }
        is NaturalMathNode.Sqrt -> if (slotId == MathSlotId.RADICAND) node.radicand else null
        is NaturalMathNode.NthRoot -> when (slotId) {
            MathSlotId.ROOT_INDEX -> node.index
            MathSlotId.RADICAND -> node.radicand
            else -> null
        }
        is NaturalMathNode.Power -> when (slotId) {
            MathSlotId.BASE -> node.base
            MathSlotId.EXPONENT -> node.exponent
            else -> null
        }
        is NaturalMathNode.Abs -> if (slotId == MathSlotId.ABS_INNER) node.inner else null
        is NaturalMathNode.Derivative -> when (slotId) {
            MathSlotId.DERIV_EXPR -> node.expression
            MathSlotId.DERIV_EVAL_AT -> node.evalAt
            else -> null
        }
        is NaturalMathNode.Integral -> when (slotId) {
            MathSlotId.INTEG_LOWER -> node.lower
            MathSlotId.INTEG_UPPER -> node.upper
            MathSlotId.INTEG_BODY -> node.integrand
            else -> null
        }
        is NaturalMathNode.Token -> null
    }

    private fun setChildSlot(
        node: NaturalMathNode,
        slotId: MathSlotId,
        newSlot: List<NaturalMathNode>,
    ): NaturalMathNode = when (node) {
        is NaturalMathNode.Fraction -> when (slotId) {
            MathSlotId.NUMERATOR -> node.copy(numerator = newSlot)
            MathSlotId.DENOMINATOR -> node.copy(denominator = newSlot)
            else -> node
        }
        is NaturalMathNode.Sqrt -> if (slotId == MathSlotId.RADICAND) node.copy(radicand = newSlot) else node
        is NaturalMathNode.NthRoot -> when (slotId) {
            MathSlotId.ROOT_INDEX -> node.copy(index = newSlot)
            MathSlotId.RADICAND -> node.copy(radicand = newSlot)
            else -> node
        }
        is NaturalMathNode.Power -> when (slotId) {
            MathSlotId.BASE -> node.copy(base = newSlot)
            MathSlotId.EXPONENT -> node.copy(exponent = newSlot)
            else -> node
        }
        is NaturalMathNode.Abs -> if (slotId == MathSlotId.ABS_INNER) node.copy(inner = newSlot) else node
        is NaturalMathNode.Derivative -> when (slotId) {
            MathSlotId.DERIV_EXPR -> node.copy(expression = newSlot)
            MathSlotId.DERIV_EVAL_AT -> node.copy(evalAt = newSlot)
            else -> node
        }
        is NaturalMathNode.Integral -> when (slotId) {
            MathSlotId.INTEG_LOWER -> node.copy(lower = newSlot)
            MathSlotId.INTEG_UPPER -> node.copy(upper = newSlot)
            MathSlotId.INTEG_BODY -> node.copy(integrand = newSlot)
            else -> node
        }
        is NaturalMathNode.Token -> node
    }

    fun getSlot(root: List<NaturalMathNode>, path: SlotPath): List<NaturalMathNode>? {
        var current = root
        for (step in path.steps) {
            val node = current.getOrNull(step.nodeIndex) ?: return null
            current = getChildSlot(node, step.slotId) ?: return null
        }
        return current
    }

    fun updateSlot(
        root: List<NaturalMathNode>,
        path: SlotPath,
        transform: (List<NaturalMathNode>) -> List<NaturalMathNode>,
    ): List<NaturalMathNode> {
        if (path.steps.isEmpty()) return transform(root)
        val first = path.steps.first()
        val node = root.getOrNull(first.nodeIndex) ?: return root
        val childList = getChildSlot(node, first.slotId) ?: return root
        val updatedChild = updateSlot(childList, SlotPath(path.steps.drop(1)), transform)
        val updatedNode = setChildSlot(node, first.slotId, updatedChild)
        return root.toMutableList().apply { this[first.nodeIndex] = updatedNode }
    }

    fun focusSlot(doc: NaturalMathDocument, path: SlotPath, index: Int? = null): NaturalMathDocument {
        val target = getSlot(doc.root, path) ?: return doc
        val clamped = (index ?: target.size).coerceIn(0, target.size)
        return doc.copy(path = path, cursorIndex = clamped)
    }

    fun clear(): NaturalMathDocument = NaturalMathDocument()

    fun insertToken(doc: NaturalMathDocument, text: String): NaturalMathDocument {
        val slot = getSlot(doc.root, doc.path) ?: return doc
        val idx = doc.cursorIndex.coerceIn(0, slot.size)
        val nextRoot = updateSlot(doc.root, doc.path) { list ->
            list.toMutableList().apply { add(idx, NaturalMathNode.Token(text)) }
        }
        return doc.copy(root = nextRoot, cursorIndex = idx + 1)
    }

    fun insertFraction(doc: NaturalMathDocument): NaturalMathDocument {
        val slot = getSlot(doc.root, doc.path) ?: return doc
        val idx = doc.cursorIndex.coerceIn(0, slot.size)
        val liftStart = findLiftableTermStart(slot, idx)
        return if (liftStart < idx) {
            val lifted = slot.subList(liftStart, idx).toList()
            val frac = NaturalMathNode.Fraction(numerator = lifted, denominator = emptyList())
            val nextRoot = updateSlot(doc.root, doc.path) { list ->
                list.toMutableList().apply {
                    subList(liftStart, idx).clear()
                    add(liftStart, frac)
                }
            }
            NaturalMathDocument(
                root = nextRoot,
                path = doc.path.child(liftStart, MathSlotId.DENOMINATOR),
                cursorIndex = 0,
            )
        } else {
            val frac = NaturalMathNode.Fraction()
            val nextRoot = updateSlot(doc.root, doc.path) { list ->
                list.toMutableList().apply { add(idx, frac) }
            }
            NaturalMathDocument(
                root = nextRoot,
                path = doc.path.child(idx, MathSlotId.NUMERATOR),
                cursorIndex = 0,
            )
        }
    }

    fun insertSqrt(doc: NaturalMathDocument): NaturalMathDocument {
        val slot = getSlot(doc.root, doc.path) ?: return doc
        val idx = doc.cursorIndex.coerceIn(0, slot.size)
        val node = NaturalMathNode.Sqrt()
        val nextRoot = updateSlot(doc.root, doc.path) { list ->
            list.toMutableList().apply { add(idx, node) }
        }
        return NaturalMathDocument(
            root = nextRoot,
            path = doc.path.child(idx, MathSlotId.RADICAND),
            cursorIndex = 0,
        )
    }

    fun insertNthRoot(doc: NaturalMathDocument): NaturalMathDocument {
        val slot = getSlot(doc.root, doc.path) ?: return doc
        val idx = doc.cursorIndex.coerceIn(0, slot.size)
        val node = NaturalMathNode.NthRoot()
        val nextRoot = updateSlot(doc.root, doc.path) { list ->
            list.toMutableList().apply { add(idx, node) }
        }
        return NaturalMathDocument(
            root = nextRoot,
            path = doc.path.child(idx, MathSlotId.ROOT_INDEX),
            cursorIndex = 0,
        )
    }

    fun insertPower(doc: NaturalMathDocument): NaturalMathDocument {
        val slot = getSlot(doc.root, doc.path) ?: return doc
        val idx = doc.cursorIndex.coerceIn(0, slot.size)
        val liftStart = findLiftableBaseStart(slot, idx)
        return if (liftStart < idx) {
            val baseNodes = slot.subList(liftStart, idx).toList()
            val pow = NaturalMathNode.Power(base = baseNodes, exponent = emptyList())
            val nextRoot = updateSlot(doc.root, doc.path) { list ->
                list.toMutableList().apply {
                    subList(liftStart, idx).clear()
                    add(liftStart, pow)
                }
            }
            NaturalMathDocument(
                root = nextRoot,
                path = doc.path.child(liftStart, MathSlotId.EXPONENT),
                cursorIndex = 0,
            )
        } else {
            val pow = NaturalMathNode.Power()
            val nextRoot = updateSlot(doc.root, doc.path) { list ->
                list.toMutableList().apply { add(idx, pow) }
            }
            NaturalMathDocument(
                root = nextRoot,
                path = doc.path.child(idx, MathSlotId.BASE),
                cursorIndex = 0,
            )
        }
    }

    fun insertFixedExponent(doc: NaturalMathDocument, exponentTokens: List<String>): NaturalMathDocument {
        val slot = getSlot(doc.root, doc.path) ?: return doc
        val idx = doc.cursorIndex.coerceIn(0, slot.size)
        val expNodes = exponentTokens.map { NaturalMathNode.Token(it) }
        val liftStart = findLiftableBaseStart(slot, idx)
        return if (liftStart < idx) {
            val baseNodes = slot.subList(liftStart, idx).toList()
            val pow = NaturalMathNode.Power(base = baseNodes, exponent = expNodes)
            val nextRoot = updateSlot(doc.root, doc.path) { list ->
                list.toMutableList().apply {
                    subList(liftStart, idx).clear()
                    add(liftStart, pow)
                }
            }
            NaturalMathDocument(
                root = nextRoot,
                path = doc.path,
                cursorIndex = liftStart + 1,
            )
        } else {
            val pow = NaturalMathNode.Power(base = emptyList(), exponent = expNodes)
            val nextRoot = updateSlot(doc.root, doc.path) { list ->
                list.toMutableList().apply { add(idx, pow) }
            }
            NaturalMathDocument(
                root = nextRoot,
                path = doc.path.child(idx, MathSlotId.BASE),
                cursorIndex = 0,
            )
        }
    }

    fun insertBaseWithOpenExponent(doc: NaturalMathDocument, baseToken: String): NaturalMathDocument {
        val slot = getSlot(doc.root, doc.path) ?: return doc
        val idx = doc.cursorIndex.coerceIn(0, slot.size)
        val pow = NaturalMathNode.Power(base = listOf(NaturalMathNode.Token(baseToken)), exponent = emptyList())
        val nextRoot = updateSlot(doc.root, doc.path) { list ->
            list.toMutableList().apply { add(idx, pow) }
        }
        return NaturalMathDocument(
            root = nextRoot,
            path = doc.path.child(idx, MathSlotId.EXPONENT),
            cursorIndex = 0,
        )
    }

    fun insertAbs(doc: NaturalMathDocument): NaturalMathDocument {
        val slot = getSlot(doc.root, doc.path) ?: return doc
        val idx = doc.cursorIndex.coerceIn(0, slot.size)
        val node = NaturalMathNode.Abs()
        val nextRoot = updateSlot(doc.root, doc.path) { list ->
            list.toMutableList().apply { add(idx, node) }
        }
        return NaturalMathDocument(
            root = nextRoot,
            path = doc.path.child(idx, MathSlotId.ABS_INNER),
            cursorIndex = 0,
        )
    }

    fun insertDerivative(doc: NaturalMathDocument): NaturalMathDocument {
        val slot = getSlot(doc.root, doc.path) ?: return doc
        val idx = doc.cursorIndex.coerceIn(0, slot.size)
        val node = NaturalMathNode.Derivative()
        val nextRoot = updateSlot(doc.root, doc.path) { list ->
            list.toMutableList().apply { add(idx, node) }
        }
        return NaturalMathDocument(
            root = nextRoot,
            path = doc.path.child(idx, MathSlotId.DERIV_EXPR),
            cursorIndex = 0,
        )
    }

    fun insertIntegral(doc: NaturalMathDocument): NaturalMathDocument {
        val slot = getSlot(doc.root, doc.path) ?: return doc
        val idx = doc.cursorIndex.coerceIn(0, slot.size)
        val node = NaturalMathNode.Integral()
        val nextRoot = updateSlot(doc.root, doc.path) { list ->
            list.toMutableList().apply { add(idx, node) }
        }
        // Focus integrand directly so indefinite integrals work immediately;
        // tapping lower/upper boxes or pressing ◀ jumps cleanly to bounds.
        return NaturalMathDocument(
            root = nextRoot,
            path = doc.path.child(idx, MathSlotId.INTEG_BODY),
            cursorIndex = 0,
        )
    }

    fun moveRight(doc: NaturalMathDocument): NaturalMathDocument {
        val slot = getSlot(doc.root, doc.path) ?: return doc
        val idx = doc.cursorIndex.coerceIn(0, slot.size)
        if (idx < slot.size) {
            val nextNode = slot[idx]
            val childOrder = childSlotOrder(nextNode)
            return if (childOrder.isNotEmpty()) {
                doc.copy(path = doc.path.child(idx, childOrder.first()), cursorIndex = 0)
            } else {
                doc.copy(cursorIndex = idx + 1)
            }
        }
        // At end of current slot: advance to next sibling slot or exit parent node
        if (doc.path.isRoot) return doc
        val lastStep = doc.path.steps.last()
        val parentPath = doc.path.parent()
        val parentList = getSlot(doc.root, parentPath) ?: return doc
        val parentNode = parentList.getOrNull(lastStep.nodeIndex) ?: return doc
        val order = childSlotOrder(parentNode)
        val pos = order.indexOf(lastStep.slotId)
        return if (pos >= 0 && pos + 1 < order.size) {
            doc.copy(path = parentPath.child(lastStep.nodeIndex, order[pos + 1]), cursorIndex = 0)
        } else {
            doc.copy(path = parentPath, cursorIndex = lastStep.nodeIndex + 1)
        }
    }

    fun moveLeft(doc: NaturalMathDocument): NaturalMathDocument {
        val slot = getSlot(doc.root, doc.path) ?: return doc
        val idx = doc.cursorIndex.coerceIn(0, slot.size)
        if (idx > 0) {
            val prevNode = slot[idx - 1]
            val childOrder = childSlotOrder(prevNode)
            return if (childOrder.isNotEmpty()) {
                val lastSlotId = childOrder.last()
                val childLen = getChildSlot(prevNode, lastSlotId)?.size ?: 0
                doc.copy(path = doc.path.child(idx - 1, lastSlotId), cursorIndex = childLen)
            } else {
                doc.copy(cursorIndex = idx - 1)
            }
        }
        // At start of current slot: step to previous sibling slot or exit before parent node
        if (doc.path.isRoot) return doc
        val lastStep = doc.path.steps.last()
        val parentPath = doc.path.parent()
        val parentList = getSlot(doc.root, parentPath) ?: return doc
        val parentNode = parentList.getOrNull(lastStep.nodeIndex) ?: return doc
        val order = childSlotOrder(parentNode)
        val pos = order.indexOf(lastStep.slotId)
        return if (pos > 0) {
            val prevSlotId = order[pos - 1]
            val prevLen = getChildSlot(parentNode, prevSlotId)?.size ?: 0
            doc.copy(path = parentPath.child(lastStep.nodeIndex, prevSlotId), cursorIndex = prevLen)
        } else {
            doc.copy(path = parentPath, cursorIndex = lastStep.nodeIndex)
        }
    }

    fun backspace(doc: NaturalMathDocument): NaturalMathDocument {
        val slot = getSlot(doc.root, doc.path) ?: return doc
        val idx = doc.cursorIndex.coerceIn(0, slot.size)
        if (idx > 0) {
            val prev = slot[idx - 1]
            val childOrder = childSlotOrder(prev)
            if (childOrder.isEmpty() || isNodeEmpty(prev)) {
                val nextRoot = updateSlot(doc.root, doc.path) { list ->
                    list.toMutableList().apply { removeAt(idx - 1) }
                }
                return doc.copy(root = nextRoot, cursorIndex = idx - 1)
            }
            // Enter the last non-empty child slot at the end
            val targetSlot = childOrder.lastOrNull { !(getChildSlot(prev, it).isNullOrEmpty()) } ?: childOrder.last()
            val targetLen = getChildSlot(prev, targetSlot)?.size ?: 0
            return doc.copy(path = doc.path.child(idx - 1, targetSlot), cursorIndex = targetLen)
        }

        // Cursor is at 0 inside a child slot
        if (doc.path.isRoot) return doc
        val lastStep = doc.path.steps.last()
        val parentPath = doc.path.parent()
        val parentList = getSlot(doc.root, parentPath) ?: return doc
        val parentNode = parentList.getOrNull(lastStep.nodeIndex) ?: return doc

        if (isNodeEmpty(parentNode)) {
            val nextRoot = updateSlot(doc.root, parentPath) { list ->
                list.toMutableList().apply { removeAt(lastStep.nodeIndex) }
            }
            return doc.copy(root = nextRoot, path = parentPath, cursorIndex = lastStep.nodeIndex)
        }

        // Unwrap single-content Power/Fraction/Sqrt when backspacing at empty slot boundary
        if (parentNode is NaturalMathNode.Power && lastStep.slotId == MathSlotId.EXPONENT && parentNode.exponent.isEmpty()) {
            val unwrapped = parentNode.base
            val nextRoot = updateSlot(doc.root, parentPath) { list ->
                list.toMutableList().apply {
                    removeAt(lastStep.nodeIndex)
                    addAll(lastStep.nodeIndex, unwrapped)
                }
            }
            return doc.copy(root = nextRoot, path = parentPath, cursorIndex = lastStep.nodeIndex + unwrapped.size)
        }

        return moveLeft(doc)
    }

    private fun isNodeEmpty(node: NaturalMathNode): Boolean = when (node) {
        is NaturalMathNode.Token -> node.text.isEmpty()
        is NaturalMathNode.Fraction -> node.numerator.isEmpty() && node.denominator.isEmpty()
        is NaturalMathNode.Sqrt -> node.radicand.isEmpty()
        is NaturalMathNode.NthRoot -> node.index.isEmpty() && node.radicand.isEmpty()
        is NaturalMathNode.Power -> node.base.isEmpty() && node.exponent.isEmpty()
        is NaturalMathNode.Abs -> node.inner.isEmpty()
        is NaturalMathNode.Derivative -> node.expression.isEmpty() && node.evalAt.isEmpty()
        is NaturalMathNode.Integral -> node.lower.isEmpty() && node.upper.isEmpty() && node.integrand.isEmpty()
    }

    private fun findLiftableTermStart(slot: List<NaturalMathNode>, cursor: Int): Int {
        var i = cursor
        while (i > 0) {
            val n = slot[i - 1]
            if (n is NaturalMathNode.Token && isTermAtom(n.text)) {
                i--
            } else if (n is NaturalMathNode.Power || n is NaturalMathNode.Sqrt || n is NaturalMathNode.Abs) {
                i--
            } else {
                break
            }
        }
        return i
    }

    private fun findLiftableBaseStart(slot: List<NaturalMathNode>, cursor: Int): Int {
        if (cursor <= 0) return cursor
        val last = slot[cursor - 1]
        if (last is NaturalMathNode.Token && last.text == ")") {
            var depth = 0
            var i = cursor - 1
            while (i >= 0) {
                val t = (slot[i] as? NaturalMathNode.Token)?.text
                if (t == ")") depth++
                else if (t != null && t.endsWith("(")) {
                    depth--
                    if (depth == 0) return i
                }
                i--
            }
            return cursor
        }
        if (last is NaturalMathNode.Fraction || last is NaturalMathNode.Sqrt || last is NaturalMathNode.Abs) {
            return cursor - 1
        }
        var i = cursor
        while (i > 0) {
            val n = slot[i - 1]
            if (n is NaturalMathNode.Token && isNumberOrVarAtom(n.text)) {
                i--
                if (n.text == "x" || n.text == "π" || n.text == "e" || n.text == "Ans") break
            } else {
                break
            }
        }
        return i
    }

    private fun isTermAtom(t: String): Boolean =
        t.length == 1 && (t[0].isDigit() || t[0] == '.') || t in setOf("x", "π", "e", "Ans")

    private fun isNumberOrVarAtom(t: String): Boolean =
        t.length == 1 && (t[0].isDigit() || t[0] == '.') || t in setOf("x", "π", "e", "Ans")

    // -------------------------------------------------------------------------
    // Serialization to Evaluator String (mXparser + SymbolicCalculusEngine)
    // -------------------------------------------------------------------------

    fun toEvaluatorString(nodes: List<NaturalMathNode>, lastAns: Double? = null): String {
        val raw = serializeListForEval(nodes, lastAns)
        return autoCloseParens(raw)
    }

    private fun serializeListForEval(nodes: List<NaturalMathNode>, lastAns: Double?): String {
        val sb = StringBuilder()
        for (i in nodes.indices) {
            val node = nodes[i]
            if (i > 0 && needsImplicitMultiply(nodes[i - 1], node)) {
                sb.append('*')
            }
            sb.append(serializeNodeForEval(node, lastAns))
        }
        return sb.toString()
    }

    private fun serializeNodeForEval(node: NaturalMathNode, lastAns: Double?): String = when (node) {
        is NaturalMathNode.Token -> when (node.text) {
            "×" -> "*"
            "÷" -> "/"
            "−" -> "-"
            "π" -> "pi"
            "×10^" -> "*10^"
            "sin⁻¹(" -> "asin("
            "cos⁻¹(" -> "acos("
            "tan⁻¹(" -> "atan("
            "log(" -> "log10("
            "Ans" -> {
                val ans = lastAns ?: 0.0
                val formatted = MathExpressionSanitizer.formatResult(ans) ?: "0"
                "($formatted)"
            }
            else -> node.text
        }
        is NaturalMathNode.Fraction -> {
            val n = serializeListForEval(node.numerator, lastAns)
            val d = serializeListForEval(node.denominator, lastAns)
            "(($n)/($d))"
        }
        is NaturalMathNode.Sqrt -> {
            val r = serializeListForEval(node.radicand, lastAns)
            "sqrt($r)"
        }
        is NaturalMathNode.NthRoot -> {
            val idx = serializeListForEval(node.index, lastAns)
            val r = serializeListForEval(node.radicand, lastAns)
            "(($r)^(1/($idx)))"
        }
        is NaturalMathNode.Power -> {
            val b = serializeListForEval(node.base, lastAns)
            val e = serializeListForEval(node.exponent, lastAns)
            val baseWrapped = if (isSimpleAtom(node.base)) b else "($b)"
            val expWrapped = if (isSimplePositiveAtom(node.exponent)) e else "($e)"
            "$baseWrapped^$expWrapped"
        }
        is NaturalMathNode.Abs -> {
            val inner = serializeListForEval(node.inner, lastAns)
            "abs($inner)"
        }
        is NaturalMathNode.Derivative -> {
            val expr = serializeListForEval(node.expression, lastAns)
            val evalAt = serializeListForEval(node.evalAt, lastAns).trim()
            if (evalAt.isEmpty()) {
                "d/dx($expr)"
            } else {
                "der($expr, x, $evalAt)"
            }
        }
        is NaturalMathNode.Integral -> {
            val body = serializeListForEval(node.integrand, lastAns)
            val lower = serializeListForEval(node.lower, lastAns).trim()
            val upper = serializeListForEval(node.upper, lastAns).trim()
            if (lower.isEmpty() && upper.isEmpty()) {
                "∫ $body dx"
            } else {
                "int($body, x, $lower, $upper)"
            }
        }
    }

    private fun isSimpleAtom(nodes: List<NaturalMathNode>): Boolean {
        if (nodes.isEmpty()) return false
        return nodes.all { it is NaturalMathNode.Token && (it.text.all { c -> c.isDigit() || c == '.' } || it.text in setOf("x", "e", "π")) }
    }

    private fun isSimplePositiveAtom(nodes: List<NaturalMathNode>): Boolean {
        if (nodes.isEmpty()) return false
        return nodes.all { it is NaturalMathNode.Token && (it.text.all { c -> c.isDigit() } || it.text == "x") }
    }

    private fun needsImplicitMultiply(prev: NaturalMathNode, curr: NaturalMathNode): Boolean {
        val prevEndsValue = when (prev) {
            is NaturalMathNode.Token -> {
                val t = prev.text
                t == ")" || t == "!" || t == "x" || t == "π" || t == "e" || t == "Ans" ||
                    (t.length == 1 && t[0].isDigit())
            }
            else -> true
        }
        val currStartsValue = when (curr) {
            is NaturalMathNode.Token -> {
                val t = curr.text
                t == "(" || t == "x" || t == "π" || t == "e" || t == "Ans" ||
                    t.endsWith("(")
            }
            is NaturalMathNode.Sqrt, is NaturalMathNode.NthRoot, is NaturalMathNode.Abs,
            is NaturalMathNode.Fraction, is NaturalMathNode.Power,
            is NaturalMathNode.Derivative, is NaturalMathNode.Integral,
            -> true
        }
        // Never insert * between adjacent digits (e.g. "1" and "2" -> "12")
        if (prev is NaturalMathNode.Token && curr is NaturalMathNode.Token) {
            val pDigit = prev.text.length == 1 && (prev.text[0].isDigit() || prev.text[0] == '.')
            val cDigit = curr.text.length == 1 && (curr.text[0].isDigit() || curr.text[0] == '.')
            if (pDigit && cDigit) return false
        }
        return prevEndsValue && currStartsValue
    }

    private fun autoCloseParens(s: String): String {
        var open = 0
        for (ch in s) {
            if (ch == '(') open++
            else if (ch == ')') open = (open - 1).coerceAtLeast(0)
        }
        return if (open > 0) s + ")".repeat(open) else s
    }

    // -------------------------------------------------------------------------
    // Pretty Plain-Text Preview (for History Strip & Clipboard)
    // -------------------------------------------------------------------------

    fun toPrettyString(nodes: List<NaturalMathNode>): String = buildString {
        for (n in nodes) {
            when (n) {
                is NaturalMathNode.Token -> append(n.text)
                is NaturalMathNode.Fraction -> {
                    append("(").append(toPrettyString(n.numerator)).append(")/(")
                        .append(toPrettyString(n.denominator)).append(")")
                }
                is NaturalMathNode.Sqrt -> append("√(").append(toPrettyString(n.radicand)).append(")")
                is NaturalMathNode.NthRoot -> append(toSuperscript(toPrettyString(n.index)))
                    .append("√(").append(toPrettyString(n.radicand)).append(")")
                is NaturalMathNode.Power -> {
                    append(toPrettyString(n.base))
                    val exp = toPrettyString(n.exponent)
                    append(toSuperscript(exp).ifEmpty { "^($exp)" })
                }
                is NaturalMathNode.Abs -> append("|").append(toPrettyString(n.inner)).append("|")
                is NaturalMathNode.Derivative -> {
                    append("d/dx(").append(toPrettyString(n.expression)).append(")")
                    if (n.evalAt.isNotEmpty()) {
                        append("|x=").append(toPrettyString(n.evalAt))
                    }
                }
                is NaturalMathNode.Integral -> {
                    append("∫")
                    if (n.lower.isNotEmpty() || n.upper.isNotEmpty()) {
                        append("_").append(toPrettyString(n.lower)).append("^").append(toPrettyString(n.upper))
                    }
                    append(" ").append(toPrettyString(n.integrand)).append(" dx")
                }
            }
        }
    }

    fun toSuperscript(text: String): String {
        if (text.isEmpty()) return ""
        val map = mapOf(
            '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
            '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
            '-' to '⁻', '−' to '⁻', '+' to '⁺', 'n' to 'ⁿ', 'x' to 'ˣ',
        )
        if (text.all { it in map }) {
            return text.map { map.getValue(it) }.joinToString("")
        }
        return "^($text)"
    }
}
