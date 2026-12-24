package io.aetherwake.sky.content

import kotlinx.coroutines.launch
import com.pico.spatial.ui.platform.containers.closeStage
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import io.aetherwake.sky.Game
import io.aetherwake.sky.GameChapter
import io.aetherwake.sky.GamePhase.*
import io.aetherwake.sky.R
import kotlin.math.max
import kotlin.math.min

private val paper=Color(0xFFFFF5D9)
private val gold=Color(0xFFFFD28E)
private val ice=Color(0xFFAFF3FF)
private val red=Color(0xFFFFAE7D)
private val ink=Color(0xFF071326)
private val type=FontFamily(Font(R.font.serif))
private val brush=FontFamily(Font(R.font.brush))
private val shade=Shadow(Color(0xF0030C1A),Offset(0f,2f),8f)
// Elliptical ink wash. The centre retains contrast over bright cloud
// tops and ice. Both axes fade to zero before reaching a panel edge.
private fun Modifier.wash(strength:Float=.61f) = drawWithCache {
    val r=size.width*.5f
    val stretch=size.height/size.width.coerceAtLeast(1f)
    val brush=Brush.radialGradient(0f to ink.copy(strength),
        .56f to ink.copy(strength*.87f), .84f to ink.copy(strength*.22f),
        1f to Color.Transparent,center=Offset(r,size.height*.5f),radius=r.coerceAtLeast(1f))
    onDrawBehind {
        if(r>0f)scale(1f,stretch) { drawCircle(brush,r) }
    }
}
private fun Int.two()=toString().padStart(2,'0')
private fun clock(value:Float)=(value.toInt()/60).two()+":"+(value.toInt()%60).two()

@Composable
private fun Letter(label:String,size:Int=30,color:Color=paper,space:Int=2,
                   font:FontFamily=type,modifier:Modifier=Modifier) {
    Text(label,modifier=modifier,color=color,
        style=PicoTheme.typography.titleMedium.copy(fontSize=size.sp,lineHeight=(size*1.36f).sp,
            letterSpacing=space.sp,fontFamily=font,shadow=shade))
}

@Composable
private fun Gem(fill:Boolean=true,color:Color=gold,diameter:Int=12) {
    val box=Modifier.size(diameter.dp).rotate(45f)
    Box(if(fill)box.background(color) else box.border(1.dp,color))
}

@Composable
private fun Choice(label:String,hero:Boolean=false,width:Int=326,height:Int=71,
                   detail:String="",onClick:()->Unit) {
    val tone=if(hero)gold else paper
    Row(Modifier.size(width.dp,height.dp).spatialHoverEffect()
        .clickable(role=Role.Button,onClick=onClick),verticalAlignment=Alignment.CenterVertically) {
        val wide=width>=290
        if(wide) {
            Box(Modifier.width(46.dp),contentAlignment=Alignment.Center) {
                Gem(hero,tone,if(hero)13 else 9)
            }
        }
        Letter(label,if(hero)34 else 30,tone,if(wide)6 else 2)
        if(detail.isNotEmpty()) {
            Spacer(Modifier.width(20.dp))
            Letter(detail,22,tone.copy(alpha=.86f),1)
        }
    }
}

@Composable
private fun Rule(w:Int=407) {
    Box(Modifier.width(w.dp).height(1.dp)
        .background(Brush.horizontalGradient(listOf(gold.copy(alpha=.8f),Color.Transparent))))
}

@Composable
private fun Logotype() {
    Letter("逐鲸",126,paper,31)
}

