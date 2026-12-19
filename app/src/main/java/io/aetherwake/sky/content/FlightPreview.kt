package io.aetherwake.sky.content

import io.aetherwake.sky.Game
import io.aetherwake.sky.GameChapter
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/** Display and command line share the same rehearsal points. */
internal enum class FlightClip(val key:String,val label:String,val start:Int,val end:Int) {
    DOCK("dock","栈桥",0,18), LOCK("lock","锁定",47,67),
    IMPACT("impact","近爆",323,343), SHIP("ship","断舰",480,498),
    KUN("kun","鲸眼",590,610), ICE("ice","冰庭",1174,1194),
    LAVA("lava","熔岩",1590,1610), ECLIPSE("eclipse","日轮",2005,2024)
}

/** One debug take, timed by the same clock as the encounter. */
internal class FlightPreview private constructor(
    val clip:FlightClip,
    val pilot:Boolean,
    val start:Float,
    val end:Float,
    val name:String
) {
    constructor(clip:FlightClip,pilot:Boolean):this(clip,pilot,clip.start.toFloat(),clip.end.toFloat(),clip.key)

    private var armed=true

    // This game belongs exclusively to the worker until it returns. Leave
    // Game.onCue at its no-op default throughout the silent lead-in.
    fun prepare():Game {
        val game=Game()
        game.start(GameChapter.entries.last { it.start<=start })
        repeat(((start-game.time)*60).roundToInt()) {
            if(Thread.currentThread().isInterrupted)throw InterruptedException()
            game.step(1f/60,game.demoAimX,game.demoAimY,false,true)
            check(!game.menu) { "Preview $name ended early at ${game.time}" }
        }
        return game
    }

    fun delta(time:Float,dt:Float)=if(armed)minOf(dt,(end-time).coerceAtLeast(0f)) else dt

    fun due(time:Float):Boolean {
        if(!armed || time<end)return false
        armed=false
        return true
    }

    fun cancel() { armed=false }

    companion object {
        fun consume(file:File):FlightPreview? {
            if(!file.isFile)return null
            val text=if(file.length() in 1L..64L)file.readText() else ""
            // Only the session that consumed the request can start it. Reject
            // malformed input once rather than retrying on every cold start.
            if(!file.delete())return null
            val line=text.removeSuffix("\n").removeSuffix("\r").trim(' ','\t')
            if(line.isEmpty())return null
            val fields=line.split(Regex("[ \\t]+"))
            if(fields[0]=="range") {
                if(fields.size !in 3..4 || fields.size==4 && fields[3]!="pilot")return null
                val from=fields[1].toFloatOrNull() ?: return null
                val to=fields[2].toFloatOrNull() ?: return null
                if(!from.isFinite() || !to.isFinite() || from<0f || to<=from || to>Game.DURATION)return null
                val nearest=FlightClip.entries.minBy { abs(it.start-from) }
                return FlightPreview(nearest,fields.size==4,from,to,"range_${fields[1]}_${fields[2]}")
            }
            if(fields.size>2 || fields.size==2 && fields[1]!="pilot")return null
            val clip=FlightClip.entries.firstOrNull { it.key==fields[0] } ?: return null
            return FlightPreview(clip,fields.size==2)
        }
    }
}
