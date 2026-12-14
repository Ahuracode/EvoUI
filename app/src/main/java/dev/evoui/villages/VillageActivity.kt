package dev.evoui.villages

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * «دهکده‌ها» — the Rust village world as a living pixel-art scene:
 * terrain tiles (water/grass/forest/mountain), pixel houses with
 * lineage-coloured roofs, towers and palisades for defensive villages,
 * fields, and animated stick-figure villagers (آدمک پیکسلی) — farmers,
 * soldiers marching to battle flashes, settler caravans founding new
 * villages, smoke over captured and dying villages. Pinch to zoom,
 * drag to pan. Sprites are drawn from in-code pixel patterns, mirroring
 * `rust/evoui-core/src/render.rs`.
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

private fun hslColor(hue: Float, saturation: Float, lightness: Float, alpha: Float = 1f): Color {
    val c = (1f - abs(2f * lightness - 1f)) * saturation
    val x = c * (1f - abs((hue * 6f) % 2f - 1f))
    val m = lightness - c / 2f
    val (r, g, b) = when ((hue * 6f).toInt() % 6) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(r + m, g + m, b + m, alpha)
}

private fun hash2(x: Int, y: Int, salt: Long): Long {
    var h = x.toLong() * -7046029254386353131L xor (y.toLong() * -4417276706812531889L) xor salt
    h = h xor (h ushr 29)
    h *= -7046029254386353131L
    return h xor (h ushr 32)
}

private fun prand(seed: Long): Float =
    ((hash2(seed.toInt(), (seed shr 32).toInt(), 0x51AB) % 100000 + 100000) % 100000) / 100000f

// --- Pixel sprites (same patterns as rust/evoui-core/src/render.rs) --------

// Detailed sprites v2 (design reference: pixel village games — Stardew
// Valley tile clarity, Age of Empires proportions, RimWorld silhouettes).
// R = roof, r = roof shade, C = chimney, W = wall, w = wall shade,
// T = timber, D = door, Y = lit window, O = outline.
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

// Stone watchtower. F = lineage flag, S = stone, s = stone shade.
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

private fun DrawScope.sprite(
    pattern: List<String>,
    palette: Map<Char, Color>,
    x: Float,
    y: Float,
    px: Float,
) {
    pattern.forEachIndexed { row, line ->
        line.forEachIndexed { col, ch ->
            val color = palette[ch] ?: return@forEachIndexed
            // Crisp pixels: snapped origin, exact pixel size, no bleed.
            drawRect(
                color,
                Offset(round(x + col * px), round(y + row * px)),
                Size(max(1f, round(px)), max(1f, round(px))),
            )
        }
    }
}

