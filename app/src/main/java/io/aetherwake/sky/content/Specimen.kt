package io.aetherwake.sky.content

import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import io.aetherwake.sky.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.*

private const val WINDOW = "Specimen"
private const val TAG = "field-guide"
private const val HALF_TURN = 3.1415927f

internal fun SpatialAppScope.specimenWindow(): State<Boolean> {
    val showing = mutableStateOf(false)
    val side = 1344.dp
    val depth = 1056.dp
    WindowContainer(
        id = WINDOW,
        form = Form.Volumetric,
        defaultSize = WindowContainerSize(side, side, depth),
        enableMaterialBackground = false,
    ) {
        val bounds = Modifier.windowConstraints(width = side, height = side, depth = depth)
        DisposableEffect(showing) {
            showing.value = true
            onDispose { showing.value = false }
        }
        PicoTheme { Gallery(bounds) }
    }
    return showing
}

/** Remember in HomeStage, outside the menu attachment, even when tracking is lost. */
@Composable
internal fun rememberSpecimenLauncher(paused: Boolean): () -> Unit {
    val navigator = LocalSpatialNavigator.current
    val allowed by rememberUpdatedState(paused)
    var requested by remember(navigator) { mutableStateOf(false) }
    DisposableEffect(navigator, paused) {
        onDispose {
            if (paused && requested) {
                requested = false
                navigator.closeWindowContainer(WINDOW, TAG)
            }
        }
    }
    return remember(navigator) {
        {
            if (allowed) {
                navigator.openWindowContainer(WINDOW, TAG)
                requested = true
            }
        }
    }
}

// Local, undeformed bounds from the shipped GLBs. Some renderers do not report
// visual bounds for a skin until the skeleton has been evaluated. Preserve the
// original bind pose, and transform only parents outside the imported hierarchy.
private enum class Exhibit(
    val title: String, val model: String, val yaw: Float, val pitch: Float,
    val centre: Vector3, val extent: Vector3,
) {
    KUN("巨鲲", "flight/whale", 1.98f, .26f,
        Vector3(0f, -.098f, .043f), Vector3(.541f, .226f, 1.004f)),
    SHIP("战舰", "flight/dreadnought", 1.11f, .39f,
        Vector3(0f, .092f, 0f), Vector3(.189f, .217f, 1.002f)),
    BELL("水母", "abyss/jelly", .39f, -.14f,
        Vector3(0f, -.502f, 0f), Vector3(.54f, 1f, .465f)),
    RAY("巨鳐", "abyss/ray", .36f, .72f,
        Vector3(0f, .038f, .294f), Vector3(1.002f, .23f, .695f)),
    SUN("日轮", "abyss/eclipse", -.17f, .12f,
        Vector3(0f, -.163f, .021f), Vector3(1.002f, 1.166f, .31f)),
}

/** Both clipping boxes in metres, relative to an untransformed SpatialView child. */
private fun SpatialViewContent.room(window: IntSize): BoundingBox? {
    val space = localSpatialCoordinateSpace
    val local = convertPosition(Vector3.ZERO, ViewCoordinateSpace.Local, space)
    val a = convertPosition(Vector3.ZERO, ViewCoordinateSpace.Global, space)
    val b = convertPosition(Vector3(window.width.toFloat(), window.height.toFloat(), 0f),
        ViewCoordinateSpace.Global, space)
    val x0 = max(-abs(local.x), min(a.x, b.x))
    val x1 = min(abs(local.x), max(a.x, b.x))
    val y0 = max(-abs(local.y), min(a.y, b.y))
    val y1 = min(abs(local.y), max(a.y, b.y))
    val half = Vector3((x1 - x0) * .5f, (y1 - y0) * .5f, abs(local.z))
    if (!half.isFinite() || minOf(half.x, half.y, half.z) < .001f) return null
    return BoundingBox(Vector3((x1 + x0) * .5f, (y1 + y0) * .5f, 0f), half)
}

private class Cabinet(private val item: Exhibit) {
    private var root: Entity? = null
    private lateinit var spindle: Entity
    private var radius = 0f
    private val surfaces = ArrayList<PhysicallyBasedMaterial>()
    private val maps = ArrayList<TextureResource>()
    private var hull: ShapeResource? = null
    private var contact: PhysicsMaterialResource? = null
    private var closed = false
    private var fitted: Pair<IntSize, IntSize>? = null
    var ready by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set

