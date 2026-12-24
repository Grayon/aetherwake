package io.aetherwake.sky.content

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.util.Log
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import com.pico.spatial.tracking.controller.ControllerTrackingProvider
import com.pico.spatial.tracking.eye.EyeTrackingProvider
import com.pico.spatial.tracking.hand.HandTrackingProvider
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import io.aetherwake.sky.*
import java.io.File
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import kotlin.math.roundToInt

internal data class Status(
    val objective:String="", val hp:Int=5, val score:Int=0, val combo:Int=0,
    val boss:Float=-1f, val danger:Boolean=false, val hurt:Boolean=false,
    val time:Float=0f, val chapter:GameChapter=GameChapter.NIGHT, val locks:Int=0,
    val bestChain:Int=0, val rate:Int=0, val hits:Int=0, val grade:String="",
    val report:Boolean=false, val cinematic:Boolean=true, val escort:Int=-1,
    val fought:Boolean=false, val songs:Int=0, val replies:Int=0, val assisted:Boolean=false
)
internal enum class Page { PORT, CHAPTERS, SETTINGS, CLIPS }

internal class FlightSession private constructor(context:Context, private val resources:FlightResources) {
    companion object {
        fun open(context:Context)=FlightResources.acquire { FlightSession(context,it) }
    }

    private val appContext=context.applicationContext
    private val pref=context.getSharedPreferences("flight",Context.MODE_PRIVATE)
    private val saved=FlightPreferences.read(pref.all)
    private val debuggable=(context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE)!=0
    val canPractice get()=debuggable
    private val head=HMDTrackingProvider()
    private val hands=ControllerTrackingProvider()
    private val eyes=EyeTrackingProvider()
    private val handTracker=HandTrackingProvider()
    private val pinch=HandPinchTrigger()
    private val buttons=ControllerButtons()
    private var listener:ControllerTrackingProvider.ControllerActionListener?=null
    private var eyesStarted=false
    private var handsStarted=false
    val world=resources.own(FlightWorld.create(debuggable),FlightWorld::close)
    private val audio=resources.own(FlightAudio.open(context,world.listener),FlightAudio::close)
    private var active=false
    private var closed=false
    var ready by mutableStateOf(false)
        private set
    var paused by mutableStateOf(false)
        private set
    var watching by mutableStateOf(false)
        private set
    var auto by mutableStateOf(saved.assisted)
        private set
    var eyeAim by mutableStateOf(saved.eyeAim)
        private set
    var eyePermGranted by mutableStateOf(hasPermission(TrackingPermissions.EYE))
        private set
    var handPermGranted by mutableStateOf(hasPermission(TrackingPermissions.HAND))
        private set
    var eyeTrackingLive by mutableStateOf(false)
        private set
    var muted by mutableStateOf(saved.muted)
        private set
    var best by mutableIntStateOf(saved.fullBest)
        private set
    var status by mutableStateOf(Status())
        private set
    var phase by mutableStateOf(GamePhase.TITLE)
        private set
    var page by mutableStateOf(Page.PORT)
    var chosen by mutableStateOf(GameChapter.NIGHT)
    var resumeAt by mutableStateOf(saved.savedChapter)
        private set
    private var hudTime=0f
    private var permPollTime=0f
    private var game=liveGame()
    private var wasCinematic=game.cinematic
    private var wasReport=game.showReport
    private var lastChapter=game.chapter
    private var warming by mutableStateOf<FutureTask<Pair<FlightPreview,Game>?>?>(null)
    val preparing get()=warming!=null
    private var preview by mutableStateOf<FlightPreview?>(null)
    val currentClip get()=preview?.clip
    val flying get()=phase!=GamePhase.TITLE && phase!=GamePhase.WON && phase!=GamePhase.LOST
    private fun liveGame(g:Game=Game())=g.apply { onCue={ audio.cue(it,g) } }
    private var center=true
    var controlsOpen by mutableStateOf(false)
        private set
    var deckGazeU by mutableFloatStateOf(.5f)
        private set
    var deckGazeV by mutableFloatStateOf(.5f)
        private set
    var deckGazeVisible by mutableStateOf(false)
        private set
    var deckHoveredSlot by mutableIntStateOf(-1)
        private set
    private val deckGate=DeckClickGate()
    var tracking by mutableStateOf(false)
        private set
    private var missingPoseTime=0f
    private val progress=FlightProgress { chapter ->
        resumeAt=chapter
        val edit=pref.edit()
        if(chapter==null)edit.remove("savedChapter") else edit.putInt("savedChapter",chapter.ordinal)
        edit.apply()
    }
    val canRetry get()=phase==GamePhase.LOST && game.canRetry

