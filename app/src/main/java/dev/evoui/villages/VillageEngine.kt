package dev.evoui.villages

/**
 * Kotlin face of the Rust village simulation (`rust/evoui-core`, bridged by
 * `rust/evoui-jni`). Villages with mutated traits colonize a large toroidal
 * map and battle each other; see the crate docs for the rules.
 *
 * The native library is built by CI with cargo-ndk into
 * `app/src/main/jniLibs/<abi>/libevoui_jni.so`. If it is missing (for
 * example a local build without the Rust step), [available] is false and
 * the UI explains instead of crashing.
 */
object VillageEngine {

    val available: Boolean = try {
        System.loadLibrary("evoui_jni")
        true
    } catch (e: UnsatisfiedLinkError) {
        false
    }

    @JvmStatic
    external fun nativeCreate(seed: Long, width: Int, height: Int, initialVillages: Int): Long

    @JvmStatic
    external fun nativeDestroy(handle: Long)

    @JvmStatic
    external fun nativeTick(handle: Long, ticks: Int)

    /** Owner grid, row-major village ids, -1 for empty land. */
    @JvmStatic
    external fun nativeOwnerGrid(handle: Long): IntArray

    /** [tick, alive, founded, battles, captured, extinctions, population, claimed] */
    @JvmStatic
    external fun nativeStats(handle: Long): DoubleArray

    /** Flattened alive villages, 13 doubles each (see evoui-jni docs). */
    @JvmStatic
    external fun nativeVillages(handle: Long): DoubleArray

    @JvmStatic
    external fun nativeVillageNames(handle: Long): Array<String>

    /** Terrain kind per cell: 0 water, 1 grass, 2 forest, 3 mountain, 4 sand. */
    @JvmStatic
    external fun nativeTerrainGrid(handle: Long): IntArray

    /** Recent events, 8 doubles each: [kind, tick, x, y, fromX, fromY, village, other]. */
    @JvmStatic
    external fun nativeEvents(handle: Long, maxAge: Long): DoubleArray
}

data class VillageInfo(
    val id: Int,
    val lineage: Int,
    val generation: Int,
    val population: Double,
    val territory: Int,
    val hue: Float,
    val aggression: Double,
    val fertility: Double,
    val defense: Double,
    val expansion: Double,
    val mutationRate: Double,
    val name: String,
    val centerX: Double = 0.0,
    val centerY: Double = 0.0,
)

data class VillageStats(
    val tick: Long,
    val alive: Int,
    val founded: Long,
    val battles: Long,
    val captured: Long,
    val extinctions: Long,
    val population: Double,
    val claimed: Int,
)

/** One simulation world; close it when the screen goes away. */
class VillageWorld(
    val width: Int = 256,
    val height: Int = 256,
    seed: Long = System.nanoTime(),
    initialVillages: Int = 24,
) : AutoCloseable {

    private var handle: Long =
        if (VillageEngine.available) {
            VillageEngine.nativeCreate(seed, width, height, initialVillages)
        } else {
            0L
        }

    val isOpen: Boolean get() = handle != 0L

    fun tick(ticks: Int = 1) {
        if (isOpen) VillageEngine.nativeTick(handle, ticks)
    }

    fun ownerGrid(): IntArray =
        if (isOpen) VillageEngine.nativeOwnerGrid(handle) else IntArray(0)

    fun stats(): VillageStats {
        if (!isOpen) return VillageStats(0, 0, 0, 0, 0, 0, 0.0, 0)
        val s = VillageEngine.nativeStats(handle)
        return VillageStats(
            tick = s[0].toLong(),
            alive = s[1].toInt(),
            founded = s[2].toLong(),
            battles = s[3].toLong(),
            captured = s[4].toLong(),
            extinctions = s[5].toLong(),
            population = s[6],
            claimed = s[7].toInt(),
        )
    }

    fun villages(): List<VillageInfo> {
        if (!isOpen) return emptyList()
        val flat = VillageEngine.nativeVillages(handle)
        val names = VillageEngine.nativeVillageNames(handle)
        val stride = 13
        return (0 until flat.size / stride).map { i ->
            val o = i * stride
            VillageInfo(
                id = flat[o].toInt(),
                lineage = flat[o + 1].toInt(),
                generation = flat[o + 2].toInt(),
                population = flat[o + 3],
                territory = flat[o + 4].toInt(),
                hue = flat[o + 5].toFloat(),
                aggression = flat[o + 6],
                fertility = flat[o + 7],
                defense = flat[o + 8],
                expansion = flat[o + 9],
                mutationRate = flat[o + 10],
                name = names.getOrElse(i) { "" },
                centerX = flat[o + 11],
                centerY = flat[o + 12],
            )
        }
    }

    fun terrainGrid(): IntArray =
        if (isOpen) VillageEngine.nativeTerrainGrid(handle) else IntArray(0)

    fun events(maxAge: Long = 24): List<VillageEvent> {
        if (!isOpen) return emptyList()
        val flat = VillageEngine.nativeEvents(handle, maxAge)
        val stride = 8
        return (0 until flat.size / stride).map { i ->
            val o = i * stride
            VillageEvent(
                kind = flat[o].toInt(),
                tick = flat[o + 1].toLong(),
                x = flat[o + 2],
                y = flat[o + 3],
                fromX = flat[o + 4],
                fromY = flat[o + 5],
                village = flat[o + 6].toInt(),
                other = flat[o + 7].toInt(),
            )
        }
    }

    override fun close() {
        if (isOpen) {
            VillageEngine.nativeDestroy(handle)
            handle = 0L
        }
    }
}

/** Visible world event for the pixel-art scene. kind: 0 battle, 1 capture, 2 colonize, 3 extinction. */
data class VillageEvent(
    val kind: Int,
    val tick: Long,
    val x: Double,
    val y: Double,
    val fromX: Double,
    val fromY: Double,
    val village: Int,
    val other: Int,
)
