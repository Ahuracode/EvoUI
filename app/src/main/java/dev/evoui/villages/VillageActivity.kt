package dev.evoui.villages

import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * «دهکده‌ها» — the Rust village world: a 256×256 toroidal map where
 * villages mutate, found daughter villages and battle for land.
 * Colour = lineage, so kin villages share a hue family.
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

private fun hslToArgb(hue: Float, saturation: Float, lightness: Float): Int {
    val c = (1f - kotlin.math.abs(2f * lightness - 1f)) * saturation
    val x = c * (1f - kotlin.math.abs((hue * 6f) % 2f - 1f))
    val m = lightness - c / 2f
    val (r, g, b) = when ((hue * 6f).toInt() % 6) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val ri = ((r + m) * 255).toInt().coerceIn(0, 255)
    val gi = ((g + m) * 255).toInt().coerceIn(0, 255)
    val bi = ((b + m) * 255).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
}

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

    var seed by remember { mutableStateOf(42L) }
    var running by remember { mutableStateOf(true) }
    var speed by remember { mutableIntStateOf(4) } // ticks per frame
    var frame by remember { mutableIntStateOf(0) }

    val world = remember(seed) { VillageWorld(seed = seed) }
    DisposableEffect(world) { onDispose { world.close() } }

    LaunchedEffect(running, speed, world) {
        while (running) {
            world.tick(speed)
            frame++
            delay(50)
        }
    }

    // Rebuild the map bitmap whenever the frame advances.
    val bitmap = remember(frame, world) {
        val grid = world.ownerGrid()
        val byId = world.villages().associateBy { it.id }
        val pixels = IntArray(world.width * world.height)
        for (i in grid.indices) {
            val owner = grid[i]
            pixels[i] = if (owner < 0) {
                0xFF101418.toInt() // empty land
            } else {
                val v = byId[owner]
                if (v == null) {
                    0xFF101418.toInt()
                } else {
                    // Kin share hue; individual villages vary in lightness.
                    val lightness = 0.38f + ((v.id * 37) % 30) / 100f
                    hslToArgb(v.hue, 0.65f, lightness)
                }
            }
        }
        Bitmap.createBitmap(pixels, world.width, world.height, Bitmap.Config.ARGB_8888)
    }
    val stats = remember(frame, world) { world.stats() }
    val top = remember(frame, world) {
        world.villages().sortedByDescending { it.territory }.take(8)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("دهکده‌ها", style = MaterialTheme.typography.headlineMedium)
        Text(
            "نقشهٔ ۲۵۶×۲۵۶ چنبره‌ای؛ رنگ هر سرزمین از دودمان دهکده می‌آید. " +
                "دهکده‌ها با جهش تغییر می‌کنند، دهکدهٔ تازه می‌سازند و برای زمین می‌جنگند.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(Color(0xFF101418)),
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "نقشهٔ دهکده‌ها",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds,
                filterQuality = FilterQuality.None,
            )
        }
        Text(
            "تیک ${stats.tick} · دهکدهٔ زنده ${stats.alive} · ساخته‌شده ${stats.founded} · " +
                "نبرد ${stats.battles} · زمین گرفته‌شده ${stats.captured} · " +
                "نابودشده ${stats.extinctions} · جمعیت ${"%,.0f".format(stats.population)}",
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { running = !running }) {
                Text(if (running) "توقف" else "ادامه")
            }
            OutlinedButton(onClick = { speed = if (speed >= 32) 1 else speed * 2 }) {
                Text("سرعت ×$speed")
            }
            OutlinedButton(onClick = { seed = System.nanoTime(); frame = 0 }) {
                Text("جهان تازه")
            }
        }
        Text("بزرگ‌ترین دهکده‌ها", style = MaterialTheme.typography.titleMedium)
        top.forEach { v ->
            Text(
                "${v.name} · نسل ${v.generation} · جمعیت ${"%,.0f".format(v.population)} · " +
                    "زمین ${v.territory} · جنگاوری ${"%.2f".format(v.aggression)} · " +
                    "باروری ${"%.2f".format(v.fertility)} · دفاع ${"%.2f".format(v.defense)} · " +
                    "جهش ${"%.2f".format(v.mutationRate)}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
