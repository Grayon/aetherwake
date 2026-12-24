package io.aetherwake.sky.content

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.util.Log
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.containers.closeStage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
fun HomeStage(galleryVisible:Boolean=false) {
    val localContext=LocalContext.current
    val context=localContext.applicationContext
    val activity=remember(localContext) { localContext.findActivity() }
    var recovery by remember(context) { mutableStateOf<RecoveryPose?>(null) }
    val failure=recovery
    if(failure!=null) {
        RecoveryStage(failure)
        return
    }

    // Abandoned composition owns only state. Acquire the ECS and audio owners
    // on the applying thread and dispose them independently of lifecycle changes.
    var current by remember(context) { mutableStateOf<FlightSession?>(null) }
    val guard=remember(context) {
        StageGuard({ current?.fail() }) { error ->
            recovery=current?.world?.recoveryPose ?: RecoveryPose()
            Log.e(FlightWorld.TAG,"Flight Stage unavailable",error)
        }
    }
    DisposableEffect(context) {
        guard.protect { current=FlightSession.open(context) }
        val owned=current
        onDispose { releaseStage { owned?.close() } }
    }
    val flight=current ?: return
    val requestTrackingPermissions=remember(activity,context,flight) {
        {
            val host=activity
            if(host!=null) {
                val missing=TrackingPermissions.ALL.filter {
                    ContextCompat.checkSelfPermission(context,it)!=PackageManager.PERMISSION_GRANTED
                }.toTypedArray()
                if(missing.isNotEmpty()) {
                    runCatching { ActivityCompat.requestPermissions(host,missing,TRACKING_PERMISSION_CODE) }
                        .onFailure { Log.w(FlightWorld.TAG,"Unable to request tracking permissions",it) }
                } else {
                    flight.refreshTrackingPermissions()
                }
            }
        }
    }
    LaunchedEffect(activity,flight) {
        requestTrackingPermissions()
    }
    val openSpecimen=rememberSpecimenLauncher(flight.paused)
    SideEffect { flight.world.browsing=galleryVisible }
    val owner=LocalLifecycleOwner.current
    val metre=LocalPhysicalLengthConverter.current.dpToLength(1.dp,LengthUnit.Meters)
    val menuSize=panelSize(640.dp,706.dp)
    val hudSize=panelSize(SweepAim.WIDTH_DP.dp,SweepAim.HEIGHT_DP.dp)
    val deckSize=panelSize(DeckBar.WIDTH_DP.dp,DeckBar.HEIGHT_DP.dp)
    DisposableEffect(flight,owner) {
        val observer=LifecycleEventObserver { _,event ->
            when(event) {
                Lifecycle.Event.ON_RESUME -> guard.protect { flight.resume() }
                Lifecycle.Event.ON_PAUSE -> guard.protect { flight.stop() }
                else -> Unit
            }
        }
        guard.protect { owner.lifecycle.addObserver(observer) }
        onDispose {
            releaseStage { closeAll({ owner.lifecycle.removeObserver(observer) },flight::stop) }
        }
    }
    SpatialView(attachments={
        AttachmentPanel("hangar",size=menuSize) { Hangar(flight,openSpecimen,requestTrackingPermissions) }
        AttachmentPanel("instruments",size=hudSize) { Instruments(flight) }
        AttachmentPanel("controls",size=deckSize) { Controls(flight) }
    },initial={ content,panels ->
        guard.protect {
            val world=flight.world
            content.addEntity(world.stage)
            world.attachPanels(checkNotNull(panels.entity("hangar")),
                checkNotNull(panels.entity("instruments")),checkNotNull(panels.entity("controls")),metre)
            world.prepare()
            if(!guard.failed)flight.markReady()
        }
    })
    LaunchedEffect(flight) {
        var last=withFrameNanos { it }
        while(isActive && !guard.failed) {
            val now=withFrameNanos { it }
            guard.protect { flight.update(((now-last)/1e9f).coerceIn(0f,.12f)) }
            last=now
        }
    }
}

private const val TRACKING_PERMISSION_CODE=1001

private tailrec fun Context.findActivity():Activity? = when(this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private inline fun releaseStage(close:()->Unit) {
    try {
        close()
    } catch(e:CancellationException) {
        throw e
    } catch(e:Exception) {
        Log.e(FlightWorld.TAG,"Stage cleanup failed",e)
    }
}

internal class RecoveryPose(
    val position:Vector3=Vector3(0f,1.45f,-2.32f),
    val heading:Quat=Quat(yAxis,0f)
)

// A broken or hidden hangar cannot be the only way out. This panel has
// no dependency on the flight root, model templates or a running draw loop.
@Composable
private fun RecoveryStage(pose:RecoveryPose) {
    val scope=rememberCoroutineScope()
    val size=panelSize(640.dp,406.dp)
    val metre=LocalPhysicalLengthConverter.current.dpToLength(1.dp,LengthUnit.Meters)
    SpatialView(attachments={
        AttachmentPanel("recovery",size=size) { FlightError { scope.launch { closeStage() } } }
    },initial={ content,panels ->
        try {
            val panel=checkNotNull(panels.entity("recovery"))
            panel.pose.setPosition(pose.position).setQuaternion(pose.heading)
                .setScaleVector(Vector3(1.23f/(640f*metre)))
            content.addEntity(panel)
        } catch(e:CancellationException) {
            throw e
        } catch(e:Exception) {
            Log.e(FlightWorld.TAG,"Cannot attach recovery panel",e)
            scope.launch { closeStage() }
        }
    })
}
