package io.aetherwake.sky.content

import io.aetherwake.sky.content.ControllerButtons.Press.ACTION
import io.aetherwake.sky.content.ControllerButtons.Press.CHANGE
import java.util.concurrent.FutureTask
import org.junit.Assert.*
import org.junit.Test

class ControllerButtonsTest {
    private val buttons=ControllerButtons()
    private val token=buttons.start()

    private fun sample(a:Boolean=false,x:Boolean=false,trigger:Boolean=false) =
        buttons.offer(token,a,x,trigger)

    @Test fun completeTapsAreOrderedAndConsumedOnlyOnce() {
        sample(x=true)
        sample()
        sample(a=true,x=true)
        sample(a=true,x=true)
        sample()
        sample(a=true)
        sample()
        assertEquals(listOf(CHANGE,ACTION,CHANGE,ACTION),buttons.take().presses)
        assertTrue(buttons.take().presses.isEmpty())
    }

    @Test fun providerDuringDispatchCannotChangeTheCurrentSnapshotOrLoseTheNextPress() {
        for(action in listOf(true,false)) {
            sample(a=action,x=!action)
            val frame=buttons.take()
            // The provider delivers a whole tap while the frame handles the first action.
            val provider=FutureTask {
                sample()
                sample(a=!action,x=action)
                sample()
            }
            Thread(provider).start()
            provider.get()
            assertEquals(listOf(if(action)ACTION else CHANGE),frame.presses)
            assertEquals(listOf(if(action)CHANGE else ACTION),buttons.take().presses)
            assertTrue(buttons.take().presses.isEmpty())
        }
    }

    @Test fun triggerTapsSurviveBetweenFramesWithOneWeaponSampleBeforeEachRelease() {
        val aim=SweepAim()
        repeat(2) {
            sample(trigger=true)
            sample()
        }
        for(held in listOf(true,false,true,false,false)) {
            aim.sample(.016f,0f,0f,buttons.take().trigger)
            assertEquals(held,aim.firing)
        }
        sample(trigger=true)
        repeat(5) { assertTrue(buttons.take().trigger) }
        sample()
        assertFalse(buttons.take().trigger)
    }

    @Test fun oldListenerCannotReleaseOrPressButtonsAfterRestart() {
        sample(a=true,x=true,trigger=true)
        buttons.stop()
        sample()
        val next=buttons.start()
        sample()
        buttons.offer(next,true,true,true)
        assertEquals(ControllerButtons.Frame(emptyList(),false),buttons.take())
        buttons.offer(next,false,false,false)
        sample(a=true,x=true,trigger=true)
        assertEquals(ControllerButtons.Frame(emptyList(),false),buttons.take())
        buttons.offer(next,true,true,true)
        assertEquals(ControllerButtons.Frame(listOf(ACTION,CHANGE),true),buttons.take())
        sample()
        assertEquals(ControllerButtons.Frame(emptyList(),true),buttons.take())
    }

    @Test fun trackingLossRequiresIndependentReleasesAndAColdLoadDiscardsOldEdges() {
        sample(a=true,x=true,trigger=true)
        buttons.disarm()
        sample(a=true,x=true,trigger=true)
        buttons.discard()
        repeat(10) {
            sample(a=true,x=true,trigger=true)
            assertEquals(ControllerButtons.Frame(emptyList(),false),buttons.take())
        }
        sample(x=true,trigger=true)
        sample(a=true,x=true,trigger=true)
        assertEquals(ControllerButtons.Frame(listOf(ACTION),false),buttons.take())
        sample(a=true)
        sample(a=true,x=true,trigger=true)
        assertEquals(ControllerButtons.Frame(listOf(CHANGE),true),buttons.take())
        sample()
        sample(a=true,x=true)
        buttons.discard()
        sample(a=true,x=true)
        assertEquals(ControllerButtons.Frame(emptyList(),false),buttons.take())
    }
}