    init {
        warming=preparePreview(context)
    }

    fun markReady() {
        if(closed)throw CancellationException()
        buttons.discard()
        ready=true
    }

    private fun preparePreview(context:Context):FutureTask<Pair<FlightPreview,Game>?>? {
        if(!canPractice)return null
        val file=File(context.filesDir,"preview")
        if(!file.isFile)return null
        return warmUp { FlightPreview.consume(file) }
    }

    fun practice(clip:FlightClip,pilot:Boolean) {
        if(!canPractice || !ready || !tracking || preparing || !(paused || game.menu))return
        warming=warmUp { FlightPreview(clip,pilot) }
    }

    private fun warmUp(request:()->FlightPreview?):FutureTask<Pair<FlightPreview,Game>?> {
        return FutureTask<Pair<FlightPreview,Game>?> {
            try {
                request()?.let { it to it.prepare() }
            } catch(e:CancellationException) {
                throw e
            } catch(_:InterruptedException) {
                null
            } catch(e:Exception) {
                Log.w(FlightWorld.TAG,"Preview unavailable",e)
                null
            }
        }.also { Thread(it,"Aetherwake preview").start() }
    }

    private fun hasPermission(permission:String)=
        ContextCompat.checkSelfPermission(appContext,permission)==PackageManager.PERMISSION_GRANTED

    fun refreshTrackingPermissions() {
        eyePermGranted=hasPermission(TrackingPermissions.EYE)
        handPermGranted=hasPermission(TrackingPermissions.HAND)
        if(!active || closed)return
        if(eyeAim && eyePermGranted && !eyesStarted) {
            runCatching { eyes.start() }
                .onSuccess { eyesStarted=true }
                .onFailure { Log.w(FlightWorld.TAG,"Eye tracking unavailable",it) }
        } else if((!eyeAim || !eyePermGranted) && eyesStarted) {
            eyesStarted=false
            runCatching { eyes.stop() }
            eyeTrackingLive=false
        }
        if(handPermGranted && !handsStarted) {
            runCatching { handTracker.start() }
                .onSuccess { handsStarted=true }
                .onFailure { Log.w(FlightWorld.TAG,"Hand tracking unavailable",it) }
        } else if(!handPermGranted && handsStarted) {
            handsStarted=false
            pinch.reset()
            runCatching { handTracker.stop() }
        }
    }

    fun toggleEyeAim() {
        eyeAim=!eyeAim
        if(preview==null)pref.edit().putBoolean("eyeAim",eyeAim).apply()
        refreshTrackingPermissions()
    }

    private fun resetSceneTransitionTracking() {
        wasCinematic=game.cinematic
        wasReport=game.showReport
        lastChapter=game.chapter
    }

    private fun checkSceneInputTransitions() {
        val cinematicNow=game.cinematic
        val reportNow=game.showReport
        val chapterNow=game.chapter
        if(cinematicNow!=wasCinematic || reportNow!=wasReport || chapterNow!=lastChapter) {
            world.sweep.reset()
            pinch.reset()
            wasCinematic=cinematicNow
            wasReport=reportNow
            lastChapter=chapterNow
        }
    }