    // Keep in-flight resources private to this coroutine. Switching exhibits or
    // closing a window during an IO load must also release partially loaded maps.
    private suspend fun loadFinish() {
        val names = when (item) {
            Exhibit.KUN -> listOf("brine", "hide", "stroma")
            Exhibit.SHIP -> listOf("oxide", "plate", "cabin")
            Exhibit.BELL -> listOf("phosphor")
            Exhibit.RAY -> listOf("turbine")
            Exhibit.SUN -> listOf("hammer", "gilt")
        }
        val batch = ArrayList<TextureResource>()
        try {
            withContext(Dispatchers.IO) {
                for (name in names) {
                    ensureActive()
                    val options = TextureCreateOption().apply { colorSpace = TextureColorSpace.RAW }
                    val folder = item.model.substringBefore('/')
                    batch.add(TextureResource.load("$folder/$name.png", LoadType.FROM_ASSETS, options))
                }
            }
            if (closed) return
            maps.addAll(batch)
            batch.clear()
        } finally {
            batch.forEach { it.close() }
        }
    }

    private fun lightModel(entity: Entity) {
        val model = entity.components[ModelComponent::class.java]
        if (model != null) for ((index, source) in model.materials.toList().withIndex()) {
            if (source !is UnlitMaterial) continue
            val finish = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE)
            surfaces.add(finish)
            finish.setCullingMode(MaterialCullingMode.NONE)
            finish.setBaseColorTexture(source.getBaseColorTexture())
            val metal = item == Exhibit.SHIP || item == Exhibit.RAY || item == Exhibit.SUN
            finish.setMetallic(if (metal) .14f else .018f)
            finish.setRoughness(if (metal) .63f else .76f)
            if (maps.size == 3) {
                val (roughness, normal, emission) = maps
                finish.setRoughness(.98f)
                finish.setRoughnessTexture(roughness)
                finish.setNormalTexture(normal)
                finish.setNormalScale(if (item == Exhibit.KUN) .47f else .61f)
                finish.setEmissiveTexture(emission)
                finish.setEmissiveColor(if (item == Exhibit.KUN) Color4(.26f, .34f, .31f, 1f)
                    else Color4(.91f, .71f, .47f, 1f))
            } else if (item == Exhibit.SUN) {
                val (roughness, normal) = maps
                finish.setMetallic(.367f)
                finish.setRoughness(.996f)
                finish.setRoughnessTexture(roughness)
                finish.setNormalTexture(normal)
                finish.setNormalScale(.56f)
            } else if (maps.size == 1) {
                finish.setRoughness(if (item == Exhibit.BELL) .446f else .575f)
                finish.setEmissiveTexture(maps.single())
                finish.setEmissiveColor(if (item == Exhibit.BELL) Color4(.091f, .602f, .724f, 1f)
                    else Color4(1.21f, 1.09f, .73f, 1f))
            }
            model.materials[index] = finish
        }
        entity.getChildren().forEach(::lightModel)
    }

    suspend fun install(content: SpatialViewContent) {
        if (closed) return
        try {
            loadFinish()
            if (closed) return
            val owner = Entity()
            root = owner
            spindle = owner.node("Specimen orbit")
            val subject = spindle.node("Bind pose")
            suspend fun add(path: String) {
                val model = Entity.loadSuspend("asset://$path.glb")
                if (closed || !subject.addChild(model)) {
                    if (model.valid) model.destroy()
                    if (!closed) error("Unable to attach $path")
                    return
                }
                lightModel(model)
            }
            add(item.model)
            if (!closed && item == Exhibit.SUN) add("abyss/eclipse_wheel")
            if (closed) return
            fun light(name: String, yaw: Float, pitch: Float, colour: Color4, lux: Float) {
                owner.node(name).apply {
                    pose.setQuaternion(attitude(yaw, pitch, 0f))
                    components.set(DirectionalLightComponent(colour, lux, false))
                }
            }
            light("Ivory", -.57f, -.76f, Color4(1f, .84f, .67f, 1f), 1750f)
            light("Azure", 2.38f, -.31f, Color4(.53f, .78f, 1f, 1f), 2060f)
            light("Bounce", .74f, .48f, Color4(.63f, .78f, 1f, 1f), 845f)

            owner.enabled = false
            content.addEntity(owner)
            val measured = subject.getVisualBounds(relativeTo = spindle, recursive = true, enabledOnly = false)
            val h = measured.halfExtent
            val usable = measured.center.isFinite() && h.isFinite() && minOf(h.x, h.y, h.z) > .0001f
            val centre = if (usable) measured.center else item.centre
            val half = if (usable) measured.halfExtent else item.extent
            subject.pose.setPosition(centre * -1f)
            // A sphere about this centre bounds every yaw and elevation, including
            // intermediate transitions. The box collider shares the rotating axes.
            radius = half.length()
            Log.d("Aetherwake", "Specimen $item measured=$usable centre=$centre half=$half")
            val shape = ShapeResource.createBox(half * 2f)
            hull = shape
            val physics = PhysicsMaterialResource()
            contact = physics
            spindle.components.set(CollisionComponent(listOf(shape), physics))
            spindle.components.set(InteractableComponent())
        } catch (e: CancellationException) {
            close()
            throw e
        } catch (e: Exception) {
            fail(e)
        }
    }

    fun present(content: SpatialViewContent, window: IntSize, field: IntSize, yaw: Float, pitch: Float) {
        val owner = root ?: return
        if (closed || radius == 0f || window == IntSize.Zero || field == IntSize.Zero) return
        try {
            spindle.pose.setQuaternion(Quat(xAxis, pitch) * Quat(yAxis, yaw))
            val sizeKey = window to field
            if (fitted != sizeKey) {
                val box = content.room(window) ?: error("No measurable volume for $item")
                val h = box.halfExtent
                val scale = .915f * minOf(h.x, h.y, h.z) / radius
                spindle.pose.setPosition(box.center).setScaleVector(Vector3(scale))
                val placed = spindle.getVisualBounds(relativeTo = owner, recursive = true, enabledOnly = false)
                Log.i("Aetherwake", "Specimen $item clip=$h scale=$scale placed=${placed.halfExtent}")
                fitted = sizeKey
                owner.enabled = true
                ready = true
            }
        } catch (e: Exception) {
            fail(e)
        }
    }

    private fun fail(error: Exception) {
        Log.e("Aetherwake", "Specimen $item", error)
        failed = true
        close()
    }

    fun close() {
        if (closed) return
        closed = true
        root?.let { if (it.valid) it.destroy() }
        root = null
        hull?.close()
        contact?.close()
        surfaces.forEach { it.close() }
        maps.forEach { it.close() }
    }
}

