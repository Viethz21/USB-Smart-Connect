package com.usbsmartconnect.app.domain.usecase

import java.text.Normalizer
import java.util.Locale

/** The few node properties the finder needs, so it can be tested without Android. */
interface UiNode {
    val text: String?
    val description: String?
    val resourceId: String?
    val checkable: Boolean
    val checked: Boolean
    val enabled: Boolean
    val clickable: Boolean
    val scrollable: Boolean
    val visible: Boolean
    val top: Int
    val bottom: Int
    val parent: UiNode?
    val children: List<UiNode>
}

class TetherSwitch(val toggle: UiNode, val clickTarget: UiNode, val enabled: Boolean) {
    val checked: Boolean get() = toggle.checked
}

/**
 * Locates the USB tethering switch in a settings page by its label and the node structure around it.
 * Bounds are only used to pair a label with a switch on the same row, never as tap coordinates.
 */
object TetherSwitchFinder {
    private const val MAX_NODES = 1_500
    private const val MAX_ASCENT = 5
    private const val MAX_LABEL_LENGTH = 60

    private val switchLabels = listOf(
        "chia sẻ kết nối qua usb",
        "chia sẻ kết nối usb",
        "chia sẻ mạng qua usb",
        "chia sẻ internet qua usb",
        "chia sẻ kết nối internet qua usb",
        "usb tethering",
        "usb internet sharing",
        "usb network sharing",
        "share network via usb",
        "share connection via usb",
    ).map(::normalize)

    /** Pages that lead to the switch when the opened page does not contain it. */
    private val pageLabels = listOf(
        "điểm phát sóng và chia sẻ kết nối",
        "điểm phát sóng di động và chia sẻ kết nối",
        "điểm truy cập và chia sẻ kết nối",
        "điểm phát sóng cá nhân",
        "chia sẻ kết nối",
        "kết nối và chia sẻ",
        "kết nối & chia sẻ",
        "hotspot & tethering",
        "hotspot and tethering",
        "personal hotspot",
        "connection & sharing",
        "connection and sharing",
        "tethering",
    ).map(::normalize)

    /** Rows that sit next to the USB switch on the tethering page. */
    private val siblingLabels = listOf(
        "chia sẻ kết nối qua bluetooth",
        "chia sẻ kết nối internet qua bluetooth",
        "chia sẻ mạng qua bluetooth",
        "bluetooth tethering",
        "chia sẻ kết nối qua ethernet",
        "ethernet tethering",
    ).map(::normalize)

    private val switchIds = listOf("usb_tether", "usb_tethering", "tether_usb")

    fun normalize(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFC)
            .lowercase(Locale.ROOT)
            .replace(Regex("[\\s\\u00A0]+"), " ")
            .trim()

    fun findSwitch(root: UiNode): TetherSwitch? {
        val nodes = flatten(root)
        nodes.firstOrNull { node ->
            node.checkable && node.visible && switchIds.any { node.resourceId?.substringAfterLast('/')?.startsWith(it) == true }
        }?.let { return toSwitch(it, it) }

        val labels = nodes.filter { it.visible && matches(it, switchLabels, exact = true) }
            .ifEmpty { nodes.filter { it.visible && matches(it, switchLabels, exact = false) } }
        return labels.firstNotNullOfOrNull(::switchForLabel)
    }

    /** True when [root] is the page that should contain the USB switch. */
    fun isTetheringPage(root: UiNode): Boolean =
        flatten(root).any { it.visible && matches(it, siblingLabels, exact = true) }

    /** A clickable row that opens the page holding the switch. */
    fun findPageEntry(root: UiNode): UiNode? {
        val nodes = flatten(root)
        for (label in pageLabels) {
            val node = nodes.firstOrNull { it.visible && matches(it, listOf(label), exact = true) } ?: continue
            clickableAncestor(node)?.takeIf { it.enabled && !it.checkable }?.let { return it }
        }
        return null
    }

    fun findScrollable(root: UiNode): UiNode? = flatten(root).firstOrNull { it.scrollable && it.visible }

    private fun switchForLabel(label: UiNode): TetherSwitch? {
        if (label.checkable) return toSwitch(label, label)
        var container = label.parent
        repeat(MAX_ASCENT) {
            val current = container ?: return null
            val toggles = flatten(current).filter { it.checkable && it.visible }
            when {
                toggles.size == 1 -> {
                    val toggle = toggles.single()
                    // A lone switch further up the page may belong to another row.
                    return if (current.checkable || sameRow(label, toggle)) toSwitch(toggle, label) else null
                }
                toggles.size > 1 -> {
                    val onRow = toggles.filter { sameRow(label, it) }
                    return onRow.singleOrNull()?.let { toSwitch(it, label) }
                }
            }
            container = current.parent
        }
        return null
    }

    private fun toSwitch(toggle: UiNode, label: UiNode): TetherSwitch? {
        val target = when {
            toggle.clickable -> toggle
            else -> clickableAncestor(toggle) ?: clickableAncestor(label)
        }
        // A greyed-out preference can lose its clickable flag; still report it as found but disabled.
        val enabled = toggle.enabled && label.enabled && target?.enabled == true
        return TetherSwitch(toggle, target ?: toggle, enabled)
    }

    private fun sameRow(label: UiNode, toggle: UiNode): Boolean {
        val center = (toggle.top + toggle.bottom) / 2
        val labelCenter = (label.top + label.bottom) / 2
        val labelHeight = (label.bottom - label.top).coerceAtLeast(1)
        return center in (label.top - labelHeight)..(label.bottom + labelHeight * 2) ||
            labelCenter in toggle.top..toggle.bottom
    }

    private fun clickableAncestor(node: UiNode): UiNode? {
        var current: UiNode? = node
        repeat(MAX_ASCENT + 1) {
            val candidate = current ?: return null
            if (candidate.clickable) return candidate
            current = candidate.parent
        }
        return null
    }

    private fun matches(node: UiNode, labels: List<String>, exact: Boolean): Boolean =
        sequenceOf(node.text, node.description).filterNotNull().any { raw ->
            if (raw.length > MAX_LABEL_LENGTH) return@any false
            val value = normalize(raw)
            labels.any { if (exact) value == it else value.contains(it) }
        }

    private fun flatten(root: UiNode): List<UiNode> {
        val result = ArrayList<UiNode>()
        val queue = ArrayDeque<UiNode>()
        queue.add(root)
        while (queue.isNotEmpty() && result.size < MAX_NODES) {
            val node = queue.removeFirst()
            result.add(node)
            queue.addAll(node.children)
        }
        return result
    }
}