@Composable
private fun MainChoices(s:FlightSession) {
    val scope=rememberCoroutineScope()
    Column(Modifier.width(430.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        Logotype()
        Spacer(Modifier.height(44.dp))
        for(label in listOf("开始","观看","操作说明","退出")) {
            Box(Modifier.size(286.dp,78.dp).spatialHoverEffect()
                .clickable(role=Role.Button) {
                    when(label) {
                        "开始" -> s.launch(false,GameChapter.NIGHT)
                        "观看" -> s.launch(true,GameChapter.NIGHT)
                        "操作说明" -> s.page=Page.SETTINGS
                        else -> scope.launch { closeStage() }
                    }
                },contentAlignment=Alignment.Center) {
                Letter(label,34,if(label=="开始")gold else paper,if(label.length>2)8 else 18)
            }
        }
    }
}



@Composable
private fun ChapterChoices(s:FlightSession) {
    var second by remember { mutableStateOf(s.status.chapter.start>=997f) }
    val list=GameChapter.entries.filter { (it.start>=997f)==second }
    Letter(if(second)"下篇   蚀日" else "上篇   捕鲸舰队",49,gold,5)
    Spacer(Modifier.height(10.dp))
    Letter("选择章节将从该章重新开始",25)
    Spacer(Modifier.height(16.dp))
    Rule(524)
    for(row in list.chunked(2)) {
        Row(Modifier.height(76.dp),verticalAlignment=Alignment.CenterVertically) {
            for(c in row) {
                val selected=c==s.status.chapter
                Row(Modifier.size(267.dp,72.dp).spatialHoverEffect().clickable(role=Role.Button) {
                    s.launch(s.watching,c)
                },verticalAlignment=Alignment.CenterVertically) {
                    Gem(selected,if(selected)gold else paper.copy(.69f),10)
                    Spacer(Modifier.width(18.dp))
                    Letter(c.title,33,if(selected)gold else paper,5)
                    Spacer(Modifier.width(14.dp))
                    Letter(clock(c.start),22,paper.copy(.81f),0)
                }
            }
        }
    }
    Rule(524)
    Spacer(Modifier.height(16.dp))
    Row {
        if(GameChapter.entries.size>8)Choice(if(second)"查看上篇" else "查看下篇",true,266) {second=!second}
        Choice("返回",width=180) {s.page=Page.PORT}
    }
}

@Composable
private fun ClipChoices(s:FlightSession) {
    var pilot by remember { mutableStateOf(!s.watching) }
    Letter("片段练习",49,gold,5)
    Spacer(Modifier.height(10.dp))
    Letter("结束当前航程，练习不改存档",25)
    Letter(if(pilot)"手动驾驶 · 到点暂停" else "观看演示 · 到点暂停",25,ice)
    Spacer(Modifier.height(16.dp))
    Rule(524)
    for(row in FlightClip.entries.chunked(2)) {
        Row {
            for(clip in row)Choice(clip.label,clip==s.currentClip,260,76,clock(clip.start.toFloat())) {
                s.practice(clip,pilot)
            }
        }
    }
    Rule(524)
    Spacer(Modifier.height(16.dp))
    Row {
        Choice(if(pilot)"切到观看" else "切到手动",true,266) { pilot=!pilot }
        Choice("返回",width=180) { s.page=Page.PORT }
    }
}

@Composable
private fun Options(s:FlightSession,requestTrackingPermissions:()->Unit) {
    Letter("操作与设置",44,gold,5)
    Spacer(Modifier.height(10.dp))
    Rule(526)
    Spacer(Modifier.height(10.dp))
    Letter("无手柄 · 眼追扫锁，任一手捏住不放、松手齐射",23,gold,0)
    Spacer(Modifier.height(6.dp))
    Letter("连锁技巧 · 扫多机或原地盯住重甲，最多叠满八锁",23,paper,0)
    Spacer(Modifier.height(6.dp))
    Letter("双手柄 · 按住任一扳机扫过标记，松手即发射",23,paper,0)
    Spacer(Modifier.height(6.dp))
    Letter("纯眼神 · 开启下方「自动齐射」无须捏手或按扳机",23,paper,0)
    Spacer(Modifier.height(6.dp))
    Letter("暂停/高度 · 按 A 或低头暂停；坐站切换自动齐眼高",22,ice,0)
    Spacer(Modifier.height(12.dp))
    Rule(526)
    Spacer(Modifier.height(6.dp))
    val eyeDetail=when {
        !s.eyeAim -> "当前头控"
        !s.eyePermGranted -> "点击授权"
        s.eyeTrackingLive -> "眼追生效中"
        else -> "等待眼动"
    }
    Choice(if(s.eyeAim && !s.eyePermGranted)"授权眼手追踪" else if(s.eyeAim)"关闭眼动瞄准" else "开启眼动瞄准",
        true,526,64,detail=eyeDetail) {
        if(s.eyeAim && (!s.eyePermGranted || !s.handPermGranted)) requestTrackingPermissions()
        else {
            s.toggleEyeAim()
            if(s.eyeAim && (!s.eyePermGranted || !s.handPermGranted)) requestTrackingPermissions()
        }
    }
    Choice(if(s.auto)"关闭辅助" else "自动齐射",false,526,64,detail=if(s.auto)"辅助已开" else "当前手动") { s.assist() }
    Row {
        Choice(if(s.muted)"开启声音" else "静音",width=243,height=64,onClick=s::sound)
        Choice("回正视角",width=262,height=64,onClick=s::center)
    }
    if(s.best>0)Letter("全程最高分    ${s.best}",24,gold)
    Spacer(Modifier.height(10.dp))
    Choice("返回",width=233,height=64) { s.page=Page.PORT }
}

@Composable
private fun Report(st:Status) {
    if(!st.fought) {
        Column {
            if(st.songs>0) Letter("鲸歌回应    ${st.replies} / ${st.songs}",39,gold,3)
            Letter("得分    ${st.score}",28,paper,2)
        }
        return
    }
    Row(verticalAlignment=Alignment.CenterVertically) {
        Letter(st.grade,120,gold,1)
        Spacer(Modifier.width(32.dp))
        Column {
            Letter("击落   ${st.rate}%      受击   ${st.hits}",27,space=1)
            Letter("最高锁定   ${st.bestChain}     得分   ${st.score}",27,space=1)
        }
    }
}

@Composable
private fun InPort(s:FlightSession,openSpecimen:()->Unit) {
    val st=s.status
    val finished=s.phase==WON
    val name=when(s.phase) {
        WON -> "鲸归星海"
        LOST -> st.objective
        else -> "暂停飞行"
    }
    Letter(name,58,paper,5)
    Spacer(Modifier.height(15.dp))
    Letter(st.chapter.title+"    "+clock(st.time)+"   /   "+clock(Game.DURATION),28,gold,2)
    Spacer(Modifier.height(12.dp))
    val clip=s.currentClip
    if(clip!=null)Letter(clip.label+"练习   "+(if(s.watching)"观看" else "手动")+"   "+(clip.end-clip.start)+" 秒",24,ice)
    else if(s.watching)Letter("观赏航程",24,ice)
    if(!s.paused)Report(st) else Letter("得分   ${st.score}     连击   ${st.combo}",28)
    Spacer(Modifier.height(10.dp))
    Rule()
    Spacer(Modifier.height(12.dp))
    if(s.paused) {
        if(clip!=null)Row {
            Choice("再练本段",true,245) { s.practice(clip,!s.watching) }
            Choice("继续飞行",width=245,onClick=s::pause)
        } else Choice("继续飞行",true,onClick=s::pause)
        if(s.watching)Choice("接管飞龙",onClick=s::takeOver)
        Row {
            val width=if(s.canPractice && clip==null)175 else 245
            if(clip==null)Choice("章节选择",width=width) { s.page=Page.CHAPTERS }
            if(s.canPractice)Choice("片段练习",width=width) { s.page=Page.CLIPS }
            Choice("生灵图鉴",width=width,onClick=openSpecimen)
        }
        val saved=s.resumeAt
        if(clip==null && saved!=null && saved!=st.chapter)Choice("继续航程",width=470,detail=saved.title){s.launch(false,saved)}
    } else if(clip!=null) {
        Choice("再练本段",true) { s.practice(clip,!s.watching) }
        Choice("片段练习") { s.page=Page.CLIPS }
    } else if(s.canRetry) {
        Choice("从本关重试",true,400,onClick=s::retry)
    } else if(finished) {
        Choice("再次启程",true) { s.launch(false,GameChapter.NIGHT) }
    }
    Choice("操作与设置") {s.page=Page.SETTINGS}
    Choice("主菜单",onClick=s::home)
}

@Composable
internal fun FlightError(exit:()->Unit) {
    Column(Modifier.fillMaxSize().wash(.9f),verticalArrangement=Arrangement.Center,
        horizontalAlignment=Alignment.CenterHorizontally) {
        Logotype()
        Letter("场景加载失败，请重新打开应用",27,gold)
        Spacer(Modifier.height(18.dp))
        Choice("退出",hero=true,width=170,onClick=exit)
    }
}

@Composable
internal fun Hangar(s:FlightSession,openSpecimen:()->Unit,requestTrackingPermissions:()->Unit={}) {
    // Keep the hidden pause panel out of the flight HUD's state reads.
    if(s.flying && !s.paused)return
    val dark=s.paused || s.phase!=TITLE || s.page!=Page.PORT
    val curtain=if(dark)Modifier.background(Brush.horizontalGradient(
        0f to ink.copy(.06f), .085f to ink.copy(.79f), .27f to ink.copy(.88f),
        .74f to ink.copy(.81f), .92f to ink.copy(.72f), 1f to Color.Transparent)) else Modifier
    Box(Modifier.fillMaxSize().then(curtain),contentAlignment=Alignment.CenterStart) {
        Column(Modifier.fillMaxWidth().padding(start=57.dp)) {
            when {
                !s.ready || !s.tracking -> {
                    // Reserve the three menu rows to avoid a title jump at readiness.
                    Column(Modifier.width(430.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                        Logotype()
                        Spacer(Modifier.height(60.dp))
                        Box(Modifier.fillMaxWidth().height(258.dp),contentAlignment=Alignment.TopCenter) {
                            Letter(if(!s.ready)"正在唤醒云鲸…" else "等待头显恢复追踪…",
                                27,gold,modifier=Modifier.padding(top=23.dp))
                        }
                    }
                }
                s.preparing -> Letter("准备片段…",34,gold)
                s.page==Page.CLIPS && s.canPractice -> ClipChoices(s)
                s.page==Page.CHAPTERS -> ChapterChoices(s)
                s.page==Page.SETTINGS -> Options(s,requestTrackingPermissions)
                s.phase==TITLE -> MainChoices(s)
                else -> InPort(s,openSpecimen)
            }
        }
    }
}

@Composable
private fun Health(hp:Int,tone:Color) {
    Row(horizontalArrangement=Arrangement.spacedBy(13.dp),verticalAlignment=Alignment.CenterVertically) {
        repeat(5){ Gem(it<hp,tone,14) }
    }
}

private fun dissolve(t:Float,a:Float,b:Float)=
    min(smoothStep(a,a+1.05f,t),smoothStep(b,b-1.25f,t))

private val creditsCards=listOf("飞行与布料" to "骨骼驱动  ·  风场模拟","云海与风暴" to "体积云  ·  大气散射",
            "生物与舰队" to "Blender","交响与声景" to "逐鲸原声","空间体验" to "PICO Spatial")

@Composable
private fun BoxScope.Intertitle(st:InstrumentView) {
    val t=st.time
    val chapterAge=t-st.chapter.start
    if(chapterAge in 0f..5.6f && t>10f && !st.report) {
        Row(Modifier.align(Alignment.TopStart).padding(top=38.dp,start=11.dp)
            .alpha(dissolve(chapterAge,0f,5.6f)).wash().padding(horizontal=66.dp,vertical=26.dp),verticalAlignment=Alignment.CenterVertically) {
            Letter((st.chapter.ordinal+1).two(),28,gold,2)
            Spacer(Modifier.width(20.dp))
            Letter(st.chapter.title,51,paper,6,brush)
        }
    }
    if(t in 643f..655f) {
        val a=643f
        Column(Modifier.align(Alignment.CenterStart).padding(start=24.dp,bottom=106.dp)
            .alpha(dissolve(t,a,a+12f)).wash(.49f).padding(horizontal=92.dp,vertical=35.dp)) {Logotype()}
    }
    if(t in 660f..742f) {
        val index=((t-660f)/17).toInt()
        val age=(t-660f)%17
        if(index<creditsCards.size && age<9f) {
            val card=creditsCards[index]
            Column(Modifier.align(Alignment.TopStart).padding(start=7.dp,top=43.dp)
                .alpha(dissolve(age,0f,9f)).wash().padding(horizontal=66.dp,vertical=29.dp)) {
                Letter(card.first,31,paper,5)
                Letter(card.second,24,gold,2)
            }
        }
    }
    if(st.summary!=null) {
        Column(Modifier.align(Alignment.Center).wash(.79f).padding(horizontal=105.dp,vertical=63.dp)) {
            Letter(if(t<780)"归墟" else "回响",46,paper,10)
            Report(st.summary)
        }
    }
}

// Track both hover gaze (before pinch) and press/drag/release on the transparent
// instrument plane. When live EyeTrackingProvider is active, SweepAim keeps eye
// aiming in control during a pinch instead of letting indirect panel drag hijack it.
private fun Modifier.sweepTargets(aim:SweepAim) = pointerInput(aim) {
    try {
        awaitPointerEventScope {
            var activeId:PointerId?=null
            while(true) {
                val event=awaitPointerEvent()
                if(size.width<1 || size.height<1)continue
                val changes=event.changes
                if(activeId==null) {
                    val down=changes.firstOrNull { it.pressed && !it.isConsumed }
                    if(down!=null) {
                        activeId=down.id
                        aim.press(down.position.x/size.width,down.position.y/size.height)
                        down.consume()
                    } else if(event.type==PointerEventType.Exit) {
                        aim.leaveHover()
                    } else {
                        val hover=changes.firstOrNull { !it.isConsumed }
                        if(hover!=null) aim.hover(hover.position.x/size.width,hover.position.y/size.height)
                    }
                } else {
                    val change=changes.firstOrNull { it.id==activeId }
                    if(change==null || change.isConsumed) {
                        activeId=null
                        aim.reset()
                    } else if(!change.pressed) {
                        activeId=null
                        aim.release()
                        change.consume()
                    } else {
                        if(change.position!=change.previousPosition)
                            aim.move(change.position.x/size.width,change.position.y/size.height)
                        change.consume()
                    }
                }
            }
        }
    } finally {
        aim.reset()
    }
}

@Composable
internal fun Instruments(s:FlightSession) {
    val context=LocalContext.current.applicationContext
    if(remember(context) { CaptureFlags.refresh(context) }.hideHud)return
    val view by remember(s) {
        derivedStateOf(structuralEqualityPolicy()) { instrumentView(s.flying,s.paused) { s.status } }
    }
    val st=view ?: return
    val tone=if(st.danger || st.hurt)red else paper
    val field=Modifier.fillMaxSize()
    val canFire=!s.watching && !st.cinematic && !st.report
    Box(if(canFire)field.sweepTargets(s.world.sweep) else field) {
        if(!st.cinematic && !st.report) {
            if(st.objective.isNotEmpty() || st.boss>=0) {
                Column(Modifier.align(Alignment.TopCenter).padding(top=22.dp)
                    .wash(if(st.danger || st.hurt) .82f else .71f)
                    .padding(horizontal=131.dp,vertical=31.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    if(st.objective.isNotEmpty())Letter(st.objective,29,tone)
                    if(st.boss>=0) {
                        Spacer(Modifier.height(9.dp))
                        Box(Modifier.width(418.dp).height(5.dp).background(ink.copy(.7f))) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(st.boss.coerceIn(0f,1f)).background(gold))
                        }
                    }
                }
            }
            Row(Modifier.align(Alignment.BottomStart).padding(start=12.dp,bottom=19.dp)
                .wash(.59f).padding(horizontal=53.dp,vertical=24.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(26.dp)) {
                Health(st.hp,if(st.hp<=2 || st.hurt)red else gold)
                if(st.escort>=0) { Letter("鲸犊",23,ice);Health(st.escort,ice) }
            }
            if(st.locks>0 || st.score>0)Column(Modifier.align(Alignment.BottomEnd).padding(end=9.dp,bottom=8.dp)
                .wash().padding(horizontal=56.dp,vertical=28.dp),
                horizontalAlignment=Alignment.End) {
                if(st.locks>0)Letter("锁定    ${st.locks} / 8",27,gold)
                if(st.score>0)Letter(st.score.toString().padStart(6,'0')+(if(st.combo>=2)"   ×${st.combo}" else ""),27,paper)
            }
        }
        Intertitle(st)
    }
}

@Composable
internal fun Controls(s:FlightSession) {
    val context=LocalContext.current.applicationContext
    if(remember(context) { CaptureFlags.refresh(context) }.hideHud)return
    if(!s.flying || s.paused)return
    if(!s.controlsOpen) {
        // The single pause target stays available to hand input. On a
        // straight-ahead view this reads as two quiet strokes at the margin.
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
            Row(Modifier.size(114.dp,78.dp).spatialHoverEffect()
                .semantics { contentDescription="暂停" }
                .clickable(role=Role.Button,onClick=s::pause),
                horizontalArrangement=Arrangement.spacedBy(7.dp,Alignment.CenterHorizontally),
                verticalAlignment=Alignment.CenterVertically) {
                repeat(2) { Box(Modifier.size(4.dp,19.dp).background(paper.copy(.52f))) }
            }
        }
        return
    }
    Row(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Transparent,ink.copy(.78f),ink.copy(.78f),Color.Transparent))),
        horizontalArrangement=Arrangement.spacedBy(25.dp,Alignment.CenterHorizontally),
        verticalAlignment=Alignment.CenterVertically) {
        Choice("暂停",width=127,onClick=s::pause)
        if(s.watching)Choice("接管飞龙",true,208,onClick=s::takeOver)
        else Choice(if(s.auto)"切换手动" else "自动齐射",width=200,onClick=s::assist)
        Choice("回正",width=127,onClick=s::center)
        Choice("主菜单",width=125,onClick=s::home)
    }
}
