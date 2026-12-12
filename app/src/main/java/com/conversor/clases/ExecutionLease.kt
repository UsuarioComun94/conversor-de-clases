package com.conversor.clases

import java.util.concurrent.atomic.AtomicReference

/** Single-process exclusion across legacy extraction, ASR and the queue. */
internal object ExecutionLease {
    private val owner = AtomicReference<Any?>(null)
    val busy: Boolean get() = owner.get() != null

    fun acquire(): Any? {
        val token = Any()
        return if (owner.compareAndSet(null, token)) token else null
    }

    fun release(token: Any) {
        check(owner.compareAndSet(token, null)) { "Invalid execution lease" }
    }
}
