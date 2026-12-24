package io.aetherwake.sky.content

import kotlinx.coroutines.launch
import com.pico.spatial.ui.platform.containers.closeStage
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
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
private val cardTop=Color(0xEB0B1D36)
private val cardMid=Color(0xE6071326)
private val cardBase=Color(0xDF050D1C)
private val gazeRim=Color(0xFFFFE2A8)
private val gazeText=Color(0xFFFFE6B3)
private val gazeDeep=Color(0xE6142846)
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

// Keep shape/fill -> border -> spatialHoverEffect -> clickable order so PICO OS 6
// native eye-tracking hover conforms cleanly to each rounded capsule or card.
@Composable
private fun Choice(
    label:String,
    hero:Boolean=false,
    width:Int=269,
    height:Int=56,
    detail:String="",
    pill:Boolean=false,
    gazed:Boolean=false,
    onClick:()->Unit
) {
    val tone=when {
        gazed -> gazeText
        hero -> gold
        else -> paper
    }
    val shape=if(pill)CircleShape else RoundedCornerShape(18.dp)
    val fill=when {
        gazed -> Brush.horizontalGradient(listOf(gold.copy(.38f),gazeDeep,gold.copy(.24f)))
        hero -> Brush.horizontalGradient(listOf(gold.copy(.22f),ink.copy(.58f),gold.copy(.09f)))
        else -> Brush.horizontalGradient(listOf(paper.copy(.075f),ink.copy(.48f)))
    }
    val borderWidth=if(gazed)2.dp else 1.dp
    val borderColor=when {
        gazed -> gazeRim
        hero -> gold.copy(.54f)
        else -> paper.copy(.16f)
    }
    val wide=width>=255 && !pill
    val centered=!wide && detail.isEmpty()
    val fontSize=when {
        height<=54 -> if(hero || gazed)28 else 27
        hero -> 31
        else -> 28
    }
    Row(
        Modifier.size(width.dp,height.dp)
            .clip(shape)
            .background(fill,shape)
            .border(borderWidth,borderColor,shape)
            .spatialHoverEffect()
            .clickable(role=Role.Button,onClick=onClick)
            .padding(horizontal=if(centered)10.dp else 18.dp),
        horizontalArrangement=if(centered)Arrangement.Center else Arrangement.Start,
        verticalAlignment=Alignment.CenterVertically
    ) {
        if(wide) {
            Gem(hero || gazed,tone,if(hero || gazed)11 else 8)
            Spacer(Modifier.width(14.dp))
        } else if(pill && (hero || gazed)) {
            Gem(true,gold,if(gazed)10 else 9)
            Spacer(Modifier.width(8.dp))
        }
        Letter(label,fontSize,tone,if(wide)4 else 2)
        if(detail.isNotEmpty()) {
            Spacer(Modifier.weight(1f))
            Letter(detail,21,if(hero || gazed)gold.copy(alpha=.90f) else paper.copy(alpha=.82f),1)
        }
    }
}

@Composable
private fun Rule(w:Int=548) {
    Box(Modifier.width(w.dp).height(1.dp)
        .background(Brush.horizontalGradient(listOf(gold.copy(alpha=.72f),gold.copy(alpha=.24f),Color.Transparent))))
}

private data class TitleAction(
    val label:String,
    val detail:String="",
    val hero:Boolean=false,
    val onClick:()->Unit
)

@Composable
private fun Logotype(size:Int=126) {
    Letter("逐鲸",size,paper,(size*31/126).coerceAtLeast(22))
}

