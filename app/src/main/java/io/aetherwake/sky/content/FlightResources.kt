package io.aetherwake.sky.content

import java.util.concurrent.CancellationException

// Keep the original failure and all cleanup diagnostics. Cancellation must
// still escape the Stage guard even if a different operation failed first.
internal fun combineFailures(first:Throwable, next:Throwable):Throwable {
    if(first===next)return first
    if(next is CancellationException && first !is CancellationException) {
        next.addSuppressed(first)
        return next
    }
    first.addSuppressed(next)
    return first
}

internal fun closeAll(vararg steps:()->Unit) = steps.asList().releaseAll { it() }

internal inline fun <T> Iterable<T>.releaseAll(release:(T)->Unit) {
    var failure:Throwable?=null
    for(value in this) {
        try {
            release(value)
        } catch(e:Throwable) {
            failure=if(failure==null)e else combineFailures(failure,e)
        }
    }
    failure?.let { throw it }
}

internal inline fun <T> withRollback(rollback:()->Unit, build:()->T):T {
    try {
        return build()
    } catch(failure:Throwable) {
        try {
            rollback()
        } catch(cleanup:Throwable) {
            throw combineFailures(failure,cleanup)
        }
        throw failure
    }
}

/** Register each owner as soon as it is acquired, before the next fallible step. */
internal class FlightResources {
    private val releases=ArrayDeque<()->Unit>()

    fun <T> own(value:T, release:(T)->Unit):T {
        releases.addFirst { release(value) }
        return value
    }

    fun close() {
        val steps=releases.toTypedArray()
        releases.clear()
        closeAll(*steps)
    }

    companion object {
        inline fun <T> acquire(build:(FlightResources)->T):T {
            val resources=FlightResources()
            return withRollback(resources::close) { build(resources) }
        }
    }
}

/** One failure switches the Stage to an independent exit panel. Main thread only. */
internal class StageGuard(private val suspendFlight:()->Unit, private val showError:(Exception)->Unit) {
    var failed=false
        private set

    inline fun protect(block:()->Unit) {
        if(failed)return
        try {
            block()
        } catch(e:CancellationException) {
            throw e
        } catch(e:Exception) {
            fail(e)
        }
    }

    fun fail(error:Exception) {
        if(error is CancellationException)throw error
        if(failed)return
        failed=true
        try {
            suspendFlight()
        } catch(e:CancellationException) {
            throw e
        } catch(e:Exception) {
            combineFailures(error,e)
        }
        showError(error)
    }
}