    private fun clearDeckState() {
        controlsOpen=false
        deckGazeVisible=false
        deckHoveredSlot=-1
        deckGate.reset()
    }

    private fun transition() {
        preview?.cancel()
        world.sweep.reset()
        pinch.reset()
        clearDeckState()
        page=Page.PORT
        paused=false
        world.clearActors()
        audio.reset()
    }
    fun retry() {
        if(!canRetry || !tracking)return
        transition()
        center=true
        game.retry()
        resetSceneTransitionTracking()
        sync()
    }
    fun launch(demo:Boolean,start:GameChapter=chosen) {
        if(!ready || !tracking)return
        transition()
        center=true
        progress.begin(start,demo,preview!=null)
        watching=demo
        chosen=start
        game.start(start)
        resetSceneTransitionTracking()
        if(debuggable)Log.i(FlightWorld.TAG,"Launch $start spectator=$demo assist=$auto")
        sync()
    }
    fun takeOver() {
        if(watching) {
            watching=false
            progress.takeOver(game.chapter,game.phase,preview!=null)
            if(paused)pause()
        }
    }
    fun home() {
        transition()
        center=true
        if(preview!=null) {
            preview=null
            val restored=FlightPreferences.read(pref.all)
            auto=restored.assisted
            muted=restored.muted
            eyeAim=restored.eyeAim
            refreshTrackingPermissions()
        }
        watching=false
        progress.end()
        game=liveGame()
        resetSceneTransitionTracking()
        chosen=GameChapter.NIGHT
        sync()
    }
    fun pause() {
        if(flying && (!paused || tracking)) {
            paused=!paused
            world.sweep.reset()
            pinch.reset()
            clearDeckState()
            if(debuggable)Log.i(FlightWorld.TAG,"Flight pause=$paused time=${game.time} chapter=${game.chapter}")
            page=Page.PORT
            if(paused)sync()
        }
    }
    fun center() { center=true }
    fun activateDeckSlot(slot:Int,fromHardware:Boolean=false) {
        if(!flying || paused)return
        if(!fromHardware && !deckGate.allowComposeClick())return
        world.sweep.reset()
        when(slot) {
            0 -> pause()
            1 -> if(watching)takeOver() else assist()
            2 -> center()
            3 -> home()
        }
    }
    fun sound() {
        muted=!muted
        if(preview==null)pref.edit().putBoolean("mute",muted).apply()
    }
    fun assist() {
        auto=!auto
        if(preview==null)pref.edit().putBoolean("assisted",auto).apply()
        if(flying && !paused)sync()
    }
    fun resume() {
        if(active || closed)return
        val token=buttons.start()
        val callback=ControllerTrackingProvider.ControllerActionListener { input ->
            buttons.offer(token,input.right.aButtonPressed,input.left.xButtonPressed,
                input.right.triggerPressed || input.left.triggerPressed)
        }
        listener=callback
        active=true
        withRollback(::stop) {
            hands.addControllerActionListener(callback)
            hands.start()
            head.start()
            audio.resume()
        }
        refreshTrackingPermissions()
    }

    fun stop() {
        if(!active)return
        active=false
        buttons.stop()
        val callback=listener
        listener=null
        missingPoseTime=0f
        tracking=false
        eyeTrackingLive=false
        world.sweep.reset()
        pinch.reset()
        clearDeckState()
        val stopEyes=eyesStarted
        val stopHands=handsStarted
        eyesStarted=false
        handsStarted=false
        if(flying) {
            paused=true
            if(debuggable)Log.i(FlightWorld.TAG,"Flight suspended time=${game.time} chapter=${game.chapter}")
        }
        closeAll(audio::suspendAll,
            { if(stopEyes)runCatching { eyes.stop() } },
            { if(stopHands)runCatching { handTracker.stop() } },
            { if(callback!=null)hands.removeControllerActionListener(callback) },
            { hands.stop() }, { head.stop() })
    }

    fun fail() {
        ready=false
        paused=true
        stop()
    }