private val goldInk = Color(0xFFFFD28E)
private val paperInk = Color(0xFFFFF5D9)
private val greyInk = Color(0xFFC1D3DF)
private val nightInk = Color(0xFF071326)
private val brushType = FontFamily(Font(R.font.brush))
private val bookType = FontFamily(Font(R.font.serif))
private val views = listOf("正面", "侧面", "背面", "俯视")

private class Orbit(val item: Exhibit) {
    var yaw by mutableFloatStateOf(item.yaw)
    var pitch by mutableFloatStateOf(item.pitch)
    var preset by mutableIntStateOf(-1)

    fun drag(dx: Float, dy: Float) {
        preset = -1
        yaw += dx * 2f * HALF_TURN
        pitch = (pitch + dy * HALF_TURN).coerceIn(-HALF_TURN * .5f, HALF_TURN * .5f)
    }

    suspend fun settle(index: Int) {
        if (index < 0) return
        val startYaw = yaw
        val startPitch = pitch
        val front = if (item == Exhibit.SUN) 0f else HALF_TURN
        val target = when (index) {
            0 -> front
            1 -> HALF_TURN * .5f
            2 -> front + HALF_TURN
            3 -> 0f
            else -> item.yaw
        }
        val elevation = when (index) {
            3 -> HALF_TURN * .5f
            4 -> item.pitch
            else -> 0f
        }
        val angle = atan2(sin(target - startYaw), cos(target - startYaw))
        val start = withFrameNanos { it }
        while (preset == index) {
            val t = withFrameNanos { ((it - start) / 480_000_000f).coerceIn(0f, 1f) }
            if (preset != index) return
            val s = t * t * (3f - 2f * t)
            yaw = startYaw + angle * s
            pitch = startPitch + (elevation - startPitch) * s
            if (t >= 1f) return
        }
    }
}

@Composable
private fun Inscription(text: String, size: Int, colour: Color, brush: Boolean = false) {
    Text(text, color = colour,
        style = PicoTheme.typography.titleMedium.copy(
            fontFamily = if (brush) brushType else bookType,
            fontSize = size.sp, lineHeight = (size * 1.32f).sp, letterSpacing = 2.sp))
}

@Composable
private fun RowScope.Selector(title: String, active: Boolean, large: Boolean, select: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val fill = if (active) goldInk.copy(alpha = .15f) else nightInk.copy(alpha = .22f)
    val rim = if (active) goldInk.copy(alpha = .45f) else paperInk.copy(alpha = .14f)
    // Keep clip -> fill -> border -> semantics -> spatialHoverEffect -> clickable order
    // so PICO OS 6 eye-tracking highlights each rounded capsule tab cleanly.
    Box(
        Modifier.weight(1f)
            .padding(horizontal = 4.dp)
            .height(if (large) 102.dp else 86.dp)
            .clip(shape)
            .background(fill, shape)
            .border(1.dp, rim, shape)
            .semantics { selected = active }
            .spatialHoverEffect()
            .clickable(role = Role.Button, onClick = select),
        contentAlignment = Alignment.Center
    ) {
        val tone = if (active) goldInk else if (large) paperInk else greyInk
        Inscription(title, if (large) 42 else 35, tone)
        if (active) {
            Box(
                Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
                    .size(48.dp, 3.dp)
                    .clip(CircleShape)
                    .background(tone, CircleShape)
            )
        }
    }
}

