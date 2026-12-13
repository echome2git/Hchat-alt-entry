package h.Hchat.hooks.items.linkparse

import h.Hchat.hooks.api.model.WeChatMessage
import h.Hchat.utils.KavaReflector

/** Captures an outgoing message row before the host write, then observes only its successful result. */
internal object LinkParseWriteGate {
    data class Capture(val id: Long, val native: Any)

    /** Fields copied on the host write thread. Database lookup must not happen here. */
    data class Snapshot(val id: Long, val talker: String)

    fun capture(enabled: Boolean, args: Array<Any?>): Capture? {
        if (!enabled) return null
        val id = (args.getOrNull(0) as? Number)?.toLong()?.takeIf { it > 0L } ?: return null
        val native = args.getOrNull(1) ?: return null
        return Capture(id, native)
    }

    fun snapshot(result: Int?, capture: Capture?): Snapshot? {
        if (result == null || result <= 0 || capture == null) return null
        val native = capture.native
        val status = KavaReflector.findFieldRecursive(native.javaClass, "field_status")?.get(native) as? Number
        val sent = KavaReflector.findFieldRecursive(native.javaClass, "field_isSend")?.get(native) as? Number
        if (status?.toInt() != 2 || sent?.toInt() != 1) return null
        val talker = KavaReflector.findFieldRecursive(native.javaClass, "field_talker")?.get(native) as? String
        if (talker.isNullOrBlank()) return null
        return Snapshot(capture.id, talker)
    }

    fun deliver(
        snapshot: Snapshot?,
        message: WeChatMessage?,
        accept: (WeChatMessage) -> Unit,
        onError: () -> Unit
    ) {
        try {
            if (snapshot == null || message == null) return
            if (!message.isOutgoing() || message.status != 2 || message.msgId != snapshot.id || message.talker != snapshot.talker) return
            accept(message)
        } catch (_: Throwable) {
            runCatching(onError)
        }
    }

    fun observe(
        result: Int?,
        capture: Capture?,
        lookup: (Long) -> WeChatMessage?,
        accept: (WeChatMessage) -> Unit,
        onError: () -> Unit
    ) {
        try {
            val copied = snapshot(result, capture) ?: return
            val message = lookup(copied.id) ?: return
            deliver(copied, message, accept, onError)
        } catch (_: Throwable) {
            runCatching(onError)
        }
    }
}
