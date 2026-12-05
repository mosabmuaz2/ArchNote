package com.archnote.core.data

import com.archnote.core.domain.AppClipboardStore
import com.archnote.core.domain.InternalClipboardEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppClipboardStoreImpl @Inject constructor() : AppClipboardStore {
    private val _entry = MutableStateFlow<InternalClipboardEntry?>(null)
    override val entry: StateFlow<InternalClipboardEntry?> = _entry.asStateFlow()

    override fun set(entry: InternalClipboardEntry) {
        _entry.value = entry
    }

    override fun clear() {
        _entry.value = null
    }

    override fun current(): InternalClipboardEntry? = _entry.value
}