@Composable
private fun Header(index: Int) {
    val navigator = LocalSpatialNavigator.current
    Row(Modifier.fillMaxWidth().height(132.dp), verticalAlignment = Alignment.CenterVertically) {
        Inscription("生灵图鉴", 64, paperInk, true)
        Spacer(Modifier.width(32.dp))
        Inscription("0${index + 1} / 05", 32, goldInk)
        Spacer(Modifier.weight(1f))
        Inscription("拖动旋转", 34, greyInk)
        Spacer(Modifier.width(36.dp))
        Box(
            Modifier.size(91.dp)
                .clip(CircleShape)
                .background(nightInk.copy(alpha = .35f), CircleShape)
                .border(1.dp, goldInk.copy(alpha = .44f), CircleShape)
                .semantics { contentDescription = "关闭" }
                .spatialHoverEffect()
                .clickable(role = Role.Button) { navigator.closeWindowContainer() },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.size(27.dp)) {
                drawLine(paperInk, Offset.Zero, Offset(size.width, size.height), 2.dp.toPx())
                drawLine(paperInk, Offset(size.width, 0f), Offset(0f, size.height), 2.dp.toPx())
            }
        }
    }
}

@Composable
private fun Display(window: IntSize, orbit: Orbit, retry: () -> Unit) {
    val context = LocalContext.current
    val cabinet = remember { Cabinet(orbit.item) }
    var field by remember { mutableStateOf(IntSize.Zero) }
    DisposableEffect(cabinet) { onDispose { cabinet.close() } }
    LaunchedEffect(orbit, orbit.preset) { orbit.settle(orbit.preset) }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (!cabinet.failed) {
            SpatialView(
                modifier = Modifier.fillMaxSize().onSizeChanged { field = it }
                    .semantics { contentDescription = orbit.item.title }
                    .pointerInput(cabinet) {
                        detectSpatialDragGesture(context) { drag ->
                            if (cabinet.ready && size.width > 0 && size.height > 0) {
                                orbit.drag(drag.dragAmount.x / size.width, drag.dragAmount.y / size.height)
                            }
                        }
                    },
                initial = { content, _ -> cabinet.install(content) },
                update = { content, _ -> cabinet.present(content, window, field, orbit.yaw, orbit.pitch) },
            )
        }
        if (cabinet.failed) {
            val retryShape = RoundedCornerShape(18.dp)
            Box(
                Modifier.size(208.dp, 92.dp)
                    .clip(retryShape)
                    .background(goldInk.copy(alpha = .15f), retryShape)
                    .border(1.dp, goldInk.copy(alpha = .45f), retryShape)
                    .spatialHoverEffect()
                    .clickable(role = Role.Button, onClick = retry),
                contentAlignment = Alignment.Center
            ) {
                Inscription("重试", 37, goldInk)
            }
        } else if (!cabinet.ready) Inscription("载入中", 35, greyInk)
    }
}

@Composable
private fun Gallery(bounds: Modifier) {
    var window by remember { mutableStateOf(IntSize.Zero) }
    var selected by remember { mutableStateOf(Exhibit.KUN) }
    var retry by remember { mutableIntStateOf(0) }
    val orbit = remember(selected) { Orbit(selected) }
    val rim = RoundedCornerShape(32.dp)
    Column(bounds.fillMaxSize().onSizeChanged { window = it }
        .background(Brush.radialGradient(listOf(Color(0xFE25465A), Color(0xFF09192E),
            Color(0xFF080F20))), rim)
        .border(1.dp, goldInk.copy(alpha = .34f), rim)
        .padding(horizontal = 52.dp, vertical = 27.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Header(selected.ordinal)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            key(selected, retry) { Display(window, orbit) { retry++ } }
        }
        Row(Modifier.fillMaxWidth(.74f), verticalAlignment = Alignment.CenterVertically) {
            views.forEachIndexed { i, label ->
                Selector(label, orbit.preset == i, false) { orbit.preset = i }
            }
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Brush.horizontalGradient(
            listOf(Color.Transparent, goldInk.copy(alpha = .49f), Color.Transparent))))
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth()) {
            for (item in Exhibit.entries) {
                Selector(item.title, selected == item, true) {
                    if (item == selected) orbit.preset = views.size else selected = item
                }
            }
        }
    }
}
