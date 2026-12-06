package dev.margbug.mydouyin.core

internal class DouyinLiveTimeline {
    private val history = LinkedHashMap<Long, DouyinLiveMessage>()
    private val seen = LinkedHashSet<Long>()
    private val pending = ArrayDeque<DouyinLiveMessage>()
    private var anonymousId = 0L
    private var overlayEnabled = false

    fun append(batch: List<DouyinLiveMessage>): List<DouyinLiveMessage>? {
        var changed = false
        for (message in batch) {
            val item = if (message.id == 0L) message.copy(id = --anonymousId) else message
            if (message.id != 0L && !seen.add(message.id)) {
                val previous = history[message.id]
                if (previous != null && message.badges.isNotEmpty() && message.badges != previous.badges) {
                    history[message.id] = previous.copy(badges = message.badges)
                    changed = true
                }
                continue
            }
            history[item.id] = item
            if (overlayEnabled && pending.size < 64) pending.addLast(item)
            changed = true
        }
        while (history.size > 500) history.remove(history.keys.first())
        while (seen.size > 1600) seen.remove(seen.first())
        return if (changed) history.values.toList() else null
    }

    fun setOverlayEnabled(enabled: Boolean) {
        overlayEnabled = enabled
        if (!enabled) pending.clear()
    }

    fun nextOverlayMessage(): DouyinLiveMessage? = pending.removeFirstOrNull()
}