private fun DrawScope.figure(x: Float, y: Float, px: Float, shirt: Color, poseB: Boolean, sword: Boolean) {
    sprite(
        if (poseB) FIGURE_B else FIGURE_A,
        mapOf('H' to Color(0xFFF0C8A0), 'h' to Color(0xFF4A3220), 'B' to shirt, 'b' to Color(0xFF5A3C23), 'L' to Color(0xFF2D2D46), 'S' to Color(0xFF1E1E2A)),
        x, y, px,
    )
    if (sword) {
        drawRect(Color(0xFFD2D7E1), Offset(x + 5 * px, y - 2 * px), Size(px, 4 * px))
        drawRect(Color(0xFF8C6432), Offset(x + 4 * px, y + 2 * px), Size(3 * px, px))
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
        Column(modifier = Modifier.padding(24.dp)) {
            Text("دهکده‌ها", style = MaterialTheme.typography.headlineMedium)
            Text(
                "کتابخانهٔ نیتیو Rust (libevoui_jni.so) در این بیلد نیست. " +
                    "بیلد CI آن را با cargo-ndk می‌سازد؛ برای بیلد محلی اسکریپت " +
                    "tools/build-rust-android.sh را اجرا کنید.",
                modifier = Modifier.padding(top = 12.dp),
            )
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
        snapshot.villages.sortedByDescending { it.territory }.take(8)
    }

    // Fixed layout, no scrolling page: header panel, scene (clipped to its
    // own box), control bar, stats panel, largest villages. Panels have
    // solid backgrounds and the canvas can never draw over them.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF3EFE4))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            color = Color(0xFFFFFCF2),
            shape = RoundedCornerShape(12.dp),
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text("دهکده‌ها", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "دنیای پیکسلی دهکده‌ها روی نقشهٔ ۲۵۶×۲۵۶؛ با دو انگشت زوم کن و با کشیدن جابه‌جا شو.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .border(2.dp, Color(0xFF8A7A5C), RoundedCornerShape(12.dp))
                .background(Color(0xFF346EBE)),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(world) {
                        detectTransformGestures { centroid, pan, gestureZoom, _ ->
                            val fit = size.width / world.width.toFloat()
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
        }
        Surface(
            color = Color(0xFFFFFCF2),
            shape = RoundedCornerShape(12.dp),
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    Button(onClick = { running = !running }) {
                        Text(if (running) "توقف" else "ادامه")
                    }
                    OutlinedButton(onClick = { speed = if (speed >= 32) 1 else speed * 2 }) {
                        Text("سرعت ×$speed")
                    }
                    OutlinedButton(onClick = { seed = System.nanoTime() }) {
                        Text("جهان تازه")
                    }
                    OutlinedButton(onClick = { zoom = 1f; offset = Offset.Zero }) {
                        Text("کل نقشه")
                    }
                }
                Text(
                    "تیک ${stats.tick} · دهکدهٔ زنده ${stats.alive} · ساخته‌شده ${stats.founded} · " +
                        "نبرد ${stats.battles} · زمین گرفته‌شده ${stats.captured} · " +
                        "نابودشده ${stats.extinctions} · جمعیت ${"%,.0f".format(stats.population)}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text("بزرگ‌ترین دهکده‌ها", style = MaterialTheme.typography.titleSmall)
                top.take(4).forEach { v ->
                    Text(
                        "${v.name} · نسل ${v.generation} · جمعیت ${"%,.0f".format(v.population)} · " +
                            "زمین ${v.territory} · جنگاوری ${"%.2f".format(v.aggression)} · " +
                            "باروری ${"%.2f".format(v.fertility)} · دفاع ${"%.2f".format(v.defense)} · " +
                            "جهش ${"%.2f".format(v.mutationRate)}",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                    )
                }
            }
        }
    }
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
    val byId = snap.villages.associateBy { it.id }
    // Cells near a village centre stay clear of trees/peaks so houses,
    // plaza and paths are never covered (pixel-village readability rule).
    val nearVillage = BooleanArray(w * h)
    for (v in snap.villages) {
        val r = (max(2.2f, sqrt(v.territory / PI.toFloat()) * 0.62f) + 1.6f).toInt()
        val cx = v.centerX.toInt(); val cy = v.centerY.toInt()
        for (dy in -r..r) for (dx in -r..r) {
            if (dx * dx + dy * dy <= r * r) {
                nearVillage[(((cy + dy) % h + h) % h) * w + ((cx + dx) % w + w) % w] = true
            }
        }
    }
    fun screenX(mx: Float) = cam.x + mx * cell
    fun screenY(my: Float) = cam.y + my * cell

    // --- terrain tiles (visible range only, toroidal wrap) ------------------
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
            val base = when (kind) {
                0 -> Color(0xFF346EBE) // water
                4 -> Color(0xFFE2CD96) // sand
                2 -> Color(0xFF40823E) // forest
                3 -> Color(0xFF807E84) // mountain
                else -> if (hash2(mx / 3, my / 3, 7) % 3L == 0L) Color(0xFF6FB457) else Color(0xFF7CBC5E) // grass patches
            }
            val sx = screenX(gx.toFloat())
            val sy = screenY(gy.toFloat())
            drawRect(base, Offset(round(sx), round(sy)), Size(max(1f, round(cell)), max(1f, round(cell))))
            val owner = snap.owner[i]
            if (owner >= 0) {
                byId[owner]?.let { v ->
                    drawRect(
                        hslColor(v.hue, 0.65f, 0.5f, alpha = 0.10f),
                        Offset(round(sx), round(sy)), Size(max(1f, round(cell)), max(1f, round(cell))),
                    )
                }
            }
            if (cell >= 5f) {
                val px = max(1f, cell / 6f)
                when (kind) {
                    0 -> if (hash % 5L == 0L) {
                        drawRect(Color(0xFF78B4EB), Offset(sx + px, sy + cell / 2), Size(cell - 2 * px, px))
                    }
                    2 -> if (hash % 3L != 0L && !nearVillage[i]) {
                        val tp = max(1f, cell * 0.17f)
                        sprite(TREE, mapOf('G' to Color(0xFF2E7D3A), 'g' to Color(0xFF1F5C2A), 'T' to Color(0xFF604024)),
                            sx + cell / 2 - 3 * tp, sy + cell - 8 * tp, tp)
                    }
                    3 -> if (!nearVillage[i]) {
                        val pp = max(1f, cell * 0.11f)
                        sprite(PEAK, mapOf('W' to Color(0xFFF5F8FC), 'M' to Color(0xFF7A7882), 'm' to Color(0xFF5C5A64)),
                            sx + cell / 2 - 6 * pp, sy + cell - 6 * pp, pp)
                    }
                    1 -> {
                        if (owner >= 0 && hash % 6L == 0L) {
                            // Field with crop rows.
                            for (row in 0..2) {
                                drawRect(Color(0xFFD6BA4A), Offset(sx, sy + px + row * 2 * px),
                                    Size(cell, px))
                            }
                        } else if (hash % 7L == 0L) {
                            drawRect(Color(0xFFFFF0A0),
                                Offset(sx + (hash % 5) * px, sy + ((hash shr 8) % 5) * px),
                                Size(px, px))
                        }
                    }
                }
                // Territory border.
                if (owner >= 0) {
                    val right = snap.owner[my * w + (mx + 1) % w]
                    val down = snap.owner[((my + 1) % h) * w + mx]
                    if (right != owner) {
                        drawRect(Color(0xFF3A3A3A), Offset(sx + cell - 1f, sy), Size(1f, cell))
                    }
                    if (down != owner) {
                        drawRect(Color(0xFF3A3A3A), Offset(sx, sy + cell - 1f), Size(cell, 1f))
                    }
                }
            }
        }
    }

    if (cell < 3.5f) return // whole-map view: terrain + tint is enough

    // --- villages: organized pixel-village layout ----------------------------
    // Design rules borrowed from pixel village / city-builder games
    // (Stardew Valley, Townscaper, Age of Empires, RimWorld): houses sit on
    // a spaced grid around a central plaza with a well, dirt paths connect
    // plaza to doors, fields ring the outside, walls form the perimeter,
    // villagers are door-height and walk the plaza/paths, nothing overlaps.
    val sorted = snap.villages.sortedBy { it.territory }
    for (wrapY in -1..1) for (wrapX in -1..1) {
        for (v in sorted) {
            val cx = v.centerX.toFloat() + wrapX * w
            val cy = v.centerY.toFloat() + wrapY * h
            val scx = screenX(cx)
            val scy = screenY(cy)
            val radius = max(2.6f, sqrt(v.territory / PI.toFloat()) * 0.62f)
            val margin = (radius + 5f) * cell
            if (scx < -margin || scx > size.width + margin ||
                scy < -margin || scy > size.height + margin
            ) continue

            val roof = hslColor(v.hue, 0.72f, 0.45f)
            val roofShade = hslColor(v.hue, 0.72f, 0.33f)
            val shirt = hslColor(v.hue, 0.75f, 0.38f)

            // House slots on a spaced grid around the plaza (no overlap:
            // 3.0-cell columns, 2.7-cell rows, house is 2.6×2.2 cells).
            val slots = mutableListOf<Pair<Float, Float>>()
            val gridR = (radius / 2.7f).toInt() + 1
            for (gy in -gridR..gridR) for (gx in -gridR..gridR) {
                if (gx == 0 && gy == 0) continue // plaza
                val dx = gx * 3.0f + (prand(v.id.toLong() * 131 + gx * 17 + gy * 41) - 0.5f) * 0.5f
                val dy = gy * 2.7f + (prand(v.id.toLong() * 197 + gx * 29 + gy * 13) - 0.5f) * 0.4f
                if (sqrt(dx * dx + dy * dy) <= radius + 1.2f) slots.add(dx to dy)
            }
            slots.sortBy { it.first * it.first + it.second * it.second }
            val houses = min((2 + (v.population / 260).toInt() + v.territory / 90).coerceIn(2, 26), slots.size)
            val placed = slots.take(houses).sortedBy { it.second }

            // Dirt plaza + paths to each door (drawn under everything).
            val plazaR = 1.35f * cell
            drawCircle(Color(0xFFC9A86A), plazaR, Offset(scx, scy))
            drawCircle(Color(0xFFB8945A), plazaR * 0.72f, Offset(scx, scy))
            for ((dx, dy) in placed) {
                val hx = scx + dx * cell
                val hy = scy + dy * cell
                val pw = max(2f, cell * 0.42f)
                // L-shaped path: horizontal from plaza, then vertical to door.
                drawRect(Color(0xFFC9A86A),
                    Offset(min(scx, hx) - pw / 2, scy - pw / 2),
                    Size(abs(hx - scx) + pw, pw))
                drawRect(Color(0xFFC9A86A),
                    Offset(hx - pw / 2, min(scy, hy) - pw / 2),
                    Size(pw, abs(hy - scy) + pw))
            }

            // Fields outside the house ring.
            val fieldCount = (v.territory / 70).coerceIn(0, 6)
            for (fi in 0 until fieldCount) {
                val a = prand(v.id.toLong() * 733 + fi * 37) * (2 * PI).toFloat()
                val fr = radius + 1.8f
                val fx = scx + cos(a) * fr * cell
                val fy = scy + sin(a) * fr * 0.85f * cell
                val fw = 2.0f * cell; val fh = 1.3f * cell
                drawRect(Color(0xFF8A6A3C), Offset(fx - fw / 2, fy - fh / 2), Size(fw, fh))
                for (row in 0..3) {
                    drawRect(Color(0xFFD6BA4A),
                        Offset(fx - fw / 2 + 2f, fy - fh / 2 + (row + 0.5f) * fh / 4),
                        Size(fw - 4f, max(1.5f, cell * 0.12f)))
                }
            }

            // Houses with soft shadow, painter-sorted by row.
            val housePx = max(1f, cell * 0.20f)
            for ((dx, dy) in placed) {
                val hx = scx + dx * cell
                val hy = scy + dy * cell
                drawRect(Color(0, 0, 0, 46),
                    Offset(hx - 6 * housePx, hy + 0.4f * housePx),
                    Size(13 * housePx, 1.6f * housePx))
                sprite(
                    HOUSE,
                    mapOf(
                        'R' to roof, 'r' to roofShade, 'C' to Color(0xFF9A8F86),
                        'O' to Color(0xFF3A2E22), 'W' to Color(0xFFF2E6CC),
                        'w' to Color(0xFFDCC9A4), 'T' to Color(0xFF8A6238),
                        'D' to Color(0xFF6E4828), 'Y' to Color(0xFFFFD65A),
                    ),
                    hx - 6.5f * housePx, hy - 10 * housePx, housePx,
                )
            }

            // Well at the plaza centre (tower replaces it for fortresses).
            val wellPx = max(1f, cell * 0.16f)
            sprite(
                WELL,
                mapOf('R' to roof, 'T' to Color(0xFF8A6238),
                    'S' to Color(0xFF9A98A0), 'W' to Color(0xFF4A90D9)),
                scx - 3.5f * wellPx, scy - 5 * wellPx, wellPx,
            )
            if (v.defense > 0.62 && v.population > 500) {
                val tp = max(1f, cell * 0.19f)
                val tx = scx + (radius * 0.55f) * cell
                val ty = scy - (radius * 0.55f) * cell
                drawRect(Color(0, 0, 0, 46), Offset(tx - 5 * tp, ty + 0.4f * tp),
                    Size(10 * tp, 1.6f * tp))
                sprite(
                    TOWER,
                    mapOf('F' to roof, 'S' to Color(0xFFA8A6AE), 's' to Color(0xFF7E7C86),
                        'W' to Color(0xFF3C3C50), 'D' to Color(0xFF5A3C23),
                        'O' to Color(0xFF3A3A44)),
                    tx - 5 * tp, ty - 11 * tp, tp,
                )
            }
            if (v.defense > 0.78 && v.territory > 60) {
                val steps = 48
                for (s in 0 until steps) {
                    val a = s.toFloat() / steps * (2 * PI).toFloat()
                    val wx = scx + cos(a) * (radius + 1.1f) * cell
                    val wy = scy + sin(a) * (radius + 1.1f) * 0.88f * cell
                    drawRect(Color(0xFF7A5834), Offset(wx, wy - cell * 0.42f),
                        Size(max(2f, cell * 0.16f), cell * 0.6f))
                    drawRect(Color(0xFF5E4226), Offset(wx, wy - cell * 0.42f),
                        Size(max(2f, cell * 0.16f), max(1.5f, cell * 0.1f)))
                }
            }
            // آدمک‌ها — door-height villagers walking plaza and paths.
            val agents = (v.population / 420).toInt().coerceIn(2, 8)
            val figPx = max(1f, cell * 0.14f)
            for (ai in 0 until agents) {
                val seed = (v.id.toLong() shl 16) or ai.toLong()
                val phase = prand(seed) * (2 * PI).toFloat()
                val speed = 0.006f + prand(seed xor 0xBEEF) * 0.010f
                val orbit = 1.0f + prand(seed xor 0xF00D) * max(0.6f, radius - 0.8f)
                val a = phase + anim * speed
                val ax = scx + cos(a) * orbit * cell
                val ay = scy + sin(a) * orbit * 0.82f * cell
                val soldier = ai == 0 && v.aggression > 0.55
                val farmer = ai % 3 == 1
                val col = when {
                    soldier -> Color(0xFFBE322D)
                    farmer -> Color(0xFF608C3C)
                    else -> shirt
                }
                drawRect(Color(0, 0, 0, 40),
                    Offset(ax - 2 * figPx, ay + 0.3f * figPx),
                    Size(5 * figPx, 1.2f * figPx))
                figure(ax - 2 * figPx, ay - 7 * figPx, figPx, col,
                    poseB = (anim / 6 + ai) % 2L == 0L, sword = soldier)
            }
        }
    }

    // --- events: battle flashes, settlers, smoke -----------------------------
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
        if (sx < -80 || sx > size.width + 80 || sy < -80 || sy > size.height + 80) continue
        val figPx = max(1f, cell * 0.14f)
        when (e.kind) {
            0, 1 -> { // battle / capture
                val flash = Color(1f, 0.55f + 0.35f * fade, 0.15f, alpha = fade)
                val r = cell * (0.5f + 0.3f * sin(anim * 0.6f))
                drawLine(flash, Offset(sx - r, sy), Offset(sx + r, sy), strokeWidth = 2.5f)
                drawLine(flash, Offset(sx, sy - r), Offset(sx, sy + r), strokeWidth = 2.5f)
                drawLine(flash, Offset(sx - r * 0.7f, sy - r * 0.7f),
                    Offset(sx + r * 0.7f, sy + r * 0.7f), strokeWidth = 2f)
                drawLine(flash, Offset(sx - r * 0.7f, sy + r * 0.7f),
                    Offset(sx + r * 0.7f, sy - r * 0.7f), strokeWidth = 2f)
                figure(sx - 9 * figPx, sy - 4 * figPx, figPx, Color(0xFFBE322D),
                    poseB = anim % 12 < 6, sword = true)
                figure(sx + 5 * figPx, sy - 4 * figPx, figPx, Color(0xFF3C50BE),
                    poseB = anim % 12 >= 6, sword = true)
                if (e.kind == 1) {
                    // Fire + smoke on the captured cell.
                    val flicker = if (anim % 6 < 3) Color(0xFFF06E1E) else Color(0xFFFFAA28)
                    drawRect(flicker, Offset(sx - cell * 0.3f, sy - cell * 0.7f),
                        Size(cell * 0.6f, cell * 0.5f))
                    drawRect(Color(0.45f, 0.45f, 0.48f, alpha = 0.7f * fade),
                        Offset(sx - cell * 0.25f, sy - cell * 1.3f - (anim % 20)),
                        Size(cell * 0.5f, cell * 0.5f))
                }
            }
            2 -> { // colonize: dotted path + settler caravan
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
                for (k in 0..2) {
                    figure(px - k * 7 * figPx, py - 7 * figPx, figPx, Color(0xFFE68C28),
                        poseB = (anim / 6 + k) % 2L == 0L, sword = false)
                }
            }
            3 -> { // extinction: smoke column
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