@Composable
private fun MainChoices(s:FlightSession) {
    val scope=rememberCoroutineScope()
    val saved=s.resumeAt?.takeIf { it!=GameChapter.NIGHT }
    val actions=if(saved!=null) listOf(
        TitleAction("继续航程","·  ${saved.title}",hero=true) { s.launch(false,saved) },
        TitleAction("从头开始") { s.launch(false,GameChapter.NIGHT) },
        TitleAction("章节选择") { s.page=Page.CHAPTERS },
        TitleAction("观看") { s.launch(true,GameChapter.NIGHT) },
        TitleAction("操作说明") { s.page=Page.SETTINGS },
        TitleAction("退出") { scope.launch { closeStage() } }
    ) else listOf(
        TitleAction("开始",hero=true) { s.launch(false,GameChapter.NIGHT) },
        TitleAction("章节选择") { s.page=Page.CHAPTERS },
        TitleAction("观看") { s.launch(true,GameChapter.NIGHT) },
        TitleAction("操作说明") { s.page=Page.SETTINGS },
        TitleAction("退出") { scope.launch { closeStage() } }
    )
    val compact=saved!=null
    val capsuleShape=RoundedCornerShape(50)
    val heroBrush=Brush.horizontalGradient(listOf(gold.copy(.24f),ink.copy(.72f),gold.copy(.15f)))
    val heroBorder=Brush.horizontalGradient(listOf(gold.copy(.68f),gold.copy(.32f)))
    Column(Modifier.width(412.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        Logotype(if(compact)104 else 114)
        Spacer(Modifier.height(if(compact)20.dp else 26.dp))
        Column(
            verticalArrangement=Arrangement.spacedBy(if(compact)7.dp else 8.dp),
            horizontalAlignment=Alignment.CenterHorizontally
        ) {
            for(item in actions) {
                val rowHeight=if(item.hero) {
                    if(compact)58.dp else 64.dp
                } else {
                    if(compact)54.dp else 60.dp
                }
                val base=Modifier.size(348.dp,rowHeight).clip(capsuleShape)
                val styled=if(item.hero) {
                    base.background(heroBrush,capsuleShape).border(1.dp,heroBorder,capsuleShape)
                } else {
                    base.background(ink.copy(.56f),capsuleShape).border(1.dp,paper.copy(.18f),capsuleShape)
                }
                Row(
                    styled.spatialHoverEffect()
                        .clickable(role=Role.Button,onClick=item.onClick)
                        .padding(horizontal=20.dp),
                    horizontalArrangement=Arrangement.Center,
                    verticalAlignment=Alignment.CenterVertically
                ) {
                    if(item.hero) {
                        Gem(true,gold,10)
                        Spacer(Modifier.width(12.dp))
                    }
                    val fontSize=if(item.hero)32 else if(compact)28 else 30
                    val spacing=if(item.detail.isNotEmpty())4 else if(item.label.length>2)6 else 16
                    Letter(item.label,fontSize,if(item.hero)gold else paper,spacing)
                    if(item.detail.isNotEmpty()) {
                        Spacer(Modifier.width(10.dp))
                        Letter(item.detail,22,gold.copy(alpha=.88f),1)
                    }
                }
            }
        }
    }
}



@Composable
private fun ChapterChoices(s:FlightSession) {
    val onTitle=s.phase==TITLE
    val activeChapter=if(onTitle)(s.resumeAt ?: s.chosen) else s.status.chapter
    var second by remember(onTitle,s.resumeAt,s.status.chapter) {
        mutableStateOf((if(onTitle)(s.resumeAt ?: s.status.chapter) else s.status.chapter).start>=997f)
    }
    val list=GameChapter.entries.filter { (it.start>=997f)==second }
    val cardShape=RoundedCornerShape(16.dp)
    Letter(if(second)"下篇   蚀日" else "上篇   捕鲸舰队",44,gold,5)
    Spacer(Modifier.height(6.dp))
    Letter(if(onTitle)"选择章节直接启程" else "选择章节将从该章重新开始",23,paper.copy(alpha=.88f))
    Spacer(Modifier.height(12.dp))
    Rule()
    Spacer(Modifier.height(12.dp))
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        for(row in list.chunked(2)) {
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
                for(c in row) {
                    val isSelected=c==activeChapter
                    val fill=if(isSelected)gold.copy(alpha=.16f) else paper.copy(alpha=.055f)
                    val rim=if(isSelected)gold.copy(alpha=.56f) else paper.copy(alpha=.15f)
                    Row(
                        Modifier.size(269.dp,60.dp)
                            .clip(cardShape)
                            .background(fill,cardShape)
                            .border(1.dp,rim,cardShape)
                            .semantics { selected=isSelected }
                            .spatialHoverEffect()
                            .clickable(role=Role.Button) { s.launch(if(onTitle)false else s.watching,c) }
                            .padding(horizontal=18.dp),
                        verticalAlignment=Alignment.CenterVertically
                    ) {
                        Gem(isSelected,if(isSelected)gold else paper.copy(.69f),9)
                        Spacer(Modifier.width(14.dp))
                        Letter(c.title,30,if(isSelected)gold else paper,4)
                        Spacer(Modifier.weight(1f))
                        Letter(clock(c.start),21,if(isSelected)gold.copy(.9f) else paper.copy(.78f),0)
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Rule()
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        if(GameChapter.entries.size>8) {
            Choice(if(second)"查看上篇" else "查看下篇",true,269,56,pill=true) { second=!second }
        }
        Choice("返回",width=184,height=56,pill=true) { s.page=Page.PORT }
    }
}

@Composable
private fun ClipChoices(s:FlightSession) {
    var pilot by remember { mutableStateOf(!s.watching) }
    Letter("片段练习",44,gold,5)
    Spacer(Modifier.height(6.dp))
    Letter("结束当前航程，练习不改存档",23,paper.copy(alpha=.88f))
    Spacer(Modifier.height(3.dp))
    Letter(if(pilot)"手动驾驶 · 到点暂停" else "观看演示 · 到点暂停",22,ice)
    Spacer(Modifier.height(12.dp))
    Rule()
    Spacer(Modifier.height(12.dp))
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        for(row in FlightClip.entries.chunked(2)) {
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                for(clip in row) {
                    Choice(clip.label,clip==s.currentClip,269,60,clock(clip.start.toFloat())) {
                        s.practice(clip,pilot)
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Rule()
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Choice(if(pilot)"切到观看" else "切到手动",true,269,56,pill=true) { pilot=!pilot }
        Choice("返回",width=184,height=56,pill=true) { s.page=Page.PORT }
    }
}

@Composable
private fun Options(s:FlightSession,requestTrackingPermissions:()->Unit) {
    Letter("操作与设置",42,gold,5)
    Spacer(Modifier.height(8.dp))
    Rule()
    Spacer(Modifier.height(8.dp))
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Letter("无手柄 · 眼追扫锁，任一手捏住不放、松手齐射",21,gold,0)
        Letter("连锁技巧 · 扫多机或原地盯住重甲，最多叠满八锁",21,paper,0)
        Letter("双手柄 · 按住任一扳机扫过标记，松手即发射",21,paper,0)
        Letter("纯眼神 · 开启下方「自动齐射」无须捏手或按扳机",21,paper,0)
        Letter("暂停/高度 · 按 A 或低头暂停；坐站切换自动齐眼高",21,ice,0)
    }
    Spacer(Modifier.height(10.dp))
    Rule()
    Spacer(Modifier.height(10.dp))
    val eyeDetail=when {
        !s.eyeAim -> "当前头控"
        !s.eyePermGranted -> "点击授权"
        s.eyeTrackingLive -> "眼追生效中"
        else -> "等待眼动"
    }
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Choice(
            if(s.eyeAim && !s.eyePermGranted)"授权眼手追踪" else if(s.eyeAim)"关闭眼动瞄准" else "开启眼动瞄准",
            true,548,56,detail=eyeDetail
        ) {
            if(s.eyeAim && (!s.eyePermGranted || !s.handPermGranted)) requestTrackingPermissions()
            else {
                s.toggleEyeAim()
                if(s.eyeAim && (!s.eyePermGranted || !s.handPermGranted)) requestTrackingPermissions()
            }
        }
        Choice(
            if(s.auto)"关闭辅助" else "自动齐射",
            false,548,56,detail=if(s.auto)"辅助已开" else "当前手动"
        ) { s.assist() }
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Choice(if(s.muted)"开启声音" else "静音",width=269,height=56,onClick=s::sound)
            Choice("回正视角",width=269,height=56,onClick=s::center)
        }
        Row(
            Modifier.width(548.dp),
            horizontalArrangement=Arrangement.SpaceBetween,
            verticalAlignment=Alignment.CenterVertically
        ) {
            Choice("返回",width=204,height=54,pill=true) { s.page=Page.PORT }
            if(s.best>0)Letter("全程最高分   ${s.best}",23,gold,1)
        }
    }
}

@Composable
private fun Report(st:Status) {
    if(!st.fought) {
        Column {
            if(st.songs>0) Letter("鲸歌回应    ${st.replies} / ${st.songs}",36,gold,3)
            Letter("得分    ${st.score}",27,paper,2)
        }
        return
    }
    Row(verticalAlignment=Alignment.CenterVertically) {
        Letter(st.grade,112,gold,1)
        Spacer(Modifier.width(28.dp))
        Column {
            Letter("击落   ${st.rate}%      受击   ${st.hits}",26,space=1)
            Letter("最高锁定   ${st.bestChain}     得分   ${st.score}",26,space=1)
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
    Letter(name,50,paper,5)
    Spacer(Modifier.height(8.dp))
    Letter(st.chapter.title+"    "+clock(st.time)+"   /   "+clock(Game.DURATION),26,gold,2)
    Spacer(Modifier.height(6.dp))
    val clip=s.currentClip
    if(clip!=null) {
        Letter(clip.label+"练习   "+(if(s.watching)"观看" else "手动")+"   "+(clip.end-clip.start)+" 秒",22,ice)
        Spacer(Modifier.height(4.dp))
    } else if(s.watching) {
        Letter("观赏航程",22,ice)
        Spacer(Modifier.height(4.dp))
    }
    if(!s.paused)Report(st) else Letter("得分   ${st.score}     连击   ${st.combo}",26)
    Spacer(Modifier.height(10.dp))
    Rule()
    Spacer(Modifier.height(12.dp))
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        if(s.paused) {
            if(clip!=null) {
                Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Choice("再练本段",true,269,54) { s.practice(clip,!s.watching) }
                    Choice("继续飞行",width=269,height=54,onClick=s::pause)
                }
            } else if(s.watching) {
                Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Choice("继续飞行",true,269,54,onClick=s::pause)
                    Choice("接管飞龙",width=269,height=54,onClick=s::takeOver)
                }
            } else {
                Choice("继续飞行",true,548,56,onClick=s::pause)
            }
            val navCount=(if(clip==null)1 else 0)+(if(s.canPractice)1 else 0)+1
            val navWidth=when(navCount) {
                3 -> 176
                2 -> 269
                else -> 548
            }
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                if(clip==null)Choice("章节选择",width=navWidth,height=54) { s.page=Page.CHAPTERS }
                if(s.canPractice)Choice("片段练习",width=navWidth,height=54) { s.page=Page.CLIPS }
                Choice("生灵图鉴",width=navWidth,height=54,onClick=openSpecimen)
            }
            val saved=s.resumeAt
            if(clip==null && saved!=null && saved!=st.chapter) {
                Choice("继续航程",width=548,height=54,detail=saved.title) { s.launch(false,saved) }
            }
        } else if(clip!=null) {
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Choice("再练本段",true,269,56) { s.practice(clip,!s.watching) }
                Choice("片段练习",width=269,height=56) { s.page=Page.CLIPS }
            }
        } else if(s.canRetry) {
            Choice("从本关重试",true,548,56,onClick=s::retry)
        } else if(finished) {
            Choice("再次启程",true,548,56) { s.launch(false,GameChapter.NIGHT) }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Choice("操作与设置",width=269,height=54) { s.page=Page.SETTINGS }
            Choice("主菜单",width=269,height=54,onClick=s::home)
        }
    }
}

