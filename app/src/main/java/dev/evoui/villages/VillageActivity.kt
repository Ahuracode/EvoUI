package dev.evoui.villages

import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * «دهکده‌ها» — the Rust village world as a living pixel-art scene.
 *
 * Design references (principles only; every sprite below is original,
 * drawn from in-code pixel patterns):
 *  - buildings / defense / inhabitants: Necesse (varied settlement
 *    buildings, palisades, towers, role-driven settlers)
 *  - terrain / inhabitants: Stardew Valley (warm palette, textured
 *    tiles, readable small sprites, short clear animations)
 *  - layout / territory: Songs of Syx (plaza-and-street growth,
 *    density and spread showing civilisation scale)
 *  - readability / battle: RimWorld (+Necesse) (silhouette + faction
 *    colour identity at every zoom, event markers)
 *
 * The architecture mirrors the genome: fertility grows farms, gardens,
 * barns and a granary; defense raises towers, walls and a gate;
 * expansion scatters buildings along development paths; aggression
 * builds a military camp with banners and a training yard; generation
 * and lineage shift roof style and flag stripes. Zoom has three LODs:
 * close = full detail, medium = simplified buildings, whole-map =
 * identity markers (colour blob + flag + trait icon, name labels for
 * the largest villages). The UI speaks the same pixel language
 * (chunky stepped-corner panels/buttons/icons) while Persian text
 * stays in the readable system font.
 *
 * Standing layout rules: proportionate sizes, grid-spaced buildings
 * with no overlap, and sprites never draw over the description,
 * stats or speed controls — the canvas is hard-clipped to its own
 * scene box and every panel has a solid background.
 */
class VillageActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    VillageScreen()
                }
            }
        }
    }
}

// --- Colour helpers -----------------------------------------------------------

private fun hslColor(hue: Float, saturation: Float, lightness: Float, alpha: Float = 1f): Color {
    val h = ((hue % 1f) + 1f) % 1f
    val c = (1f - abs(2f * lightness - 1f)) * saturation
    val x = c * (1f - abs((h * 6f) % 2f - 1f))
    val m = lightness - c / 2f
    val (r, g, b) = when ((h * 6f).toInt() % 6) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(r + m, g + m, b + m, alpha)
}

private fun mix(a: Color, b: Color, t: Float): Color {
    val k = t.coerceIn(0f, 1f)
    return Color(
        a.red + (b.red - a.red) * k,
        a.green + (b.green - a.green) * k,
        a.blue + (b.blue - a.blue) * k,
        a.alpha + (b.alpha - a.alpha) * k,
    )
}

private fun hash2(x: Int, y: Int, salt: Long): Long {
    var h = x.toLong() * -7046029254386353131L xor (y.toLong() * -4417276706812531889L) xor salt
    h = h xor (h ushr 29)
    h *= -7046029254386353131L
    return h xor (h ushr 32)
}

private fun prand(seed: Long): Float =
    ((hash2(seed.toInt(), (seed shr 32).toInt(), 0x51AB) % 100000 + 100000) % 100000) / 100000f

// --- Pixel palette (UI + world share one language) -----------------------------

private val Ink = Color(0xFF3A2E22)          // chunky outline brown-black
private val WoodDark = Color(0xFF5E4226)
private val Wood = Color(0xFF8A6238)
private val Parchment = Color(0xFFFFF6DE)
private val ParchmentShade = Color(0xFFF0E2BC)
private val PageBg = Color(0xFF33402C)       // deep moss behind the panels
private val GrassAccent = Color(0xFF5E9C46)
private val RoofRed = Color(0xFFB84A3C)
private val GoldAccent = Color(0xFFD6A93C)
private val WaterBlue = Color(0xFF346EBE)

// --- Pixel sprites (original in-code patterns) ---------------------------------
// R = roof, r = roof shade, C = chimney/canvas, W = wall, w = wall shade,
// T = timber, D = door, Y = lit window, O = outline, S/s = stone light/shade,
// F = lineage flag, A/a = awning stripes, X = barn-door cross, G = sign/gear.

private val HOUSE = listOf(
    ".....OOO.....",
    "....ORRR.....",
    "...ORRRRRC...",
    "..ORRRRRRC...",
    ".ORRRRRRRRrO.",
    "ORRRRRRRRRRrO",
    ".OWWWWWWWWwO.",
    ".OWYWWWWWYwO.",
    ".OWWWWTWWWwO.",
    ".OTWWDDDWTwO.",
    ".OWWWDDDWwwO.",
)

// Tall narrow house — later generations build up.
private val HOUSE_B = listOf(
    "....OOO....",
    "...ORRR....",
    "...ORRRRC..",
    "..ORRRRRrO.",
    ".ORRRRRRRrO",
    "ORRRRRRRRrO",
    ".OWWWWWWwO.",
    ".OWYWWWYwO.",
    ".OWWWWWWwO.",
    ".OTWDDDWTwO",
    ".OWWDDDWwO.",
    ".OWWDDDWwO.",
)

// Wide low thatch cottage — founding generations.
private val HOUSE_C = listOf(
    "......OOO......",
    "....OORRRRROO..",
    "..OORRRRRRRROO.",
    ".ORRRRRRRRRRRrO",
    "ORRRRRRRRRRRRrO",
    ".OWWWWWWWWWWWwO",
    ".OWYWWDDDDWWYwO",
    ".OWWWDDDDWWWWwO",
    ".OWWWDDDDWWWWwO",
)

// Barn: big crossed doors, hay loft window.
private val BARN = listOf(
    ".....OOO.....",
    "....ORRRR....",
    "...ORRRRRRO..",
    "..ORRRRRRRRO.",
    ".ORRRRRRRRRrO",
    "ORRRRRRRRRRrO",
    ".OWWWYYWWWWwO",
    ".OWWDDDDDWwO.",
    ".OWWDXDXDWwO.",
    ".OWWDXXDDWwO.",
    ".OWWDXDXDWwO.",
)

// Granary: silo beside a raised storehouse on stilts.
private val GRANARY = listOf(
    "..OOOO.......",
    ".OSSSSsO.....",
    ".OSSSSsO.OOO.",
    ".OSSSSsOORRR.",
    ".OSSSSsORRRRr",
    "..OSSSsORRRRO",
    "...OOWWWWWWwO",
    "....OWWDDDWwO",
    "....OWWWWWWwO",
    "....T..T..T..",
    "....T..T..T..",
)

// Workshop: chimney, striped awning, gear sign.
private val WORKSHOP = listOf(
    "....OOO..CC..",
    "...ORRR..CC..",
    "..ORRRRRRO...",
    ".ORRRRRRRRrO.",
    "ORRRRRRRRRRrO",
    ".OAAaAAaAAawO",
    ".OWWWGGWWWWwO",
    ".OWWWWWDDDwO.",
    ".OTWWWWDDDwO.",
    ".OWWWWWDDDwO.",
)

// Market stall: striped canopy, goods, crates.
private val MARKET = listOf(
    ".OAOAOAOAOAO.",
    "OAOAOAOAOAOAO",
    ".T.........T.",
    ".T.WWWWWWW.T.",
    ".TWYRYRYRYWT.",
    ".TWWWWWWWWWT.",
    ".TTTTTTTTTTT.",
    "..BB..BB..BB.",
)

// Military tent with pennant.
private val TENT = listOf(
    ".....F.....",
    ".....FF....",
    "....OCO....",
    "...OCCCcO..",
    "..OCCCCCcO.",
    ".OCCCCCCCcO",
    "OCCCDDDCCcO",
    ".OWWDDDWWwO",
)

// Stone watchtower. F = lineage flag.
private val TOWER = listOf(
    "....FFF...",
    "....FF....",
    "....F.....",
    "..OOOOOO..",
    ".OSSSSSsO.",
    ".OSWSSWsO.",
    ".OSSSSSsO.",
    "..OSSSsO..",
    "..OSDDsO..",
    "..OSDDsO..",
    ".OSSSSSsO.",
    "OSSSSSSSsO",
)

// Stick figure (آدمک) walking poses. H = skin, h = hair, B = shirt,
// b = belt, L = legs, S = shoes. Height is ~door height of a house.
private val FIGURE_A = listOf(
    ".hhh.",
    ".HHH.",
    "..B..",
    ".BBB.",
    "B.B.B",
    "..b..",
    ".L.L.",
    "S...S",
)

private val FIGURE_B = listOf(
    ".hhh.",
    ".HHH.",
    "..B..",
    ".BBB.",
    ".B.B.",
    "..b..",
    "..L..",
    ".S.S.",
)

// Layered pine. G/g = foliage light/shade, T = trunk.
private val TREE = listOf(
    "...G...",
    "..GGG..",
    ".GGGGg.",
    "..GGG..",
    ".GGGGg.",
    "GGGGGgg",
    "...T...",
    "...T...",
)

private val PEAK = listOf(
    ".....WW.....",
    "....WWWW....",
    "...WWMMWW...",
    "..MMMMMMm...",
    ".MMMMMMMmm..",
    "MMMMMMMMMmm.",
)

// Village well at the plaza centre. S = stone, W = water, R = little roof.
private val WELL = listOf(
    ".RRRRR.",
    "RRRRRRR",
    ".T...T.",
    ".SSSSS.",
    ".SWWWS.",
    ".SSSSS.",
)

// Settler cart: load under canvas, two wheels. C = canvas, T = bed, O = wheel.
private val CART = listOf(
    "..CCCCCC....",
    ".CCCCCCCC...",
    "OCCCCCCCCCCO",
    ".TTTTTTTTTT.",
    "..OO....OO..",
    ".OOOO..OOOO.",
)

// --- UI pixel icons (7x7, X = ink/accent pixels) -------------------------------

private val ICON_PAUSE = listOf(".......", ".XX.XX.", ".XX.XX.", ".XX.XX.", ".XX.XX.", ".XX.XX.", ".......")
private val ICON_PLAY = listOf(".......", ".XX....", ".XXXX..", ".XXXXXX", ".XXXX..", ".XX....", ".......")
private val ICON_SPEED = listOf(".......", ".X...X.", ".XX..XX", ".XXX.XX", ".XX..XX", ".X...X.", ".......")
private val ICON_SPROUT = listOf("...X...", ".X.X.X.", ".XXXXX.", "...X...", "...X...", ".XXXXX.", ".......")
private val ICON_MAP = listOf(".......", ".XXXXX.", ".X...X.", ".X.X.X.", ".X...X.", ".XXXXX.", ".......")
private val ICON_HOUSE = listOf("...X...", "..XXX..", ".XXXXX.", "XXXXXXX", ".XX.XX.", ".XX.XX.", ".XXXXX.")
private val ICON_SWORD = listOf(".....XX", "....XXX", "...XX..", ".XXXX..", "..XX...", ".X.X...", "X...X..")
private val ICON_WHEAT = listOf("..X.X..", "..XXX..", ".XXXXX.", "..XXX..", ".XXXXX.", "...X...", "...X...")
private val ICON_PEOPLE = listOf(".XX.XX.", ".XX.XX.", "..X.X..", ".XXXXX.", ".X.X.X.", ".X...X.", ".......")
private val ICON_FLAG = listOf(".X.....", ".XXXXX.", ".XXXX..", ".X.....", ".X.....", ".X.....", ".......")
private val ICON_CLOCK = listOf("..XXX..", ".X...X.", ".X.X.X.", ".X.XX..", ".X...X.", "..XXX..", ".......")
private val ICON_SHIELD = listOf(".XXXXX.", ".X...X.", ".X.X.X.", ".X...X.", "..X.X..", "...X...", ".......")

