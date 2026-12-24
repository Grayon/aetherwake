package io.aetherwake.sky.content

import android.util.Log
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.RawMeshBufferWriter

/** A busy Stage may return false when all writable slots are in flight.
 * Count attempted submissions, not draws. Only submit consumes a wait slot,
 * so an invisible surface cannot shorten the retry interval. */
internal class MeshUpload(private val report: (misses: Int, wait: Int) -> Unit) {
    constructor(label: String) : this({ misses, wait ->
        if (wait == 0) Log.i(FlightWorld.TAG, "$label mesh recovered after $misses missed updates")
        else Log.w(FlightWorld.TAG, "$label mesh not ready, retrying after $wait frames")
    })

    private var misses = 0
    private var wait = 0
    val ready get() = wait == 0

    inline fun submit(resource: MeshResource, writer: RawMeshBufferWriter, pack: () -> Unit = {}) =
        submit {
            pack()
            resource.updateRawMeshVertexBuffer(0, writer)
        }

    inline fun submit(packAndUpload: () -> Boolean): Boolean {
        if (!ready) {
            wait--
            return false
        }
        if (packAndUpload()) {
            if (misses != 0) report(misses, 0)
            misses = 0
            return true
        }
        misses++
        wait = minOf(1 shl minOf(misses, 6), 60)
        if (misses == 1 || misses % 30 == 0) report(misses, wait)
        return false
    }
}