@Composable
internal fun FlightError(exit:()->Unit) {
    Column(Modifier.fillMaxSize().wash(.9f),verticalArrangement=Arrangement.Center,
        horizontalAlignment=Alignment.CenterHorizontally) {
        Logotype(110)
        Letter("场景加载失败，请重新打开应用",26,gold)
        Spacer(Modifier.height(18.dp))
        Choice("退出",hero=true,width=184,height=58,pill=true,onClick=exit)
    }
}

@Composable
internal fun Hangar(s:FlightSession,openSpecimen:()->Unit,requestTrackingPermissions:()->Unit={}) {
    // Keep the hidden pause panel out of the flight HUD's state reads.
    if(s.flying && !s.paused)return
    val ready=s.ready && s.tracking
    val dark=s.paused || s.phase!=TITLE || s.page!=Page.PORT || (ready && s.preparing)
    if(!dark) {
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.CenterStart) {
            Column(Modifier.padding(start=52.dp)) {
                if(!ready) {
                    // Reserve the menu height to avoid a title jump at readiness.
                    Column(Modifier.width(412.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                        Logotype(114)
                        Spacer(Modifier.height(54.dp))
                        Box(Modifier.fillMaxWidth().height(258.dp),contentAlignment=Alignment.TopCenter) {
                            Letter(if(!s.ready)"正在唤醒云鲸…" else "等待头显恢复追踪…",
                                27,gold,modifier=Modifier.padding(top=23.dp))
                        }
                    }
                } else {
                    MainChoices(s)
                }
            }
        }
        return
    }
    val cardShape=RoundedCornerShape(30.dp)
    val cardBrush=Brush.verticalGradient(listOf(cardTop,cardMid,cardBase))
    Box(Modifier.fillMaxSize().padding(horizontal=16.dp,vertical=10.dp),contentAlignment=Alignment.CenterStart) {
        Column(
            Modifier.fillMaxWidth()
                .clip(cardShape)
                .background(cardBrush,cardShape)
                .border(1.dp,gold.copy(alpha=.30f),cardShape)
                .padding(horizontal=30.dp,vertical=22.dp)
        ) {
            when {
                !ready -> Box(Modifier.fillMaxWidth().height(180.dp),contentAlignment=Alignment.Center) {
                    Letter(if(!s.ready)"正在唤醒云鲸…" else "等待头显恢复追踪…",27,gold)
                }
                s.preparing -> Box(Modifier.fillMaxWidth().height(160.dp),contentAlignment=Alignment.CenterStart) {
                    Letter("准备片段…",34,gold)
                }
                s.page==Page.CLIPS && s.canPractice -> ClipChoices(s)
                s.page==Page.CHAPTERS -> ChapterChoices(s)
                s.page==Page.SETTINGS -> Options(s,requestTrackingPermissions)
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

@Composable
private fun BoxScope.Intertitle(st:InstrumentView) {
    val t=st.time
    val chapterAge=t-st.chapter.start
    if(chapterAge in 0f..5.6f && t>10f) {
        Row(
            Modifier.align(Alignment.TopStart).padding(top=38.dp,start=11.dp)
                .alpha(dissolve(chapterAge,0f,5.6f)).wash().padding(horizontal=66.dp,vertical=26.dp),
            verticalAlignment=Alignment.CenterVertically
        ) {
            Letter((st.chapter.ordinal+1).two(),28,gold,2)
            Spacer(Modifier.width(20.dp))
            Letter(st.chapter.title,51,paper,6,brush)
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
            if(st.locks>0 || st.score>0 || st.assisted)Column(Modifier.align(Alignment.BottomEnd).padding(end=9.dp,bottom=8.dp)
                .wash().padding(horizontal=56.dp,vertical=28.dp),
                horizontalAlignment=Alignment.End) {
                if(st.assisted)Letter("自动齐射",19,gold.copy(alpha=.88f),2)
                if(st.locks>0)Letter("锁定    ${st.locks} / 8",27,gold)
                if(st.score>0)Letter(st.score.toString().padStart(6,'0')+(if(st.combo>=2)"   ×${st.combo}" else ""),27,paper)
            }
        }
        Intertitle(st)
    }
}

@Composable
private fun GazeCursor(u:Float,v:Float) {
    val haloSize=22f
    val x=(u*DeckBar.WIDTH_DP-haloSize*.5f).coerceIn(0f,DeckBar.WIDTH_DP-haloSize)
    val y=(v*DeckBar.HEIGHT_DP-haloSize*.5f).coerceIn(0f,DeckBar.HEIGHT_DP-haloSize)
    Box(
        Modifier.offset(x.dp,y.dp)
            .size(22.dp)
            .clearAndSetSemantics {}
            .clip(CircleShape)
            .background(gold.copy(alpha=.26f),CircleShape),
        contentAlignment=Alignment.Center
    ) {
        Box(
            Modifier.size(8.dp)
                .clip(CircleShape)
                .background(paper.copy(alpha=.94f),CircleShape)
                .border(1.dp,gold,CircleShape)
        )
    }
}

@Composable
internal fun Controls(s:FlightSession) {
    val context=LocalContext.current.applicationContext
    if(remember(context) { CaptureFlags.refresh(context) }.hideHud)return
    if(!s.flying || s.paused)return
    val hovered=s.deckHoveredSlot
    if(!s.controlsOpen) {
        // The single pause target stays available to hand and eye input as a
        // clipped pill so native gaze hover never projects a raw square.
        val gazed=hovered==0
        val fill=if(gazed)Brush.horizontalGradient(listOf(gold.copy(.36f),gazeDeep,gold.copy(.22f)))
            else Brush.horizontalGradient(listOf(ink.copy(.56f),ink.copy(.56f)))
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
                Row(
                    Modifier.size(96.dp,48.dp)
                        .clip(CircleShape)
                        .background(fill,CircleShape)
                        .border(if(gazed)2.dp else 1.dp,if(gazed)gazeRim else paper.copy(.22f),CircleShape)
                        .semantics { contentDescription="暂停" }
                        .spatialHoverEffect()
                        .clickable(role=Role.Button) { s.activateDeckSlot(0) },
                    horizontalArrangement=Arrangement.spacedBy(7.dp,Alignment.CenterHorizontally),
                    verticalAlignment=Alignment.CenterVertically
                ) {
                    val barTone=if(gazed)gold else paper.copy(.64f)
                    repeat(2) { Box(Modifier.size(4.dp,18.dp).clip(CircleShape).background(barTone,CircleShape)) }
                }
            }
            if(s.deckGazeVisible)GazeCursor(s.deckGazeU,s.deckGazeV)
        }
        return
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
            Row(
                Modifier.height(78.dp)
                    .clip(CircleShape)
                    .background(ink.copy(.88f),CircleShape)
                    .border(1.dp,gold.copy(.32f),CircleShape)
                    .padding(horizontal=16.dp),
                horizontalArrangement=Arrangement.spacedBy(DeckBar.SLOT_GAP_DP.dp,Alignment.CenterHorizontally),
                verticalAlignment=Alignment.CenterVertically
            ) {
                Choice("暂停",width=DeckBar.SLOT_PAUSE_W,height=54,pill=true,gazed=hovered==0) {
                    s.activateDeckSlot(0)
                }
                if(s.watching) {
                    Choice("接管飞龙",true,DeckBar.SLOT_MODE_W,54,pill=true,gazed=hovered==1) {
                        s.activateDeckSlot(1)
                    }
                } else {
                    Choice(if(s.auto)"切换手动" else "自动齐射",width=DeckBar.SLOT_MODE_W,height=54,pill=true,gazed=hovered==1) {
                        s.activateDeckSlot(1)
                    }
                }
                Choice("回正",width=DeckBar.SLOT_CENTER_W,height=54,pill=true,gazed=hovered==2) {
                    s.activateDeckSlot(2)
                }
                Choice("主菜单",width=DeckBar.SLOT_HOME_W,height=54,pill=true,gazed=hovered==3) {
                    s.activateDeckSlot(3)
                }
            }
        }
        if(s.deckGazeVisible)GazeCursor(s.deckGazeU,s.deckGazeV)
    }
}