private fun DrawScope.sprite(
    pattern: List<String>,
    palette: Map<Char, Color>,
    x: Float,
    y: Float,
    px: Float,
) {
    val s = max(1f, round(px))
    pattern.forEachIndexed { row, line ->
        line.forEachIndexed { col, ch ->
            val color = palette[ch] ?: return@forEachIndexed
            // Crisp pixels: snapped origin, exact pixel size, no bleed.
            drawRect(color, Offset(round(x + col * px), round(y + row * px)), Size(s, s))
        }
    }
}

private enum class Tool { NONE, SWORD, HOE, AXE, HAMMER, PACK }

/**
 * Door-height villager. [swing] in -1..1 drives the tool arc while
 * working (farmer hoeing, woodcutter chopping, builder hammering);
 * [facing] flips the tool side with the walking direction.
 */
private fun DrawScope.figure(
    x: Float,
    y: Float,
    px: Float,
    shirt: Color,
    poseB: Boolean,
    tool: Tool = Tool.NONE,
    swing: Float = 0f,
    facing: Float = 1f,
) {
    sprite(
        if (poseB) FIGURE_B else FIGURE_A,
        mapOf(
            'H' to Color(0xFFF0C8A0), 'h' to Color(0xFF4A3220), 'B' to shirt,
            'b' to Color(0xFF5A3C23), 'L' to Color(0xFF2D2D46), 'S' to Color(0xFF1E1E2A),
        ),
        x, y, px,
    )
    val handX = x + (if (facing >= 0) 5f else 0f) * px
    val handY = y + 4 * px
    when (tool) {
        Tool.NONE -> Unit
        Tool.SWORD -> {
            // Upright marching sword with a slight sway.
            val sway = swing * px
            drawRect(Color(0xFFD2D7E1), Offset(handX + sway, y - 2 * px), Size(px, 4 * px))
            drawRect(Color(0xFF8C6432), Offset(handX - px + sway, y + 2 * px), Size(3 * px, px))
        }
        Tool.HOE, Tool.AXE, Tool.HAMMER -> {
            // Handle rotates through an arc; head strikes at swing = 1.
            val ang = (-0.9f + swing * 1.5f) * facing
            val len = 5 * px
            val tipX = handX + sin(ang) * len
            val tipY = handY - cos(ang) * len + px * 2
            drawLine(Color(0xFF8C6432), Offset(handX, handY), Offset(tipX, tipY),
                strokeWidth = max(1.5f, px * 0.8f))
            val head = when (tool) {
                Tool.HOE -> Color(0xFF9A98A0)
                Tool.AXE -> Color(0xFFD2D7E1)
                else -> Color(0xFF6E6A72)
            }
            drawRect(head, Offset(tipX - px, tipY - px * 0.5f), Size(2.2f * px, px))
        }
        Tool.PACK -> {
            // Migrant's pack + bedroll on the back.
            val backX = x + (if (facing >= 0) -1.6f else 4.6f) * px
            drawRect(Color(0xFF9A6A38), Offset(backX, y + 2.2f * px), Size(2.4f * px, 3.4f * px))
            drawRect(Color(0xFFB84A3C), Offset(backX, y + 1.4f * px), Size(2.4f * px, 1.1f * px))
        }
    }
}

// --- Pixel UI: chunky stepped corners, solid panels, pixel icons ---------------
// Text stays in the system font (Persian-readable); only the chrome is pixel.

/** Rectangle with two-step pixel corners instead of a smooth radius. */
private class SteppedCornerShape(private val stepDp: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val s = min(with(density) { stepDp.dp.toPx() }, min(size.width, size.height) / 2f)
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(2 * s, 0f)
            lineTo(w - 2 * s, 0f); lineTo(w - 2 * s, s); lineTo(w - s, s)
            lineTo(w - s, 2 * s); lineTo(w, 2 * s)
            lineTo(w, h - 2 * s); lineTo(w - s, h - 2 * s); lineTo(w - s, h - s)
            lineTo(w - 2 * s, h - s); lineTo(w - 2 * s, h)
            lineTo(2 * s, h); lineTo(2 * s, h - s); lineTo(s, h - s)
            lineTo(s, h - 2 * s); lineTo(0f, h - 2 * s)
            lineTo(0f, 2 * s); lineTo(s, 2 * s); lineTo(s, s); lineTo(2 * s, s)
            close()
        }
        return Outline.Generic(path)
    }
}

@Composable
private fun PixelIcon(pattern: List<String>, color: Color, sizeDp: Int = 16) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val px = size.width / pattern[0].length
        sprite(pattern, mapOf('X' to color), 0f, 0f, px)
    }
}

