package com.example.storage

import com.example.domain.model.SharedTextItem
import com.example.domain.model.TextSender
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class TextShareRepository {

    companion object {
        const val MAX_TEXT_LENGTH = 50_000
        const val MAX_STORED_ITEMS = 200
    }

    private val items = ConcurrentHashMap<String, SharedTextItem>()
    private val _texts = MutableStateFlow<List<SharedTextItem>>(emptyList())
    val texts: StateFlow<List<SharedTextItem>> = _texts.asStateFlow()

    fun addText(
        rawContent: String,
        sender: TextSender,
        senderLabel: String = if (sender == TextSender.HOST) "Android Host" else "Web Client",
    ): SharedTextItem? {
        val cleaned = rawContent
            .replace("\u0000", "")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        if (cleaned.isBlank() || cleaned.length > MAX_TEXT_LENGTH) return null

        val safeLabel = senderLabel
            .replace("\u0000", "")
            .trim()
            .ifBlank { if (sender == TextSender.HOST) "Android Host" else "Web Client" }
            .take(64)

        val item = SharedTextItem(
            id = UUID.randomUUID().toString(),
            content = cleaned,
            sender = sender,
            senderLabel = safeLabel,
            createdAtMs = System.currentTimeMillis(),
        )
        items[item.id] = item
        trimOverflowIfNeeded()
        emitSorted()
        return item
    }

    fun getTextById(id: String): SharedTextItem? = items[id]

    fun togglePinText(id: String): SharedTextItem? {
        val current = items[id] ?: return null
        val updated = current.copy(isPinned = !current.isPinned)
        items[id] = updated
        emitSorted()
        return updated
    }

    fun toggleArchiveText(id: String): SharedTextItem? {
        val current = items[id] ?: return null
        val nowArchived = !current.isArchived
        val updated = current.copy(
            isArchived = nowArchived,
            isPinned = if (nowArchived) false else current.isPinned,
        )
        items[id] = updated
        emitSorted()
        return updated
    }

    fun deleteText(id: String): Boolean {
        val removed = items.remove(id) != null
        if (removed) emitSorted()
        return removed
    }

    fun deleteTexts(ids: Set<String>): Int {
        if (ids.isEmpty()) return 0
        var count = 0
        for (id in ids) {
            if (items.remove(id) != null) {
                count++
            }
        }
        if (count > 0) emitSorted()
        return count
    }

    fun deleteAllUnpinnedUnarchived(): Int {
        val toRemove = items.values
            .filter { !it.isPinned && !it.isArchived }
            .map { it.id }
        if (toRemove.isEmpty()) return 0
        var count = 0
        for (id in toRemove) {
            if (items.remove(id) != null) {
                count++
            }
        }
        if (count > 0) emitSorted()
        return count
    }

    fun clearAll() {
        items.clear()
        emitSorted()
    }

    private fun trimOverflowIfNeeded() {
        if (items.size <= MAX_STORED_ITEMS) return
        val toRemove = items.values
            .filter { !it.isPinned }
            .sortedBy { it.createdAtMs }
            .take((items.size - MAX_STORED_ITEMS).coerceAtLeast(0))
        toRemove.forEach { items.remove(it.id) }
    }

    private fun emitSorted() {
        _texts.value = items.values.sortedWith(
            compareByDescending<SharedTextItem> { it.isPinned && !it.isArchived }
                .thenByDescending { it.createdAtMs }
        )
    }
}
