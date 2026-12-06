package com.archnote.core.data

import com.archnote.core.domain.PageClipboardSnapshot
import com.archnote.core.domain.PageClipboardStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PageClipboardStoreImpl @Inject constructor() : PageClipboardStore {
    private val _snapshot = MutableStateFlow<PageClipboardSnapshot?>(null)
    override val snapshot: StateFlow<PageClipboardSnapshot?> = _snapshot.asStateFlow()

    override fun set(snapshot: PageClipboardSnapshot) {
        _snapshot.value = snapshot
    }

    override fun clear() {
        _snapshot.value = null
    }

    override fun current(): PageClipboardSnapshot? = _snapshot.value
}