    fun update(dt:Float) {
        if(!active || !world.panelsAttached)return
        val pose=head.latestData?.hmdPose
        val valid=pose!=null && pose.rotation.isFinite() && pose.rotation.length()>.9f &&
            pose.position.x.isFinite() && pose.position.y.isFinite() && pose.position.z.isFinite()
        val pending=warming
        if(!ready || pending!=null && !pending.isDone) {
            // Initialise the flight origin as soon as tracking is valid.
            // A held button during the cold load must not launch a flight.
            if(valid && !ready)world.preview(pose.position,pose.rotation)
            buttons.discard()
            return
        }
        if(!valid) {
            missingPoseTime+=dt
            if(missingPoseTime>.32f) {
                if(tracking)buttons.disarm() else buttons.discard()
                tracking=false
                world.sweep.reset()
                if(flying)paused=true
                world.draw(game,0f,paused)
                audio.mix(game,0f,true,muted)
            }
            return
        }
        if(!tracking) {
            buttons.discard()
            // Re-align height & forward frame when headset tracking resumes (e.g. put back on seated/standing).
            center=true
            refreshTrackingPermissions()
        }
        missingPoseTime=0f
        tracking=true
        if((eyeAim && !eyesStarted) || !handsStarted) {
            permPollTime+=dt
            if(permPollTime>=.5f) {
                permPollTime=0f
                refreshTrackingPermissions()
            }
        } else permPollTime=0f
        val eyeData=if(eyesStarted && eyeAim)runCatching { eyes.latestData }.getOrNull() else null
        val inMenu=!flying || paused
        world.follow(
            pose.position,pose.rotation,center,dt,inMenu,
            eyeData?.eyePose?.position,eyeData?.eyePose?.rotation,eyeData?.timestamp ?: 0L,
            eyesStarted && eyeAim
        )
        if(world.eyeActive!=eyeTrackingLive)eyeTrackingLive=world.eyeActive
        if(world.lookingDown!=controlsOpen)controlsOpen=world.lookingDown
        val hoveredSlot=if(inMenu)-1 else world.deckHoveredSlot
        if(hoveredSlot!=deckHoveredSlot)deckHoveredSlot=hoveredSlot
        val showDeckGaze=!inMenu && world.deckGazeVisible
        if(showDeckGaze!=deckGazeVisible)deckGazeVisible=showDeckGaze
        if(showDeckGaze) {
            val qu=(world.deckGazeU*450f).roundToInt()/450f
            val qv=(world.deckGazeV*56f).roundToInt()/56f
            if(qu!=deckGazeU)deckGazeU=qu
            if(qv!=deckGazeV)deckGazeV=qv
        }
        center=false
        if(pending!=null) {
            warming=null
            // Never wait for simulation on the frame thread. isDone and a
            // valid pose were both required before reaching this point.
            val result=try {
                pending.get()
            } catch(e:ExecutionException) {
                throw (e.cause as? CancellationException ?: e)
            }
            result?.let { (request,prepared) ->
                transition()
                preview=request
                progress.end()
                watching=!request.pilot
                if(request.pilot)auto=false
                game=liveGame(prepared)
                resetSceneTransitionTracking()
                chosen=game.chapter
                buttons.discard()
                sync()
                if(debuggable)Log.i(FlightWorld.TAG,"Preview ${request.name} time=${game.time} end=${request.end} spectator=$watching")
                world.draw(game,0f,false,pose.position)
                audio.mix(game,0f,false,muted)
                return
            }
        }
        val frame=buttons.take()
        for(press in frame.presses)when(press) {
            ControllerButtons.Press.ACTION -> when {
                page!=Page.PORT -> page=Page.PORT
                flying -> pause()
                preview!=null -> practice(checkNotNull(currentClip),!watching)
                canRetry -> retry()
                else -> launch(false,resumeAt ?: GameChapter.NIGHT)
            }
            ControllerButtons.Press.CHANGE -> when {
                flying && watching -> takeOver()
                flying -> assist()
                page==Page.PORT && preview!=null -> practice(checkNotNull(currentClip),true)
                page==Page.PORT -> launch(true,GameChapter.NIGHT)
            }
        }
        if(!paused) {
            checkSceneInputTransitions()
            val step=preview?.delta(game.time,dt) ?: dt
            val deckSlot=if(flying)world.deckHoveredSlot else -1
            val canPinch=flying && (deckSlot>=0 || (!watching && !game.cinematic && !game.showReport))
            if(canPinch && handsStarted) {
                val hd=runCatching { handTracker.latestData }.getOrNull()
                pinch.update(
                    step,
                    hd?.leftPinch?.isReady==true,hd?.leftPinch?.pinchValue ?: 0f,
                    hd?.rightPinch?.isReady==true,hd?.rightPinch?.pinchValue ?: 0f,
                    auto && deckSlot<0
                )
            } else {
                pinch.reset()
            }
            val deckPressed=pinch.pinched || frame.trigger
            val clickedSlot=deckGate.update(step,deckSlot,deckPressed)
            if(clickedSlot>=0) {
                if(frame.trigger)buttons.discard()
                activateDeckSlot(clickedSlot,fromHardware=true)
            }
            if(!paused && flying) {
                if(watching) {
                    game.step(step,game.demoAimX,game.demoAimY,false,true)
                } else {
                    val sweep=world.sweep
                    val blockFire=deckSlot>=0 || world.deckGazeOnBar || deckGate.suppressingWeapon
                    if(blockFire) {
                        sweep.reset()
                        sweep.sample(step,world.aimX,world.aimY,false,world.eyeActive,false)
                    } else {
                        sweep.sample(step,world.aimX,world.aimY,frame.trigger,world.eyeActive,pinch.pinched)
                    }
                    game.step(step,sweep.x,sweep.y,sweep.firing,auto,world.eyeActive)
                }
                checkSceneInputTransitions()
                if(!game.menu && preview?.due(game.time)==true) {
                    audio.finishPractice(game.time)
                    if(debuggable)Log.i(FlightWorld.TAG,"Preview ${preview?.name} complete time=${game.time}")
                    pause()
                }
            }
        } else {
            deckGate.reset()
        }
        world.draw(game,if(paused)0f else dt,paused,pose.position)
        hudTime+=dt
        if(game.phase!=phase || game.chapter!=status.chapter || (!paused && flying && hudTime>=.075f))sync()
        audio.mix(game,dt,paused,muted,world.downstroke)
    }