/** Solid parchment panel with a chunky wood frame — sprites never overlap it. */
@Composable
private fun PixelPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .background(WoodDark, SteppedCornerShape(5f))
            .padding(3.dp)
            .background(Parchment, SteppedCornerShape(4f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/** Chunky pixel button: hard shadow block, presses down by 2dp. */
@Composable
private fun PixelButton(
    label: String,
    icon: List<String>,
    accent: Color,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = Modifier
            .padding(bottom = 3.dp)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(y = 3.dp)
                .background(Ink, SteppedCornerShape(4f)),
        )
        Row(
            modifier = Modifier
                .offset(y = if (pressed) 2.dp else 0.dp)
                .background(accent, SteppedCornerShape(4f))
                .border(2.dp, Ink, SteppedCornerShape(4f))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PixelIcon(icon, Parchment, 15)
            Text(
                label,
                color = Parchment,
                fontFamily = FontFamily.Default,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StatChip(icon: List<String>, label: String, value: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .background(ParchmentShade, SteppedCornerShape(3f))
            .border(1.5.dp, Wood, SteppedCornerShape(3f))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PixelIcon(icon, WoodDark, 15)
        Column {
            Text(label, fontSize = 10.sp, color = WoodDark, fontFamily = FontFamily.Default, maxLines = 1)
            Text(
                value, fontSize = 13.sp, color = Ink, fontFamily = FontFamily.Default,
                fontWeight = FontWeight.Bold, maxLines = 1,
            )
        }
    }
}

/** Segmented pixel trait bar (10 blocks), e.g. جنگاوری ▓▓▓▓▓░░░░░ ۰٫۵۲ */
@Composable
private fun TraitBar(label: String, value: Double, color: Color, modifier: Modifier = Modifier) {
    val filled = (value.coerceIn(0.0, 1.0) * 10).roundToInt()
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, fontSize = 11.sp, color = WoodDark, fontFamily = FontFamily.Default, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(1.5.dp)) {
            for (i in 0 until 10) {
                Box(
                    Modifier
                        .size(width = 6.dp, height = 9.dp)
                        .background(if (i < filled) color else ParchmentShade)
                        .border(1.dp, Ink),
                )
            }
        }
        Text(
            "%.2f".format(value), fontSize = 11.sp, color = Ink,
            fontFamily = FontFamily.Default, maxLines = 1,
        )
    }
}

private data class Snapshot(
    val owner: IntArray,
    val villages: List<VillageInfo>,
    val events: List<VillageEvent>,
    val stats: VillageStats,
)

@Composable
private fun VillageScreen() {
    if (!VillageEngine.available) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(PageBg)
                .padding(16.dp),
        ) {
            PixelPanel(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "دهکده‌ها", fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    color = Ink, fontFamily = FontFamily.Default,
                )
                Text(
                    "کتابخانهٔ نیتیو Rust (libevoui_jni.so) در این بیلد نیست. " +
                        "بیلد CI آن را با cargo-ndk می‌سازد؛ برای بیلد محلی اسکریپت " +
                        "tools/build-rust-android.sh را اجرا کنید.",
                    fontSize = 14.sp, color = Ink, fontFamily = FontFamily.Default,
                )
            }
        }
        return
    }

    var seed by remember { mutableLongStateOf(42L) }
    var running by remember { mutableStateOf(true) }
    var speed by remember { mutableIntStateOf(2) } // sim ticks per animation frame
    var anim by remember { mutableLongStateOf(0L) }

    val world = remember(seed) {
        VillageWorld(seed = seed).also { it.tick(250) } // start with a living world
    }
    DisposableEffect(world) { onDispose { world.close() } }
    val terrain = remember(world) { world.terrainGrid() }

    fun takeSnapshot() = Snapshot(
        owner = world.ownerGrid(),
        villages = world.villages(),
        events = world.events(maxAge = 60),
        stats = world.stats(),
    )

    var snapshot by remember(world) { mutableStateOf(takeSnapshot()) }

    LaunchedEffect(running, speed, world) {
        var frame = 0
        while (true) {
            delay(33)
            anim++
            frame++
            if (running && frame % 2 == 0) {
                world.tick(speed)
                snapshot = takeSnapshot()
            }
        }
    }

    // Camera: zoom relative to whole-map fit, offset in screen pixels.
    var zoom by remember(world) { mutableFloatStateOf(4.5f) }
    var offset by remember(world) { mutableStateOf<Offset?>(null) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val stats = snapshot.stats
    val top = remember(snapshot) {
        snapshot.villages.sortedByDescending { it.territory }.take(4)
    }
    // LOD label mirrors the renderer's cell-size thresholds.
    val lodLabel = run {
        val fit = if (canvasSize.width > 0) {
            min(canvasSize.width, canvasSize.height) / world.width.toFloat()
        } else 4f
        when {
            fit * zoom >= 11f -> "نمای نزدیک"
            fit * zoom >= 6.5f -> "نمای متوسط"
            else -> "کل نقشه"
        }
    }

    // Fixed layout, no scrolling page: header panel, scene (clipped to its
    // own box), control/stats panel. Panels are solid and the canvas can
    // never draw over them.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PageBg)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PixelPanel(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Canvas(modifier = Modifier.size(38.dp)) {
                    val px = size.width / HOUSE[0].length
                    sprite(
                        HOUSE,
                        mapOf(
                            'R' to RoofRed, 'r' to Color(0xFF8E362B), 'C' to Color(0xFF9A8F86),
                            'O' to Ink, 'W' to Color(0xFFF2E6CC), 'w' to Color(0xFFDCC9A4),
                            'T' to Wood, 'D' to WoodDark, 'Y' to Color(0xFFFFD65A),
                        ),
                        0f, size.height - HOUSE.size * px, px,
                    )
                }
                Column {
                    Text(
                        "دهکده‌ها", fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        color = Ink, fontFamily = FontFamily.Default,
                    )
                    Text(
                        "ظاهر هر دهکده از ژنومش می‌آید: باروری یعنی مزرعه و انبار، " +
                            "دفاع یعنی برج و حصار، تهاجم یعنی اردوگاه، گسترش یعنی پراکندگی. " +
                            "با دو انگشت زوم کن و با کشیدن جابه‌جا شو.",
                        fontSize = 12.sp, color = WoodDark, fontFamily = FontFamily.Default,
                    )
                }
            }
        }
        // Chunky wood frame around the scene; the canvas is clipped inside.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(WoodDark, SteppedCornerShape(6f))
                .padding(4.dp)
                .clip(SteppedCornerShape(5f))
                .background(WaterBlue),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(world) {
                        detectTransformGestures { centroid, pan, gestureZoom, _ ->
                            val fit = min(size.width, size.height) / world.width.toFloat()
                            val oldCell = fit * zoom
                            zoom = (zoom * gestureZoom).coerceIn(1f, 28f)
                            val newCell = fit * zoom
                            val o = offset ?: Offset.Zero
                            offset = Offset(
                                centroid.x - (centroid.x - o.x) * (newCell / oldCell) + pan.x,
                                centroid.y - (centroid.y - o.y) * (newCell / oldCell) + pan.y,
                            )
                        }
                    },
            ) {
                val fit = min(size.width, size.height) / world.width
                val cell = fit * zoom
                // Centre on the largest village the first time we know the size.
                val cam = offset ?: run {
                    val biggest = snapshot.villages.maxByOrNull { it.territory }
                    val cx = (biggest?.centerX ?: 128.0).toFloat()
                    val cy = (biggest?.centerY ?: 128.0).toFloat()
                    Offset(size.width / 2 - cx * cell, size.height / 2 - cy * cell)
                }
                // Hard clip: sprites live inside the scene box only.
                clipRect { drawScene(world, terrain, snapshot, cell, cam, anim) }
            }
            // Solid LOD chip over the scene corner (UI chrome, not a sprite).
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .background(Parchment, SteppedCornerShape(3f))
                    .border(1.5.dp, Ink, SteppedCornerShape(3f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                PixelIcon(ICON_MAP, WoodDark, 13)
                Text(
                    lodLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    color = Ink, fontFamily = FontFamily.Default, maxLines = 1,
                )
            }
        }
        PixelPanel(modifier = Modifier.fillMaxWidth()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                PixelButton(
                    label = if (running) "توقف" else "ادامه",
                    icon = if (running) ICON_PAUSE else ICON_PLAY,
                    accent = if (running) RoofRed else GrassAccent,
                ) { running = !running }
                PixelButton("سرعت ×$speed", ICON_SPEED, WaterBlue) {
                    speed = if (speed >= 32) 1 else speed * 2
                }
                PixelButton("جهان تازه", ICON_SPROUT, GrassAccent) {
                    seed = System.nanoTime()
                }
                PixelButton("کل نقشه", ICON_MAP, GoldAccent) {
                    zoom = 1f
                    offset = Offset(
                        0f,
                        max(0f, (canvasSize.height - canvasSize.width) / 2f),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatChip(ICON_CLOCK, "تیک", "${stats.tick}", Modifier.weight(1f))
                StatChip(ICON_HOUSE, "دهکدهٔ زنده", "${stats.alive}", Modifier.weight(1f))
                StatChip(ICON_FLAG, "ساخته‌شده", "${stats.founded}", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatChip(ICON_SWORD, "نبرد", "${stats.battles}", Modifier.weight(1f))
                StatChip(ICON_SHIELD, "زمین گرفته‌شده", "${stats.captured}", Modifier.weight(1f))
                StatChip(
                    ICON_PEOPLE, "جمعیت", "%,.0f".format(stats.population),
                    Modifier.weight(1f),
                )
            }
            Text(
                "بزرگ‌ترین دهکده‌ها · نابودشده ${stats.extinctions}",
                fontSize = 14.sp, fontWeight = FontWeight.Bold,
                color = Ink, fontFamily = FontFamily.Default,
            )
            top.forEach { v ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        // Lineage flag swatch: roof colour + generation stripes.
                        Canvas(modifier = Modifier.size(width = 18.dp, height = 13.dp)) {
                            drawRect(Ink, Offset(0f, 0f), Size(2.5f, size.height))
                            val stripes = 1 + v.generation % 3
                            val sh = (size.height * 0.72f) / stripes
                            for (s in 0 until stripes) {
                                drawRect(
                                    if (s % 2 == 0) hslColor(v.hue, 0.72f, 0.45f) else Parchment,
                                    Offset(2.5f, s * sh),
                                    Size(size.width - 2.5f - s * 2f, sh),
                                )
                            }
                        }
                        Text(
                            "${v.name} · نسل ${v.generation} · جمعیت ${"%,.0f".format(v.population)} · " +
                                "زمین ${v.territory} · جهش ${"%.2f".format(v.mutationRate)}",
                            fontSize = 12.sp, color = Ink,
                            fontFamily = FontFamily.Default, maxLines = 1,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TraitBar("جنگاوری", v.aggression, RoofRed, Modifier.weight(1f))
                        TraitBar("باروری", v.fertility, GrassAccent, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TraitBar("دفاع", v.defense, WaterBlue, Modifier.weight(1f))
                        TraitBar("گسترش", v.expansion, GoldAccent, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

// --- Genome-evolved village layout ----------------------------------------------
// Deterministic from (id, traits): the same village always lays out the same
// way, and its silhouette reads its genome — fertile villages are barns,
// granary, gardens and fields; defensive ones towers/wall/gate; aggressive
// ones tents, banners and a training yard; expansionist ones scattered
// buildings on development paths. Buildings sit on a spaced grid (house is
// ~2.6 cells wide, columns ≥2.8 cells apart): no overlap, ever.

private enum class BuildingKind { HOUSE, BARN, GRANARY, WORKSHOP, SHRINE, MARKET, TENT }

private data class PlacedBuilding(
    val kind: BuildingKind,
    val dx: Float, // cells from village centre
    val dy: Float,
    val variant: Int,
)

private data class FieldPlot(val dx: Float, val dy: Float, val garden: Boolean)

private class VillageLayout(
    val radius: Float,
    val buildings: List<PlacedBuilding>,
    val fields: List<FieldPlot>,
    val towers: List<Pair<Float, Float>>,
    val training: Pair<Float, Float>?,
    val wallRadius: Float,
)

private fun villageRadius(v: VillageInfo): Float =
    (max(2.6f, sqrt(v.territory / PI.toFloat()) * 0.62f) *
        (0.92f + 0.30f * v.expansion.toFloat().coerceIn(0f, 1f))).coerceAtMost(17f)

private fun layoutVillage(v: VillageInfo): VillageLayout {
    val expansion = v.expansion.toFloat().coerceIn(0f, 1f)
    val fertility = v.fertility.toFloat().coerceIn(0f, 1f)
    val aggression = v.aggression.toFloat().coerceIn(0f, 1f)
    val defense = v.defense.toFloat().coerceIn(0f, 1f)
    // Expansionist villages sprawl; compact ones hug the plaza.
    val radius = villageRadius(v)
    val spacingX = 2.8f + 0.8f * expansion
    val spacingY = spacingX * 0.9f
    val jitter = 0.12f + 0.55f * expansion

    val slots = mutableListOf<Pair<Float, Float>>()
    val gridR = (radius / spacingY).toInt() + 1
    for (gy in -gridR..gridR) for (gx in -gridR..gridR) {
        val dx = gx * spacingX +
            (prand(v.id.toLong() * 131 + gx * 17L + gy * 41L) - 0.5f) * jitter
        val dy = gy * spacingY +
            (prand(v.id.toLong() * 197 + gx * 29L + gy * 13L) - 0.5f) * jitter * 0.8f
        val d = sqrt(dx * dx + dy * dy)
        if (d in 1.7f..(radius + 1.1f)) slots.add(dx to dy) // plaza stays clear
    }
    slots.sortBy { it.first * it.first + it.second * it.second }

    val total = min(
        (2 + (v.population / 260).toInt() + v.territory / 90).coerceIn(2, 26),
        slots.size,
    )
    // Trait quotas for special buildings (houses always keep the majority).
    var barns = when {
        fertility > 0.75f -> 3
        fertility > 0.60f -> 2
        fertility > 0.45f -> 1
        else -> 0
    }
    var tents = when {
        aggression > 0.75f -> 3
        aggression > 0.58f -> 2
        aggression > 0.45f -> 1
        else -> 0
    }
    val granary = if (fertility > 0.62f && v.population > 400) 1 else 0
    val market = if (v.population > 1100 || (expansion > 0.68f && v.population > 600)) 1 else 0
    val workshop = if (v.population > 750 || v.generation >= 4) 1 else 0
    val shrine = if (v.generation >= 2 || v.population > 900) 1 else 0
    while (barns + tents + granary + market + workshop + shrine > max(0, total - 2)) {
        if (tents > 0) tents-- else if (barns > 0) barns-- else break
    }

    val available = slots.toMutableList()
    val placed = mutableListOf<PlacedBuilding>()
    // Preferred ring (fraction of radius): market/shrine by the plaza,
    // workshop mid-village, granary/barns/tents toward the edge.
    fun placeSpecial(kind: BuildingKind, ring: Float, salt: Long) {
        if (available.isEmpty()) return
        var best = 0
        var bestScore = Float.MAX_VALUE
        available.forEachIndexed { i, (dx, dy) ->
            val d = sqrt(dx * dx + dy * dy) / max(1f, radius)
            val score = abs(d - ring) + prand(v.id.toLong() * salt + i) * 0.18f
            if (score < bestScore) {
                bestScore = score
                best = i
            }
        }
        val (dx, dy) = available.removeAt(best)
        placed.add(PlacedBuilding(kind, dx, dy, (prand(v.id.toLong() * salt + 7) * 3).toInt()))
    }
    repeat(market) { placeSpecial(BuildingKind.MARKET, 0.32f, 307) }
    repeat(shrine) { placeSpecial(BuildingKind.SHRINE, 0.40f, 311) }
    repeat(workshop) { placeSpecial(BuildingKind.WORKSHOP, 0.55f, 313) }
    repeat(granary) { placeSpecial(BuildingKind.GRANARY, 0.72f, 317) }
    repeat(barns) { placeSpecial(BuildingKind.BARN, 0.85f, 331) }
    repeat(tents) { placeSpecial(BuildingKind.TENT, 0.95f, 337) }
    // Houses fill the nearest remaining slots; variant follows generation
    // (founders: thatch cottages, later generations: tall houses).
    val houses = max(0, total - placed.size)
    available.take(houses).forEachIndexed { i, (dx, dy) ->
        val roll = prand(v.id.toLong() * 401 + i * 19L)
        val variant = when {
            v.generation >= 3 && roll < 0.45f -> 1
            v.generation <= 1 && roll < 0.5f -> 2
            roll < 0.22f -> 1
            roll < 0.4f -> 2
            else -> 0
        }
        placed.add(PlacedBuilding(BuildingKind.HOUSE, dx, dy, variant))
    }
    placed.sortBy { it.dy } // painter's order

    // Training yard on the outer ring for aggressive villages.
    val training = if (aggression > 0.5f) {
        val a = prand(v.id.toLong() * 503) * (2 * PI).toFloat()
        (cos(a) * (radius + 2.1f)) to (sin(a) * (radius + 2.1f) * 0.88f)
    } else null

    // Fields + gardens ring the outside; count follows fertility.
    val fieldCount = ((v.territory / 80) + (fertility * 5).toInt()).coerceIn(0, 8)
    val gardenCount = if (fertility > 0.6f) 2 else if (fertility > 0.45f) 1 else 0
    val fields = mutableListOf<FieldPlot>()
    for (fi in 0 until fieldCount + gardenCount) {
        val garden = fi >= fieldCount
        // Golden-angle spread keeps plots apart; nudge off the training yard.
        var a = prand(v.id.toLong() * 733) * (2 * PI).toFloat() + fi * 2.39996f
        if (training != null) {
            val ta = kotlin.math.atan2(training.second, training.first)
            if (abs(((a - ta + PI.toFloat()) % (2 * PI).toFloat()) - PI.toFloat()) < 0.55f) {
                a += 0.8f
            }
        }
        val fr = radius + if (garden) 1.15f else 2.0f
        fields.add(FieldPlot(cos(a) * fr, sin(a) * fr * 0.88f, garden))
    }

    val wallRadius = radius + 1.35f
    val towerCount = when {
        defense > 0.82f -> 4
        defense > 0.68f -> 2
        defense > 0.52f && v.population > 350 -> 1
        else -> 0
    }
    val towers = (0 until towerCount).map { ti ->
        val a = (-PI / 4 + ti * PI / 2).toFloat() // NE, SE, SW, NW on the wall
        (cos(a) * wallRadius) to (sin(a) * wallRadius * 0.88f)
    }
    return VillageLayout(radius, placed, fields, towers, training, wallRadius)
}

// --- Zoom LOD -------------------------------------------------------------------
// Close: full sprites + role animation. Medium: simplified buildings, dots
// for people, name labels. Whole-map: identity markers only.

private enum class Lod { CLOSE, MEDIUM, FAR }

private fun lodFor(cell: Float): Lod = when {
    cell >= 11f -> Lod.CLOSE
    cell >= 6.5f -> Lod.MEDIUM
    else -> Lod.FAR
}

/** Outlined map label (RimWorld-style readability over any terrain). */
private fun DrawScope.mapLabel(text: String, x: Float, y: Float, sizePx: Float) {
    if (text.isEmpty()) return
    val stroke = Paint().apply {
        isAntiAlias = true
        textSize = sizePx
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        style = Paint.Style.STROKE
        strokeWidth = sizePx / 5f
        color = android.graphics.Color.rgb(38, 30, 20)
    }
    val fill = Paint().apply {
        isAntiAlias = true
        textSize = sizePx
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        color = android.graphics.Color.rgb(255, 246, 222)
    }
    drawContext.canvas.nativeCanvas.drawText(text, x, y, stroke)
    drawContext.canvas.nativeCanvas.drawText(text, x, y, fill)
}

private fun terrainColor(kind: Int, mx: Int, my: Int): Color {
    val hash = hash2(mx, my, 99)
    val base = when (kind) {
        0 -> Color(0xFF346EBE) // water
        4 -> Color(0xFFE2CD96) // sand
        2 -> Color(0xFF40823E) // forest
        3 -> Color(0xFF807E84) // mountain
        else -> if (hash2(mx / 3, my / 3, 7) % 3L == 0L) {
            Color(0xFF6FB457)
        } else {
            Color(0xFF7CBC5E)
        } // grass patches
    }
    // Per-tile texture variation: slight deterministic light/dark mottling.
    val shade = ((hash % 7) - 3) * 0.016f
    return if (shade >= 0) mix(base, Color.White, shade) else mix(base, Color.Black, -shade)
}

private fun DrawScope.drawScene(
    world: VillageWorld,
    terrain: IntArray,
    snap: Snapshot,
    cell: Float,
    cam: Offset,
    anim: Long,
) {
    val w = world.width
    val h = world.height
    val lod = lodFor(cell)
    val byId = snap.villages.associateBy { it.id }
    // Cells near a village centre stay clear of trees/peaks so houses,
    // plaza and paths are never covered (pixel-village readability rule).
    val nearVillage = BooleanArray(w * h)
    for (v in snap.villages) {
        val r = (max(2.2f, sqrt(v.territory / PI.toFloat()) * 0.62f) + 1.6f).toInt()
        val cx = v.centerX.toInt()
        val cy = v.centerY.toInt()
        for (dy in -r..r) for (dx in -r..r) {
            if (dx * dx + dy * dy <= r * r) {
                nearVillage[(((cy + dy) % h + h) % h) * w + ((cx + dx) % w + w) % w] = true
            }
        }
    }
    fun screenX(mx: Float) = cam.x + mx * cell
    fun screenY(my: Float) = cam.y + my * cell
    fun kindAt(mx: Int, my: Int): Int =
        terrain[(((my % h) + h) % h) * w + ((mx % w) + w) % w]

    // --- terrain tiles (visible range only, toroidal wrap) ------------------
    val tintAlpha = when (lod) {
        Lod.FAR -> 0.24f
        Lod.MEDIUM -> 0.15f
        Lod.CLOSE -> 0.10f
    }
    val edgeDirs = arrayOf(
        intArrayOf(1, 0), intArrayOf(-1, 0), intArrayOf(0, 1), intArrayOf(0, -1),
    )
    val x0 = floor(-cam.x / cell).toInt() - 1
    val y0 = floor(-cam.y / cell).toInt() - 1
    val x1 = floor((size.width - cam.x) / cell).toInt() + 1
    val y1 = floor((size.height - cam.y) / cell).toInt() + 1
    for (gy in y0..y1) {
        for (gx in x0..x1) {
            val mx = ((gx % w) + w) % w
            val my = ((gy % h) + h) % h
            val i = my * w + mx
            if (i !in terrain.indices || i !in snap.owner.indices) continue
            val kind = terrain[i]
            val hash = hash2(mx, my, 99)
            val sx = screenX(gx.toFloat())
            val sy = screenY(gy.toFloat())
            val tile = max(1f, round(cell))
            drawRect(terrainColor(kind, mx, my), Offset(round(sx), round(sy)), Size(tile, tile))
            val owner = snap.owner[i]
            if (owner >= 0) {
                byId[owner]?.let { v ->
                    drawRect(
                        hslColor(v.hue, 0.65f, 0.5f, alpha = tintAlpha),
                        Offset(round(sx), round(sy)), Size(tile, tile),
                    )
                }
            }

            if (lod != Lod.FAR) {
                // Biome edge blending: dithered transition strips toward
                // unlike neighbours, foam where water meets land, wet
                // sand where land meets water (Stardew-style soft edges
                // kept pixel-crisp).
                val strip = cell * 0.30f
                val dither = max(1.5f, cell / 5f)
                for ((ddx, ddy) in edgeDirs) {
                    val nk = kindAt(mx + ddx, my + ddy)
                    if (nk == kind) continue
                    val foam = kind == 0 && nk != 0
                    val wet = kind != 0 && nk == 0
                    val edgeColor = when {
                        foam -> Color(0xFFF4EFE0)
                        wet -> Color(0xFFC9B078)
                        else -> terrainColor(nk, mx + ddx, my + ddy)
                    }
                    val sw = if (foam || wet) cell * 0.18f else strip
                    val ex = when (ddx) {
                        1 -> sx + cell - sw
                        -1 -> sx
                        else -> sx
                    }
                    val ey = when (ddy) {
                        1 -> sy + cell - sw
                        -1 -> sy
                        else -> sy
                    }
                    val ew = if (ddx != 0) sw else cell
                    val eh = if (ddy != 0) sw else cell
                    drawRect(edgeColor.copy(alpha = if (foam) 0.85f else 0.38f),
                        Offset(ex, ey), Size(ew, eh))
                    if (!foam && !wet) {
                        // Checker dither so the blend stays pixel art.
                        var k = 0
                        while (k * dither < cell) {
                            if ((k + mx + my) % 2 == 0) {
                                val dxp = if (ddx != 0) ex + (sw - dither) / 2 else sx + k * dither
                                val dyp = if (ddy != 0) ey + (sw - dither) / 2 else sy + k * dither
                                drawRect(edgeColor.copy(alpha = 0.55f),
                                    Offset(dxp, dyp), Size(dither, dither))
                            }
                            k++
                        }
                    }
                }
            }

            // Texture detail.
            val px = max(1f, cell / 6f)
            when (lod) {
                Lod.FAR -> Unit // markers carry identity at whole-map zoom
                Lod.MEDIUM -> when (kind) {
                    0 -> if (hash % 5L == 0L) {
                        drawRect(Color(0xFF78B4EB), Offset(sx + px, sy + cell / 2),
                            Size(cell - 2 * px, max(1f, px * 0.7f)))
                    }
                    2 -> if (hash % 3L != 0L && !nearVillage[i]) {
                        // Simplified pine: two stacked canopy blocks.
                        val tw = cell * 0.52f
                        drawRect(Color(0xFF2E7D3A), Offset(sx + (cell - tw) / 2, sy + cell * 0.30f),
                            Size(tw, cell * 0.42f))
                        drawRect(Color(0xFF3E9C4E), Offset(sx + cell * 0.36f, sy + cell * 0.08f),
                            Size(cell * 0.28f, cell * 0.30f))
                        drawRect(Color(0xFF604024), Offset(sx + cell * 0.46f, sy + cell * 0.72f),
                            Size(cell * 0.09f, cell * 0.26f))
                    }
                    3 -> if (!nearVillage[i]) {
                        drawRect(Color(0xFF6E6C74), Offset(sx + cell * 0.16f, sy + cell * 0.42f),
                            Size(cell * 0.68f, cell * 0.52f))
                        drawRect(Color(0xFFF5F8FC), Offset(sx + cell * 0.38f, sy + cell * 0.16f),
                            Size(cell * 0.24f, cell * 0.30f))
                    }
                    1 -> if (owner >= 0 && hash % 6L == 0L) {
                        for (row in 0..2) {
                            drawRect(Color(0xFFD6BA4A), Offset(sx, sy + px + row * 2 * px),
                                Size(cell, px))
                        }
                    }
                    else -> Unit
                }
                Lod.CLOSE -> when (kind) {
                    0 -> {
                        // Animated sparkle drifting across the water.
                        if ((hash + anim / 14) % 6L == 0L) {
                            val off = ((hash shr 8) % 4) * px
                            drawRect(Color(0xFF9CC8F2), Offset(sx + px + off, sy + cell * 0.45f),
                                Size(cell * 0.42f, max(1.5f, px * 0.8f)))
                        }
                    }
                    4 -> { // sand speckles + occasional shell
                        if (hash % 3L == 0L) {
                            drawRect(Color(0xFFCDB27C),
                                Offset(sx + (hash % 5) * px, sy + ((hash shr 8) % 5) * px),
                                Size(px, px))
                        }
                        if (hash % 23L == 0L) {
                            drawRect(Color(0xFFFFF4E0),
                                Offset(sx + cell * 0.4f, sy + cell * 0.4f), Size(px * 1.4f, px))
                        }
                    }
                    2 -> if (hash % 3L != 0L && !nearVillage[i]) {
                        // Varied pines: size/tint jitter per tile.
                        val tp = max(1f, cell * (0.15f + (hash % 4) * 0.016f))
                        val tint = (hash % 5) * 0.05f
                        sprite(
                            TREE,
                            mapOf(
                                'G' to mix(Color(0xFF2E7D3A), Color(0xFF57B368), tint),
                                'g' to Color(0xFF1F5C2A), 'T' to Color(0xFF604024),
                            ),
                            sx + cell / 2 - 3 * tp, sy + cell - 8 * tp, tp,
                        )
                    }
                    3 -> if (!nearVillage[i]) {
                        val pp = max(1f, cell * 0.11f)
                        sprite(
                            PEAK,
                            mapOf(
                                'W' to Color(0xFFF5F8FC), 'M' to Color(0xFF7A7882),
                                'm' to Color(0xFF5C5A64),
                            ),
                            sx + cell / 2 - 6 * pp, sy + cell - 6 * pp, pp,
                        )
                        if (hash % 4L == 0L) { // scree at the foot
                            drawRect(Color(0xFF9A98A0),
                                Offset(sx + (hash % 5) * px, sy + cell - px * 1.4f),
                                Size(px, px * 0.8f))
                        }
                    }
                    1 -> {
                        if (owner >= 0 && hash % 6L == 0L) {
                            // Field with crop rows.
                            for (row in 0..2) {
                                drawRect(Color(0xFFD6BA4A), Offset(sx, sy + px + row * 2 * px),
                                    Size(cell, px))
                            }
                        } else {
                            if (hash % 4L == 0L) { // grass blades
                                val bx = sx + (hash % 5) * px
                                val by = sy + ((hash shr 8) % 5) * px
                                drawRect(Color(0xFF4E8C3E), Offset(bx, by), Size(px * 0.6f, px * 1.3f))
                                drawRect(Color(0xFF4E8C3E), Offset(bx + px, by + px * 0.4f),
                                    Size(px * 0.6f, px))
                            }
                            if (hash % 11L == 0L) { // wildflower
                                val fc = when ((hash shr 12) % 3L) {
                                    0L -> Color(0xFFFFF0A0)
                                    1L -> Color(0xFFF2A0C0)
                                    else -> Color(0xFFFFFFFF)
                                }
                                drawRect(fc, Offset(sx + (hash % 5) * px, sy + ((hash shr 8) % 5) * px),
                                    Size(px, px))
                            }
                        }
                    }
                    else -> Unit
                }
            }

            // Territory border in the owner's colour (readable at all zooms).
            if (owner >= 0) {
                val border = byId[owner]?.let { hslColor(it.hue, 0.7f, 0.30f, alpha = 0.9f) }
                    ?: Color(0xFF3A3A3A)
                val bw = when (lod) {
                    Lod.FAR -> 2f
                    Lod.MEDIUM -> max(1.5f, cell * 0.10f)
                    Lod.CLOSE -> max(1.5f, cell * 0.06f)
                }
                if (snap.owner[my * w + (mx + 1) % w] != owner) {
                    drawRect(border, Offset(sx + cell - bw, sy), Size(bw, cell))
                }
                if (snap.owner[((my + 1) % h) * w + mx] != owner) {
                    drawRect(border, Offset(sx, sy + cell - bw), Size(cell, bw))
                }
            }
        }
    }

    if (lod == Lod.FAR) {
        drawFarMarkers(snap, cell, cam, w, h)
        drawEvents(snap, cell, cam, anim, w, h, lod)
        drawVillageLabels(snap, cell, cam, w, h, count = 8)
        return
    }

    // --- villages -------------------------------------------------------------
    val sorted = snap.villages.sortedBy { it.territory }
    for (wrapY in -1..1) for (wrapX in -1..1) {
        for (v in sorted) {
            val cx = v.centerX.toFloat() + wrapX * w
            val cy = v.centerY.toFloat() + wrapY * h
            val scx = screenX(cx)
            val scy = screenY(cy)
            val margin = (villageRadius(v) + 6f) * cell
            if (scx < -margin || scx > size.width + margin ||
                scy < -margin || scy > size.height + margin
            ) continue
            val layout = layoutVillage(v)
            if (lod == Lod.CLOSE) {
                drawVillageClose(v, layout, scx, scy, cell, anim)
            } else {
                drawVillageMedium(v, layout, scx, scy, cell, anim)
            }
        }
    }

    drawEvents(snap, cell, cam, anim, w, h, lod)
    if (lod == Lod.MEDIUM) drawVillageLabels(snap, cell, cam, w, h, count = 5)
}

/** Name labels for the largest villages, on whichever wrap copy is visible. */
private fun DrawScope.drawVillageLabels(
    snap: Snapshot,
    cell: Float,
    cam: Offset,
    w: Int,
    h: Int,
    count: Int,
) {
    val topIds = snap.villages.sortedByDescending { it.territory }.take(count).map { it.id }.toSet()
    val labelPx = (cell * 3.2f).coerceIn(26f, 40f)
    for (v in snap.villages) {
        if (v.id !in topIds) continue
        for (wrapY in -1..1) for (wrapX in -1..1) {
            val scx = cam.x + (v.centerX.toFloat() + wrapX * w) * cell
            val scy = cam.y + (v.centerY.toFloat() + wrapY * h) * cell
            if (scx < -60 || scx > size.width + 60 || scy < -60 || scy > size.height + 60) continue
            val lift = max(16f, sqrt(v.territory.toFloat()) * cell * 0.55f) + labelPx * 0.7f
            mapLabel(v.name, scx, scy - lift, labelPx)
        }
    }
}

/**
 * Whole-map identity markers: stepped colour blob (size = territory),
 * lineage flag, and an icon for the village's dominant trait — every
 * village stays recognisable with the whole 192x192 map on screen.
 */
private fun DrawScope.drawFarMarkers(snap: Snapshot, cell: Float, cam: Offset, w: Int, h: Int) {
    for (v in snap.villages.sortedBy { it.territory }) {
        for (wrapY in -1..1) for (wrapX in -1..1) {
            val scx = cam.x + (v.centerX.toFloat() + wrapX * w) * cell
            val scy = cam.y + (v.centerY.toFloat() + wrapY * h) * cell
            if (scx < -40 || scx > size.width + 40 || scy < -40 || scy > size.height + 40) continue
            val r = (6f + sqrt(v.territory.toFloat()) * 0.55f).coerceIn(7f, 21f)
            // Stepped pixel blob: dark outline pass, colour pass, highlight.
            fun blob(radius: Float, color: Color, ox: Float = 0f, oy: Float = 0f) {
                var dy = -radius
                while (dy <= radius) {
                    val half = sqrt(max(0f, radius * radius - dy * dy))
                    val snapped = (half / 3f).roundToInt() * 3f
                    if (snapped > 0f) {
                        drawRect(color, Offset(scx + ox - snapped, scy + oy + dy),
                            Size(snapped * 2, 3f))
                    }
                    dy += 3f
                }
            }
            blob(r + 2.5f, Ink)
            blob(r, hslColor(v.hue, 0.72f, 0.48f))
            blob(r * 0.55f, hslColor(v.hue, 0.72f, 0.62f, alpha = 0.55f), -r * 0.22f, -r * 0.30f)
            // Dominant-trait icon in parchment on the blob.
            val icon = when {
                v.aggression >= v.fertility && v.aggression >= v.defense &&
                    v.aggression >= v.expansion -> ICON_SWORD
                v.fertility >= v.defense && v.fertility >= v.expansion -> ICON_WHEAT
                v.defense >= v.expansion -> ICON_SHIELD
                else -> ICON_FLAG
            }
            val ipx = max(1.6f, r * 0.30f)
            sprite(icon, mapOf('X' to Parchment), scx - 3.5f * ipx, scy - 3.5f * ipx, ipx)
            // Lineage flag on a pole at the blob's top-right.
            val poleX = scx + r * 0.55f
            val poleTop = scy - r - 12f
            drawRect(Ink, Offset(poleX, poleTop), Size(2.5f, r + 12f))
            val stripes = 1 + v.generation % 3
            for (s in 0 until stripes) {
                drawRect(
                    if (s % 2 == 0) hslColor(v.hue, 0.72f, 0.45f) else Parchment,
                    Offset(poleX + 2.5f, poleTop + s * 4f),
                    Size(13f - s * 3f, 4f),
                )
            }
        }
    }
}

// --- Close-zoom village drawing --------------------------------------------------

private val DirtPath = Color(0xFFC9A86A)
private val DirtPathEdge = Color(0xFFB8945A)

/** Textured dirt path segment (horizontal or vertical) with stone speckles. */
private fun DrawScope.pathSegment(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, seed: Long) {
    val horizontal = abs(x2 - x1) >= abs(y2 - y1)
    val left = min(x1, x2) - width / 2
    val top = min(y1, y2) - width / 2
    val wdt = abs(x2 - x1) + width
    val hgt = abs(y2 - y1) + width
    drawRect(DirtPathEdge, Offset(left, top), Size(wdt, hgt))
    val inset = max(1.5f, width * 0.14f)
    drawRect(DirtPath, Offset(left + inset, top + inset),
        Size(max(1f, wdt - 2 * inset), max(1f, hgt - 2 * inset)))
    // Stepping stones / worn speckles along the path.
    val len = max(wdt, hgt)
    val step = max(9f, width * 1.5f)
    var d = step * 0.5f
    var k = 0
    while (d < len - step * 0.3f) {
        val jitter = (prand(seed + k * 31L) - 0.5f) * width * 0.4f
        val sxp = if (horizontal) left + d else x1 + jitter
        val syp = if (horizontal) y1 + jitter else top + d
        val s = max(2f, width * 0.20f)
        drawRect(Color(0xFFA98A58), Offset(sxp - s / 2, syp - s / 2), Size(s, s * 0.8f))
        d += step
        k++
    }
}

/** L-shaped path plaza -> door, matching how villagers walk. */
private fun DrawScope.pathL(cx: Float, cy: Float, hx: Float, hy: Float, width: Float, seed: Long) {
    pathSegment(cx, cy, hx, cy, width, seed)
    pathSegment(hx, cy, hx, hy, width, seed xor 0x5EED)
}

private fun DrawScope.fieldPlot(fx: Float, fy: Float, cell: Float, garden: Boolean, seed: Long) {
    val fw = (if (garden) 1.5f else 2.1f) * cell
    val fh = (if (garden) 1.0f else 1.35f) * cell
    drawRect(Color(0xFF7A5A34), Offset(fx - fw / 2, fy - fh / 2), Size(fw, fh))
    drawRect(Color(0xFF8A6A3C), Offset(fx - fw / 2 + 2f, fy - fh / 2 + 2f), Size(fw - 4f, fh - 4f))
    val rows = if (garden) 3 else 4
    for (row in 0 until rows) {
        val ry = fy - fh / 2 + (row + 0.5f) * fh / rows
        if (garden) {
            // Garden rows: green tufts with flower dots.
            var gx = fx - fw / 2 + cell * 0.18f
            var k = 0
            while (gx < fx + fw / 2 - cell * 0.12f) {
                drawRect(Color(0xFF4E9C46), Offset(gx, ry - cell * 0.07f),
                    Size(cell * 0.14f, cell * 0.14f))
                if ((k + row) % 2 == 0) {
                    drawRect(
                        if (prand(seed + k * 7L + row) < 0.5f) Color(0xFFF2A0C0)
                        else Color(0xFFFFD65A),
                        Offset(gx + cell * 0.03f, ry - cell * 0.13f),
                        Size(cell * 0.08f, cell * 0.08f),
                    )
                }
                gx += cell * 0.34f
                k++
            }
        } else {
            drawRect(Color(0xFFD6BA4A), Offset(fx - fw / 2 + 3f, ry - cell * 0.05f),
                Size(fw - 6f, max(1.5f, cell * 0.11f)))
        }
    }
}

/** Generation-striped lineage pennant (stripes = 1 + generation % 3). */
private fun DrawScope.pennant(x: Float, y: Float, px: Float, hue: Float, generation: Int) {
    val stripes = 1 + generation % 3
    for (s in 0 until stripes) {
        drawRect(
            if (s % 2 == 0) hslColor(hue, 0.72f, 0.45f) else Parchment,
            Offset(x, y + s * px),
            Size(px * (3.4f - s * 0.8f), px),
        )
    }
}

private fun DrawScope.bannerPole(
    x: Float, y: Float, cell: Float, hue: Float, generation: Int, anim: Long, phase: Float,
) {
    val poleH = cell * 1.5f
    drawRect(Color(0xFF5E4226), Offset(x, y - poleH), Size(max(2f, cell * 0.09f), poleH))
    val wave = sin(anim * 0.12f + phase) * cell * 0.05f
    pennant(x + cell * 0.09f, y - poleH + wave, max(2f, cell * 0.16f), hue, generation)
}

/** Shrine totem: stacked carved segments, taller in later generations. */
private fun DrawScope.totem(x: Float, y: Float, cell: Float, v: VillageInfo) {
    val segW = cell * 0.85f
    val segH = cell * 0.52f
    val segments = 2 + min(3, v.generation)
    // Offering stones at the base.
    drawRect(Color(0xFF9A98A0), Offset(x - segW * 0.9f, y - cell * 0.16f),
        Size(cell * 0.34f, cell * 0.16f))
    drawRect(Color(0xFF7E7C86), Offset(x + segW * 0.55f, y - cell * 0.16f),
        Size(cell * 0.34f, cell * 0.16f))
    for (s in 0 until segments) {
        val sy = y - (s + 1) * segH
        val body = if (s % 2 == 0) Color(0xFF8A6238) else Color(0xFF75522E)
        drawRect(Ink, Offset(x - segW / 2 - 1.5f, sy - 1.5f), Size(segW + 3f, segH + 3f))
        drawRect(body, Offset(x - segW / 2, sy), Size(segW, segH))
        // Carved eyes + mouth in lineage colour / parchment.
        val eye = cell * 0.13f
        drawRect(Parchment, Offset(x - segW * 0.32f, sy + segH * 0.24f), Size(eye, eye))
        drawRect(Parchment, Offset(x + segW * 0.32f - eye, sy + segH * 0.24f), Size(eye, eye))
        drawRect(hslColor(v.hue, 0.72f, 0.45f), Offset(x - segW * 0.22f, sy + segH * 0.62f),
            Size(segW * 0.44f, cell * 0.09f))
    }
    val topY = y - segments * segH
    drawRect(Color(0xFF5E4226), Offset(x - 1.5f, topY - cell * 0.55f), Size(3f, cell * 0.55f))
    pennant(x + 1.5f, topY - cell * 0.55f, max(2f, cell * 0.15f), v.hue, v.generation)
}

private fun buildingPalette(v: VillageInfo, kind: BuildingKind, variant: Int): Map<Char, Color> {
    // Roof identity: lineage hue, nudged by generation; founders' thatch
    // mixes toward straw brown, later generations saturate.
    val roofHue = v.hue + v.generation * 0.008f
    var roof = hslColor(roofHue, 0.66f + min(0.14f, v.generation * 0.02f), 0.45f)
    if (variant == 2 || v.generation == 0) roof = mix(roof, Color(0xFFB08A44), 0.45f)
    if (kind == BuildingKind.BARN) roof = mix(roof, Color(0xFF8E4A34), 0.45f)
    val wall = mix(Color(0xFFF2E6CC), hslColor(v.hue, 0.5f, 0.6f), 0.07f * (v.lineage % 3))
    return mapOf(
        'R' to roof,
        'r' to mix(roof, Color.Black, 0.24f),
        'C' to if (kind == BuildingKind.TENT) {
            mix(Color(0xFFE4D2A4), hslColor(v.hue, 0.6f, 0.5f), 0.30f)
        } else {
            Color(0xFF9A8F86)
        },
        'c' to mix(Color(0xFFE4D2A4), Color.Black, 0.22f),
        'O' to Ink,
        'W' to if (kind == BuildingKind.BARN) Color(0xFFB06A44) else wall,
        'w' to if (kind == BuildingKind.BARN) Color(0xFF96562F) else Color(0xFFDCC9A4),
        'T' to Wood,
        'D' to WoodDark,
        'Y' to Color(0xFFFFD65A),
        'X' to Color(0xFF6E3E22),
        'S' to Color(0xFFA8A6AE),
        's' to Color(0xFF7E7C86),
        'F' to hslColor(v.hue, 0.72f, 0.45f),
        'A' to hslColor(v.hue, 0.72f, 0.48f),
        'a' to Parchment,
        'G' to Color(0xFF6E6A72),
        'B' to Color(0xFF9A6A38),
    )
}

private fun DrawScope.drawBuildingClose(
    b: PlacedBuilding, hx: Float, hy: Float, cell: Float, v: VillageInfo, anim: Long,
) {
    val palette = buildingPalette(v, b.kind, b.variant)
    val spec = when (b.kind) {
        BuildingKind.HOUSE -> when (b.variant) {
            1 -> HOUSE_B to 0.20f
            2 -> HOUSE_C to 0.175f
            else -> HOUSE to 0.20f
        }
        BuildingKind.BARN -> BARN to 0.19f
        BuildingKind.GRANARY -> GRANARY to 0.19f
        BuildingKind.WORKSHOP -> WORKSHOP to 0.20f
        BuildingKind.MARKET -> MARKET to 0.20f
        BuildingKind.TENT -> TENT to 0.19f
        BuildingKind.SHRINE -> null to 0.20f
    }
    val pattern = spec.first
    if (pattern == null) { // shrine totem is procedural
        drawRect(Color(0, 0, 0, 40), Offset(hx - cell * 0.6f, hy - cell * 0.08f),
            Size(cell * 1.2f, cell * 0.16f))
        totem(hx, hy, cell, v)
        return
    }
    val px = max(1f, cell * spec.second)
    val bw = pattern[0].length * px
    val bh = pattern.size * px
    drawRect(Color(0, 0, 0, 46), Offset(hx - bw / 2, hy - px * 0.4f), Size(bw, px * 1.5f))
    sprite(pattern, palette, hx - bw / 2, hy - bh, px)
    // Tile rows on later-generation roofs.
    if (b.kind == BuildingKind.HOUSE && v.generation >= 3 && b.variant != 2) {
        val roofCol = palette.getValue('r').copy(alpha = 0.55f)
        drawRect(roofCol, Offset(hx - bw * 0.30f, hy - bh + px * 3.4f), Size(bw * 0.60f, px * 0.55f))
        drawRect(roofCol, Offset(hx - bw * 0.40f, hy - bh + px * 4.6f), Size(bw * 0.80f, px * 0.55f))
    }
    // Pennant on tall houses / market / barn in established villages.
    if (v.generation >= 2 &&
        (b.kind == BuildingKind.MARKET || (b.kind == BuildingKind.HOUSE && b.variant == 1))
    ) {
        val topX = hx + (if (b.kind == BuildingKind.MARKET) -bw * 0.42f else -px * 0.5f)
        drawRect(Color(0xFF5E4226), Offset(topX, hy - bh - px * 2.2f), Size(max(1.5f, px * 0.5f), px * 2.2f))
        pennant(topX + px * 0.5f, hy - bh - px * 2.2f, max(1.8f, px * 0.8f), v.hue, v.generation)
    }
    // Workshop chimney smoke.
    if (b.kind == BuildingKind.WORKSHOP) {
        for (k in 0..2) {
            val rise = ((anim / 7 + k * 5) % 15).toFloat()
            val alpha = 0.5f * (1f - rise / 15f)
            drawRect(
                Color(0.62f, 0.62f, 0.65f, alpha = alpha),
                Offset(hx + bw * 0.24f + rise * 0.35f, hy - bh - rise * px * 0.55f),
                Size(px * (1.1f + rise * 0.09f), px * (1.1f + rise * 0.09f)),
            )
        }
    }
}

private fun DrawScope.drawVillageClose(
    v: VillageInfo, layout: VillageLayout, scx: Float, scy: Float, cell: Float, anim: Long,
) {
    val roof = hslColor(v.hue, 0.72f, 0.45f)

    // Development paths first (under everything): expansionist villages
    // push stone paths out to fields, the training yard and beyond.
    val pathW = max(2.5f, cell * 0.42f)
    if (v.expansion > 0.5) {
        for ((i, f) in layout.fields.withIndex()) {
            pathL(scx, scy, scx + f.dx * cell, scy + f.dy * cell, pathW * 0.8f,
                v.id.toLong() * 601 + i * 37L)
        }
        val spokes = 2 + (v.expansion * 3).toInt()
        for (s in 0 until spokes) {
            val a = prand(v.id.toLong() * 607 + s * 41L) * (2 * PI).toFloat()
            val ex = scx + cos(a) * (layout.radius + 3.4f) * cell
            val ey = scy + sin(a) * (layout.radius + 3.4f) * 0.88f * cell
            pathL(scx, scy, ex, ey, pathW * 0.7f, v.id.toLong() * 613 + s * 43L)
        }
    } else if (v.fertility > 0.55) {
        for ((i, f) in layout.fields.withIndex()) {
            pathL(scx, scy, scx + f.dx * cell, scy + f.dy * cell, pathW * 0.75f,
                v.id.toLong() * 601 + i * 37L)
        }
    }
    layout.training?.let { (tx, ty) ->
        pathL(scx, scy, scx + tx * cell, scy + ty * cell, pathW * 0.8f, v.id.toLong() * 619)
    }

    // Dirt plaza + paths to each door.
    val plazaR = 1.35f * cell
    drawCircle(DirtPathEdge, plazaR, Offset(scx, scy))
    drawCircle(DirtPath, plazaR * 0.78f, Offset(scx, scy))
    for ((i, b) in layout.buildings.withIndex()) {
        pathL(scx, scy, scx + b.dx * cell, scy + b.dy * cell, pathW,
            v.id.toLong() * 631 + i * 53L)
    }

    // Fields and gardens.
    for ((i, f) in layout.fields.withIndex()) {
        fieldPlot(scx + f.dx * cell, scy + f.dy * cell, cell, f.garden,
            v.id.toLong() * 641 + i * 59L)
    }

    // Training yard: packed dirt, target, practice dummies, weapon rack.
    layout.training?.let { (tx, ty) ->
        val gx = scx + tx * cell
        val gy = scy + ty * cell
        val yw = 2.2f * cell
        val yh = 1.5f * cell
        drawRect(Color(0xFFB8945A), Offset(gx - yw / 2, gy - yh / 2), Size(yw, yh))
        drawRect(Color(0xFFC9A86A), Offset(gx - yw / 2 + 3f, gy - yh / 2 + 3f),
            Size(yw - 6f, yh - 6f))
        // Archery target on a post.
        val tX = gx + yw * 0.32f
        drawRect(Color(0xFF5E4226), Offset(tX - 1.5f, gy - cell * 0.15f), Size(3f, cell * 0.5f))
        drawCircle(Color(0xFFF2E6CC), cell * 0.30f, Offset(tX, gy - cell * 0.42f))
        drawCircle(RoofRed, cell * 0.19f, Offset(tX, gy - cell * 0.42f))
        drawCircle(Color(0xFFFFD65A), cell * 0.09f, Offset(tX, gy - cell * 0.42f))
        // Two practice dummies.
        for (d in 0..1) {
            val dxp = gx - yw * 0.34f + d * cell * 0.85f
            drawRect(Color(0xFF5E4226), Offset(dxp - 1.5f, gy - cell * 0.55f),
                Size(3f, cell * 0.85f))
            drawRect(Color(0xFFD6BA4A), Offset(dxp - cell * 0.20f, gy - cell * 0.72f),
                Size(cell * 0.40f, cell * 0.34f))
            drawRect(Color(0xFF8A6238), Offset(dxp - cell * 0.34f, gy - cell * 0.48f),
                Size(cell * 0.68f, cell * 0.10f))
        }
    }

    // Buildings, painter-sorted by row (layout order).
    for (b in layout.buildings) {
        drawBuildingClose(b, scx + b.dx * cell, scy + b.dy * cell, cell, v, anim)
    }

    // Well at the plaza centre.
    val wellPx = max(1f, cell * 0.16f)
    sprite(
        WELL,
        mapOf('R' to roof, 'T' to Wood, 'S' to Color(0xFF9A98A0), 'W' to Color(0xFF4A90D9)),
        scx - 3.5f * wellPx, scy - 5 * wellPx, wellPx,
    )

    // Aggression banners ringing the plaza.
    if (v.aggression > 0.5) {
        val banners = 2 + (v.aggression * 4).toInt()
        for (s in 0 until banners) {
            val a = s.toFloat() / banners * (2 * PI).toFloat() + 0.4f
            bannerPole(
                scx + cos(a) * 1.75f * cell, scy + sin(a) * 1.75f * 0.88f * cell,
                cell, v.hue, v.generation, anim, s * 1.3f,
            )
        }
    }

    // Perimeter wall (wood palisade, stone when defense is very high)
    // with a south gate; towers sit on the wall ring.
    if (v.defense > 0.60 && v.territory > 45) {
        val stone = v.defense > 0.80
        val steps = ((2 * PI * layout.wallRadius) / 0.55f).toInt().coerceIn(36, 120)
        val gateHalf = 0.16f // radians of opening at due south
        for (s in 0 until steps) {
            val a = s.toFloat() / steps * (2 * PI).toFloat()
            var da = abs(a - (PI / 2).toFloat())
            if (da > PI) da = (2 * PI).toFloat() - da
            if (da < gateHalf) continue // gate opening
            val wx = scx + cos(a) * layout.wallRadius * cell
            val wy = scy + sin(a) * layout.wallRadius * 0.88f * cell
            val postW = max(2.5f, cell * (if (stone) 0.30f else 0.17f))
            val postH = cell * (if (stone) 0.52f else 0.62f)
            drawRect(
                if (stone) Color(0xFF8E8C94) else Color(0xFF7A5834),
                Offset(wx - postW / 2, wy - postH), Size(postW, postH),
            )
            drawRect(
                if (stone) Color(0xFFA8A6AE) else Color(0xFF5E4226),
                Offset(wx - postW / 2, wy - postH), Size(postW, max(1.5f, cell * 0.10f)),
            )
        }
        // Gate: two stone posts, timber beam, lineage banner, path out.
        val gy = scy + layout.wallRadius * 0.88f * cell
        val gateW = cell * 1.5f
        pathSegment(scx, gy, scx, gy + cell * 2.2f, pathW, v.id.toLong() * 643)
        for (side in intArrayOf(-1, 1)) {
            val gx = scx + side * gateW / 2
            drawRect(Color(0xFF7E7C86), Offset(gx - cell * 0.17f, gy - cell * 1.05f),
                Size(cell * 0.34f, cell * 1.05f))
            drawRect(Color(0xFFA8A6AE), Offset(gx - cell * 0.21f, gy - cell * 1.16f),
                Size(cell * 0.42f, cell * 0.14f))
        }
        drawRect(WoodDark, Offset(scx - gateW / 2 - cell * 0.2f, gy - cell * 1.32f),
            Size(gateW + cell * 0.4f, cell * 0.20f))
        bannerPole(scx, gy - cell * 0.1f, cell, v.hue, v.generation, anim, 0f)
    }
    for ((tx, ty) in layout.towers) {
        val gx = scx + tx * cell
        val gy = scy + ty * cell
        val tp = max(1f, cell * 0.19f)
        drawRect(Color(0, 0, 0, 46), Offset(gx - 5 * tp, gy - tp * 0.4f),
            Size(10 * tp, 1.6f * tp))
        sprite(
            TOWER,
            mapOf(
                'F' to roof, 'S' to Color(0xFFA8A6AE), 's' to Color(0xFF7E7C86),
                'W' to Color(0xFF3C3C50), 'D' to WoodDark, 'O' to Color(0xFF3A3A44),
            ),
            gx - 5 * tp, gy - 11 * tp, tp,
        )
    }

    drawAgents(v, layout, scx, scy, cell, anim, medium = false)
}

// --- Medium-zoom village: simplified buildings, identity kept -------------------

private fun DrawScope.drawVillageMedium(
    v: VillageInfo, layout: VillageLayout, scx: Float, scy: Float, cell: Float, anim: Long,
) {
    // Plaza + field patches.
    drawCircle(DirtPath, 1.2f * cell, Offset(scx, scy))
    for (f in layout.fields) {
        val fx = scx + f.dx * cell
        val fy = scy + f.dy * cell
        drawRect(Color(0xFF8A6A3C), Offset(fx - cell * 0.95f, fy - cell * 0.6f),
            Size(cell * 1.9f, cell * 1.2f))
        for (row in 0..2) {
            drawRect(
                if (f.garden) Color(0xFF4E9C46) else Color(0xFFD6BA4A),
                Offset(fx - cell * 0.85f, fy - cell * 0.42f + row * cell * 0.36f),
                Size(cell * 1.7f, max(1.5f, cell * 0.14f)),
            )
        }
    }
    layout.training?.let { (tx, ty) ->
        drawRect(Color(0xFFC9A86A),
            Offset(scx + tx * cell - cell, scy + ty * cell - cell * 0.65f),
            Size(cell * 2f, cell * 1.3f))
        drawCircle(RoofRed, cell * 0.22f, Offset(scx + tx * cell + cell * 0.6f, scy + ty * cell))
    }
    // Simplified buildings: wall block + stepped roof, kind-coded colours.
    for (b in layout.buildings) {
        val hx = scx + b.dx * cell
        val hy = scy + b.dy * cell
        val palette = buildingPalette(v, b.kind, b.variant)
        val bw = cell * 1.55f
        val bh = cell * 1.05f
        when (b.kind) {
            BuildingKind.SHRINE -> {
                drawRect(Wood, Offset(hx - cell * 0.22f, hy - cell * 1.5f),
                    Size(cell * 0.44f, cell * 1.5f))
                pennant(hx + cell * 0.22f, hy - cell * 1.5f, max(2f, cell * 0.16f),
                    v.hue, v.generation)
            }
            BuildingKind.MARKET -> {
                drawRect(palette.getValue('A'), Offset(hx - bw / 2, hy - bh),
                    Size(bw, cell * 0.34f))
                drawRect(Parchment, Offset(hx - bw / 2 + cell * 0.3f, hy - bh),
                    Size(cell * 0.3f, cell * 0.34f))
                drawRect(Parchment, Offset(hx + bw / 2 - cell * 0.6f, hy - bh),
                    Size(cell * 0.3f, cell * 0.34f))
                drawRect(Wood, Offset(hx - bw / 2 + cell * 0.12f, hy - bh + cell * 0.34f),
                    Size(bw - cell * 0.24f, bh - cell * 0.34f))
            }
            BuildingKind.TENT -> {
                drawRect(palette.getValue('C'), Offset(hx - bw / 2, hy - bh * 0.55f),
                    Size(bw, bh * 0.55f))
                drawRect(palette.getValue('C'), Offset(hx - bw * 0.32f, hy - bh),
                    Size(bw * 0.64f, bh * 0.5f))
                drawRect(WoodDark, Offset(hx - cell * 0.14f, hy - bh * 0.5f),
                    Size(cell * 0.28f, bh * 0.5f))
            }
            else -> {
                drawRect(palette.getValue('W'), Offset(hx - bw / 2, hy - bh * 0.58f),
                    Size(bw, bh * 0.58f))
                drawRect(palette.getValue('R'), Offset(hx - bw * 0.58f, hy - bh * 0.82f),
                    Size(bw * 1.16f, bh * 0.28f))
                drawRect(palette.getValue('R'), Offset(hx - bw * 0.34f, hy - bh),
                    Size(bw * 0.68f, bh * 0.24f))
                drawRect(WoodDark, Offset(hx - cell * 0.13f, hy - bh * 0.42f),
                    Size(cell * 0.26f, bh * 0.42f))
                if (b.kind == BuildingKind.GRANARY) {
                    drawRect(Color(0xFFA8A6AE), Offset(hx - bw * 0.72f, hy - bh * 1.15f),
                        Size(cell * 0.42f, bh * 1.15f))
                }
            }
        }
    }
    // Well dot, wall ring, towers with flags.
    drawRect(Color(0xFF4A90D9), Offset(scx - cell * 0.22f, scy - cell * 0.22f),
        Size(cell * 0.44f, cell * 0.44f))
    if (v.defense > 0.60 && v.territory > 45) {
        val steps = ((2 * PI * layout.wallRadius) / 0.8f).toInt().coerceIn(28, 90)
        for (s in 0 until steps) {
            val a = s.toFloat() / steps * (2 * PI).toFloat()
            var da = abs(a - (PI / 2).toFloat())
            if (da > PI) da = (2 * PI).toFloat() - da
            if (da < 0.16f) continue
            val wx = scx + cos(a) * layout.wallRadius * cell
            val wy = scy + sin(a) * layout.wallRadius * 0.88f * cell
            drawRect(
                if (v.defense > 0.80) Color(0xFF8E8C94) else Color(0xFF7A5834),
                Offset(wx - cell * 0.11f, wy - cell * 0.34f),
                Size(cell * 0.22f, cell * 0.34f),
            )
        }
    }
    for ((tx, ty) in layout.towers) {
        val gx = scx + tx * cell
        val gy = scy + ty * cell
        drawRect(Color(0xFFA8A6AE), Offset(gx - cell * 0.34f, gy - cell * 1.25f),
            Size(cell * 0.68f, cell * 1.25f))
        drawRect(Color(0xFF7E7C86), Offset(gx - cell * 0.42f, gy - cell * 1.42f),
            Size(cell * 0.84f, cell * 0.2f))
        pennant(gx, gy - cell * 1.85f, max(2f, cell * 0.17f), v.hue, v.generation)
        drawRect(Ink, Offset(gx - 1f, gy - cell * 1.85f), Size(2f, cell * 0.45f))
    }
    drawAgents(v, layout, scx, scy, cell, anim, medium = true)
}

// --- Villagers: role paths, not circles ------------------------------------------
// Farmers walk home<->field and hoe at the plot; soldiers patrol the wall
// ring marching with swords; builders go home<->workshop/market and hammer;
// woodcutters head to the treeline and chop; migrants (expansionist
// villages) walk the development path outward with a pack. Routes follow
// the L-shaped paths drawn under them.

private enum class Role { FARMER, SOLDIER, BUILDER, WOODCUTTER, MIGRANT, VILLAGER }

private fun DrawScope.drawAgents(
    v: VillageInfo, layout: VillageLayout, scx: Float, scy: Float,
    cell: Float, anim: Long, medium: Boolean,
) {
    val count = if (medium) {
        min(4, (v.population / 500).toInt().coerceIn(2, 4))
    } else {
        (v.population / 380).toInt().coerceIn(3, 10)
    }
    var soldiers = if (v.aggression > 0.42) {
        max(1, (count * v.aggression * 0.5).roundToInt())
    } else 0
    var farmers = max(if (v.fertility > 0.35) 1 else 0,
        (count * v.fertility * 0.55).roundToInt())
    var builders = if (layout.buildings.any {
            it.kind == BuildingKind.WORKSHOP || it.kind == BuildingKind.MARKET
        } || v.population > 700
    ) 1 else 0
    var woodcutters = 1
    var migrants = if (v.expansion > 0.65) 1 else 0
    val order = listOf(
        Role.FARMER, Role.SOLDIER, Role.VILLAGER, Role.BUILDER, Role.FARMER,
        Role.SOLDIER, Role.WOODCUTTER, Role.MIGRANT, Role.VILLAGER, Role.FARMER,
    )
    val roles = mutableListOf<Role>()
    var oi = 0
    while (roles.size < count) {
        val candidate = order[oi % order.size]
        oi++
        val take = when (candidate) {
            Role.SOLDIER -> if (soldiers > 0) { soldiers--; true } else false
            Role.FARMER -> if (farmers > 0) { farmers--; true } else false
            Role.BUILDER -> if (builders > 0) { builders--; true } else false
            Role.WOODCUTTER -> if (woodcutters > 0) { woodcutters--; true } else false
            Role.MIGRANT -> if (migrants > 0) { migrants--; true } else false
            Role.VILLAGER -> true
        }
        if (take) roles.add(candidate)
        if (oi > 60) roles.add(Role.VILLAGER) // quota safety net
    }

    val houses = layout.buildings.filter { it.kind == BuildingKind.HOUSE }
        .ifEmpty { layout.buildings }
    val shirt = hslColor(v.hue, 0.75f, 0.38f)
    val figPx = max(1f, cell * 0.14f)

    for ((ai, role) in roles.withIndex()) {
        val seed = (v.id.toLong() shl 16) or ai.toLong()
        val phase = prand(seed)
        val home = houses[ai % houses.size]
        val homeX = home.dx
        val homeY = home.dy + 0.85f // doorstep, in front of the house
        val color = when (role) {
            Role.SOLDIER -> Color(0xFFBE322D)
            Role.FARMER -> Color(0xFF608C3C)
            Role.BUILDER -> Color(0xFFB06A2E)
            Role.WOODCUTTER -> Color(0xFF3E7A6E)
            Role.MIGRANT -> Color(0xFFE68C28)
            Role.VILLAGER -> shirt
        }

        var ax: Float
        var ay: Float
        var working = false
        var facing = 1f
        var moving = true
        if (role == Role.SOLDIER) {
            // Wall patrol: march the perimeter ring, sword upright.
            val dir = if (ai % 2 == 0) 1f else -1f
            val a = phase * (2 * PI).toFloat() + anim * 0.0042f * dir
            val ring = max(1.9f, layout.wallRadius - 0.55f)
            ax = scx + cos(a) * ring * cell
            ay = scy + sin(a) * ring * 0.88f * cell
            facing = if (cos(a) * dir >= 0) 1f else -1f
        } else {
            val dest: Pair<Float, Float> = when (role) {
                Role.FARMER -> layout.fields.getOrNull(ai % max(1, layout.fields.size))
                    ?.let { it.dx to (it.dy + 0.75f) }
                    ?: (cos(phase * 6.28f) * 1.1f to sin(phase * 6.28f) * 1.1f)
                Role.BUILDER -> layout.buildings.firstOrNull {
                    it.kind == BuildingKind.WORKSHOP || it.kind == BuildingKind.MARKET
                }?.let { it.dx to (it.dy + 0.85f) }
                    ?: (0.9f to 0.9f)
                Role.WOODCUTTER -> {
                    val a = prand(seed xor 0x7EEE) * (2 * PI).toFloat()
                    (cos(a) * (layout.radius + 2.9f)) to
                        (sin(a) * (layout.radius + 2.9f) * 0.88f)
                }
                Role.MIGRANT -> {
                    val a = prand(seed xor 0xCA27) * (2 * PI).toFloat()
                    (cos(a) * (layout.radius + 3.6f)) to
                        (sin(a) * (layout.radius + 3.6f) * 0.88f)
                }
                else -> (cos(phase * 6.28f) * 1.15f) to (sin(phase * 6.28f) * 1.0f)
            }
            // Ping-pong with a work dwell at the destination.
            val rate = 0.0038f + prand(seed xor 0xBEEF) * 0.0035f
            val u = (anim * rate + phase * 2f) % 2f
            val outbound = u < 1f
            val local = if (outbound) u else 2f - u
            val posT = min(1f, local / 0.78f)
            val eased = posT * posT * (3f - 2f * posT)
            working = outbound && local > 0.78f && role != Role.VILLAGER
            moving = local <= 0.78f
            facing = (if (dest.first >= homeX) 1f else -1f) * (if (outbound) 1f else -1f)
            // L-route via the corner (dest.x, home.y), like the drawn paths.
            val cornerX = dest.first
            val cornerY = homeY
            val l1 = abs(cornerX - homeX)
            val l2 = abs(dest.second - cornerY)
            val travelled = eased * (l1 + l2)
            val (lx, ly) = if (travelled <= l1) {
                val t = if (l1 > 0.001f) travelled / l1 else 1f
                (homeX + (cornerX - homeX) * t) to homeY
            } else {
                val t = if (l2 > 0.001f) (travelled - l1) / l2 else 1f
                cornerX to (cornerY + (dest.second - cornerY) * t)
            }
            ax = scx + lx * cell
            ay = scy + ly * cell
        }

        if (medium) {
            // Readable dot-person: role-coloured body, skin head.
            drawRect(color, Offset(ax - cell * 0.16f, ay - cell * 0.42f),
                Size(cell * 0.32f, cell * 0.42f))
            drawRect(Color(0xFFF0C8A0), Offset(ax - cell * 0.13f, ay - cell * 0.68f),
                Size(cell * 0.26f, cell * 0.26f))
            continue
        }
        val bob = if (moving) abs(sin(anim * 0.32f + ai * 1.7f)) * figPx * 0.7f else 0f
        drawRect(Color(0, 0, 0, 40), Offset(ax - 2 * figPx, ay + 0.3f * figPx),
            Size(5 * figPx, 1.2f * figPx))
        val tool = when (role) {
            Role.SOLDIER -> Tool.SWORD
            Role.FARMER -> Tool.HOE
            Role.BUILDER -> Tool.HAMMER
            Role.WOODCUTTER -> Tool.AXE
            Role.MIGRANT -> Tool.PACK
            Role.VILLAGER -> Tool.NONE
        }
        val swing = when {
            working -> sin(anim * 0.30f + ai * 1.7f)
            role == Role.SOLDIER -> sin(anim * 0.16f + ai) * 0.35f
            moving -> sin(anim * 0.18f + ai) * 0.25f - 0.55f // tool carried low
            else -> -0.55f
        }
        figure(
            ax - 2 * figPx, ay - 7 * figPx - bob, figPx, color,
            poseB = moving && (anim / 6 + ai) % 2L == 0L,
            tool = tool, swing = swing, facing = facing,
        )
        // Woodcutter's target tree at the treeline while chopping.
        if (role == Role.WOODCUTTER && working) {
            val tp = max(1f, cell * 0.17f)
            sprite(
                TREE,
                mapOf('G' to Color(0xFF2E7D3A), 'g' to Color(0xFF1F5C2A), 'T' to Color(0xFF604024)),
                ax + facing * cell * 0.55f - 3 * tp, ay - 8 * tp, tp,
            )
        }
    }
}

// --- Events: battle, capture, colonize caravan, extinction -----------------------

private fun DrawScope.drawEvents(
    snap: Snapshot, cell: Float, cam: Offset, anim: Long, w: Int, h: Int, lod: Lod,
) {
    fun screenX(mx: Float) = cam.x + mx * cell
    fun screenY(my: Float) = cam.y + my * cell
    val tick = snap.stats.tick
    for (e in snap.events) {
        val age = (tick - e.tick).toFloat()
        if (age < 0 || age > 60) continue
        val fade = (1f - age / 60f).coerceIn(0f, 1f)
        // Pick the wrap copy nearest the screen centre.
        var ex = e.x.toFloat()
        var ey = e.y.toFloat()
        var fx = e.fromX.toFloat()
        var fy = e.fromY.toFloat()
        while (screenX(ex) < -size.width) { ex += w; fx += w }
        while (screenX(ex) > size.width * 2) { ex -= w; fx -= w }
        while (screenY(ey) < -size.height) { ey += h; fy += h }
        while (screenY(ey) > size.height * 2) { ey -= h; fy -= h }
        val sx = screenX(ex)
        val sy = screenY(ey)
        if (sx < -90 || sx > size.width + 90 || sy < -90 || sy > size.height + 90) continue

        if (lod == Lod.FAR) {
            // Whole-map event markers: battle star, settler dot, smoke.
            when (e.kind) {
                0, 1 -> {
                    val r = 9f + 3f * sin(anim * 0.5f)
                    val col = Color(1f, 0.45f, 0.12f, alpha = fade)
                    drawRect(col, Offset(sx - r, sy - 2.5f), Size(2 * r, 5f))
                    drawRect(col, Offset(sx - 2.5f, sy - r), Size(5f, 2 * r))
                    drawRect(Color(1f, 0.85f, 0.3f, alpha = fade),
                        Offset(sx - 3.5f, sy - 3.5f), Size(7f, 7f))
                }
                2 -> drawRect(Color(0.95f, 0.55f, 0.15f, alpha = fade),
                    Offset(sx - 5f, sy - 5f), Size(10f, 10f))
                3 -> drawRect(Color(0.4f, 0.4f, 0.43f, alpha = 0.8f * fade),
                    Offset(sx - 6f, sy - 14f), Size(12f, 12f))
            }
            continue
        }

        val figPx = max(1f, cell * 0.14f)
        when (e.kind) {
            0, 1 -> { // battle / capture: flash + crossed-sword duelists
                val flash = Color(1f, 0.55f + 0.35f * fade, 0.15f, alpha = fade)
                val r = cell * (0.5f + 0.3f * sin(anim * 0.6f))
                drawLine(flash, Offset(sx - r, sy), Offset(sx + r, sy), strokeWidth = 2.5f)
                drawLine(flash, Offset(sx, sy - r), Offset(sx, sy + r), strokeWidth = 2.5f)
                drawLine(flash, Offset(sx - r * 0.7f, sy - r * 0.7f),
                    Offset(sx + r * 0.7f, sy + r * 0.7f), strokeWidth = 2f)
                drawLine(flash, Offset(sx - r * 0.7f, sy + r * 0.7f),
                    Offset(sx + r * 0.7f, sy - r * 0.7f), strokeWidth = 2f)
                val lunge = sin(anim * 0.45f) * figPx * 1.6f
                figure(sx - 9 * figPx + lunge, sy - 4 * figPx, figPx, Color(0xFFBE322D),
                    poseB = anim % 12 < 6, tool = Tool.SWORD,
                    swing = sin(anim * 0.45f), facing = 1f)
                figure(sx + 5 * figPx - lunge, sy - 4 * figPx, figPx, Color(0xFF3C50BE),
                    poseB = anim % 12 >= 6, tool = Tool.SWORD,
                    swing = -sin(anim * 0.45f), facing = -1f)
                if (e.kind == 1) {
                    // Flames + smoke on the captured cell.
                    for (k in 0..2) {
                        val flicker = if ((anim / 3 + k) % 2L == 0L) {
                            Color(0xFFF06E1E)
                        } else {
                            Color(0xFFFFAA28)
                        }
                        drawRect(flicker,
                            Offset(sx - cell * 0.36f + k * cell * 0.28f,
                                sy - cell * (0.55f + 0.18f * sin(anim * 0.7f + k))),
                            Size(cell * 0.24f, cell * 0.5f))
                    }
                    drawRect(Color(0.45f, 0.45f, 0.48f, alpha = 0.7f * fade),
                        Offset(sx - cell * 0.25f, sy - cell * 1.3f - (anim % 20)),
                        Size(cell * 0.5f, cell * 0.5f))
                }
            }
            2 -> { // colonize: dotted migration route + pack settlers + cart
                val sfx = screenX(fx)
                val sfy = screenY(fy)
                for (s in 0..20 step 2) {
                    val t = s / 20f
                    drawRect(
                        Color(1f, 0.96f, 0.78f, alpha = 0.8f * fade),
                        Offset(sfx + (sx - sfx) * t, sfy + (sy - sfy) * t),
                        Size(3f, 3f),
                    )
                }
                val t = (age / 60f).coerceIn(0.1f, 0.95f)
                val px = sfx + (sx - sfx) * t
                val py = sfy + (sy - sfy) * t
                val facing = if (sx >= sfx) 1f else -1f
                // Cart behind the lead settler, pack figures trailing.
                val cartPx = max(1f, cell * 0.16f)
                sprite(
                    CART,
                    mapOf(
                        'C' to Color(0xFFE4D2A4), 'T' to Wood,
                        'O' to Color(0xFF4A3220),
                    ),
                    px - facing * 13 * cartPx - 6 * cartPx, py - 6 * cartPx, cartPx,
                )
                for (k in 0..2) {
                    figure(
                        px - facing * k * 7 * figPx - 2 * figPx, py - 7 * figPx, figPx,
                        Color(0xFFE68C28),
                        poseB = (anim / 6 + k) % 2L == 0L,
                        tool = Tool.PACK, facing = facing,
                    )
                }
            }
            3 -> { // extinction: rubble + smoke column
                drawRect(Color(0xFF6E6A72), Offset(sx - cell * 0.55f, sy - cell * 0.22f),
                    Size(cell * 1.1f, cell * 0.24f))
                drawRect(Color(0xFF8A6238), Offset(sx - cell * 0.3f, sy - cell * 0.42f),
                    Size(cell * 0.5f, cell * 0.2f))
                for (k in 0..3) {
                    drawRect(
                        Color(0.35f + k * 0.12f, 0.35f + k * 0.12f, 0.38f + k * 0.12f,
                            alpha = 0.75f * fade),
                        Offset(sx - cell * 0.4f + k * 2f, sy - cell * (0.8f + k * 0.7f)),
                        Size(cell * (0.8f - k * 0.12f), cell * 0.6f),
                    )
                }
            }
        }
    }
}