    private fun sync() {
        if(phase!=game.phase || game.chapter!=status.chapter) {
            phase=game.phase
            if(debuggable)Log.i(FlightWorld.TAG,"Phase $phase chapter=${game.chapter} demo=$watching time=${game.time} score=${game.score} hp=${game.hp} chain=${game.bestChain}")
            if(progress.ranked && phase==GamePhase.WON && game.score>best) {
                best=game.score
                pref.edit().putInt("fullBest",best).apply()
            }
            progress.record(game.chapter,phase,watching,preview!=null)
        }
        hudTime=0f
        val objective=if(watching && game.time in 45f..<51.5f) "观赏航程 · 按 X 或暂停后接管飞龙" else game.objective
        status=Status(objective,game.hp,game.score,game.combo,
            if(game.bossActive)game.bossHp else -1f,game.danger>.36f || game.beamWarning,game.lastHurt>.18f,
            game.time,game.chapter,game.lockCount,game.bestChain,game.killRate,game.hits,game.grade,
            game.showReport,game.cinematic || (game.time in 98.55f..104.7f && game.danger<=0f && !game.locked),if(game.escorting)game.escortHp else -1,
            game.fought,game.songs,game.replies,auto && !watching)
    }

    fun close() {
        if(closed)return
        closed=true
        val pending=warming
        warming=null
        closeAll({ pending?.cancel(true) },::stop,resources::close)
    }
}
