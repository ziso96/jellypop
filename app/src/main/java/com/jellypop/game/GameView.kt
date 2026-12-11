package com.jellypop.game

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Jelly Pop: jellies drop into a jar. Tap two or more touching jellies of the same
 * colour to pop the whole group. A rainbow star pops everything around it.
 * PLAY ends when the jar stays over-full; ZEN never ends.
 */
@SuppressLint("ViewConstructor")
class GameView(
    context: Context,
    private val sounds: Sounds,
    private val prefs: SharedPreferences,
    private val ads: Ads
) : View(context) {

    private enum class State { MENU, PLAY, PAUSE, OVER, SKINS, SETTINGS }
    private class Bolt(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val color: Int = 0xFF7DF9FF.toInt()) { var t = 0f }
    private enum class Face {
        CLASSIC, CAT, MONSTER, SLEEPY, PANDA,
        BUNNY, BEAR, FROG, PIG, CHICK, PENGUIN, OWL, ALIEN, ROBOT, NINJA, VAMPIRE, COOL, KING, STAR, NEON
    }
    private class Skin(val nameRes: Int, val cost: Int, val face: Face, val colors: IntArray, val ads: Int = 0)

    /** star = rainbow bomb (pops an area), zap = electric jelly (chain lightning). */
    private class Blob(var x: Float, var y: Float, val r: Float, val color: Int, val star: Boolean, val zap: Boolean = false) {
        val special get() = star || zap
        var px = x
        var py = y
        var wob = 0f
        var wobV = 0f
        var age = 0f
        var lastV = 0f
        var ouch = 0f
        var blink = Random.nextFloat() * 4f + 1f
        var landed = false
        var mark = 0
        /** Hit by lightning, waiting for its turn in the chain (not tappable any more). */
        var zapped = false
    }
    /** One link of a lightning chain: pops [b] after [delay] seconds, bolt drawn from (fx, fy). */
    private class PendingZap(val b: Blob, var delay: Float, val fx: Float, val fy: Float, val step: Int, val mega: Boolean = false)

    private class Particle(var x: Float, var y: Float, var vx: Float, var vy: Float,
                           val size: Float, val color: Int, val life: Float) { var t = 0f }

    private class Ring(val x: Float, val y: Float, val maxR: Float, val color: Int,
                       val life: Float, val width: Float) { var t = 0f }

    private class FText(val text: String, val x: Float, var y: Float, val color: Int,
                        val size: Float, val life: Float) { var t = 0f }

    private class Btn(var label: String, val color: Int) {
        var cx = 0f; var cy = 0f; var w = 0f; var h = 0f
        fun hit(x: Float, y: Float) = abs(x - cx) <= w / 2 && abs(y - cy) <= h / 2
    }

    // ---------- constants ----------
    private val dp = resources.displayMetrics.density
    private val step = 1f / 120f
    private val palette = intArrayOf(
        0xFFFF5C8A.toInt(), // strawberry
        0xFFFFD23F.toInt(), // lemon
        0xFF3EE0A8.toInt(), // mint
        0xFF4DA3FF.toInt(), // blueberry
        0xFFB57BFF.toInt(), // grape
        0xFFFF9A3C.toInt()  // orange
    )
    private val ink = 0xFF2B1B4A.toInt()
    private val pastel = intArrayOf(
        0xFFFFA8C5.toInt(), 0xFFFFE59A.toInt(), 0xFFA8EFD0.toInt(),
        0xFFA9CCFF.toInt(), 0xFFD6BDFF.toInt(), 0xFFFFC79A.toInt()
    )
    private val neon = intArrayOf(
        0xFFFF2E88.toInt(), 0xFFFFF200.toInt(), 0xFF00F59B.toInt(),
        0xFF00C8FF.toInt(), 0xFFC04BFF.toInt(), 0xFFFF7A00.toInt()
    )
    private val deep = intArrayOf(
        0xFFE0245E.toInt(), 0xFFFFC233.toInt(), 0xFF22C58B.toInt(),
        0xFF2D7FF9.toInt(), 0xFF8E4DFF.toInt(), 0xFFFF7A29.toInt()
    )
    /**
     * 20 skins on 4 pages of 5. Page 1 unlocks by total jellies popped (cost);
     * pages 2-4 unlock by watching rewarded ads (ads = how many for that skin): 1, 3, 5.
     */
    private val skins = listOf(
        Skin(R.string.skin_classic, 0, Face.CLASSIC, palette),
        Skin(R.string.skin_cat, 100, Face.CAT, palette),
        Skin(R.string.skin_monster, 300, Face.MONSTER, palette),
        Skin(R.string.skin_marshmallow, 600, Face.SLEEPY, pastel),
        Skin(R.string.skin_panda, 1000, Face.PANDA, palette),

        Skin(R.string.skin_bunny, 0, Face.BUNNY, pastel, ads = 1),
        Skin(R.string.skin_bear, 0, Face.BEAR, palette, ads = 1),
        Skin(R.string.skin_frog, 0, Face.FROG, palette, ads = 1),
        Skin(R.string.skin_pig, 0, Face.PIG, pastel, ads = 1),
        Skin(R.string.skin_chick, 0, Face.CHICK, palette, ads = 1),

        Skin(R.string.skin_penguin, 0, Face.PENGUIN, palette, ads = 3),
        Skin(R.string.skin_owl, 0, Face.OWL, deep, ads = 3),
        Skin(R.string.skin_alien, 0, Face.ALIEN, neon, ads = 3),
        Skin(R.string.skin_robot, 0, Face.ROBOT, palette, ads = 3),
        Skin(R.string.skin_ninja, 0, Face.NINJA, deep, ads = 3),

        Skin(R.string.skin_vampire, 0, Face.VAMPIRE, deep, ads = 5),
        Skin(R.string.skin_cool, 0, Face.COOL, palette, ads = 5),
        Skin(R.string.skin_king, 0, Face.KING, deep, ads = 5),
        Skin(R.string.skin_star, 0, Face.STAR, pastel, ads = 5),
        Skin(R.string.skin_neon, 0, Face.NEON, neon, ads = 5)
    )
    private var skinPage = 0
    private fun adsWatched(i: Int) = prefs.getInt("skin_ads_$i", 0)
    private fun isUnlocked(i: Int): Boolean {
        val s = skins[i]
        return if (s.ads > 0) adsWatched(i) >= s.ads else totalPopped >= s.cost
    }
    private var skin = prefs.getInt("skin", 0).coerceIn(0, skins.size - 1)
    private var totalPopped = prefs.getInt("total_popped", 0)

    // ---------- player settings (PLAY and ZEN; Daily stays the same for everyone) ----------
    /** Drop settings are kept per mode: 0 = PLAY, 1 = ZEN. These vars hold the loaded mode's values. */
    private var setMode = 0
    private var setCount = 1      // jellies per drop
    private var setIntervalT = 10 // tenths of a second
    private var setSpeedQ = 4     // quarters: 4 = 1x
    private val tabRects = List(2) { RectF() }
    private val linkPrivacy = RectF()
    private val linkAdPrivacy = RectF()
    private val menuPrivacy = RectF()
    private var settingsFrom = State.MENU
    private val stepFlash = FloatArray(3)

    // ---------- tutorial hand ----------
    private var hintOn = false
    private var hintTarget: Blob? = null
    private var hintRetarget = 0f
    private var idleT = 0f
    private val bolts = ArrayList<Bolt>()
    private val pendingZaps = ArrayList<PendingZap>()
    private var screenFlash = 0f
    private var flashColor = 0xFF9FF8FF.toInt()
    private var thudCooldown = 0f
    private var zapGiven = false
    /** How far apart (in radii) two same-colour jellies may be and still count as stuck together. */
    private val stickTol = 0.32f
    private val handPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val handBounds = android.graphics.Rect()
    /** Strings come from here, so the language can change without restarting the activity. */
    private var res: Resources = context.resources
    private var words: Array<String> = res.getStringArray(R.array.praise)
    /** Localised text from res/values(-az, -ru)/strings.xml; Android picks the phone's language. */
    /** Switches the in-game language on the fly: no restart, so music and the jar keep going. */
    private fun applyLanguage(lang: String) {
        val cfg = Configuration(context.resources.configuration)
        val loc = if (lang.isEmpty()) Resources.getSystem().configuration.locales[0] else Locale.forLanguageTag(lang)
        cfg.setLocale(loc)
        res = context.createConfigurationContext(cfg).resources
        words = res.getStringArray(R.array.praise)
        btnPlay.label = tr(R.string.play); btnZen.label = tr(R.string.zen_mode)
        btnResume.label = tr(R.string.resume); btnMenu.label = tr(R.string.menu)
        btnRetry.label = tr(R.string.retry); btnSkins.label = tr(R.string.skins)
        btnSettings.label = tr(R.string.settings); btnPauseSettings.label = tr(R.string.settings)
        btnReset.label = tr(R.string.reset); btnBack.label = tr(R.string.back)
    }

    private fun tr(id: Int, vararg args: Any): String = res.getString(id, *args)

    // ---------- state ----------
    private var state = State.MENU
    private var zen = false
    private var daily = false
    private var timeUp = false
    private var timeLeft = 0f
    private var todayBest = 0
    /** Drives every gameplay choice (colour, position, stars). Seeded by the UTC date in Daily. */
    private var rng: Random = Random(System.nanoTime())
    private val dailyLength = 60f
    private val dailyLaunchDay = 20788L // 2026-12-01 = Daily #1
    private var W = 0f
    private var H = 0f
    private var safeTop = 0f
    private var jl = 0f
    private var jr = 0f
    private var jt = 0f
    private var jb = 0f
    private var baseR = 0f
    private var dangerY = 0f

    private val blobs = ArrayList<Blob>()
    private val particles = ArrayList<Particle>()
    private val rings = ArrayList<Ring>()
    private val texts = ArrayList<FText>()

    private var time = 0f
    private var acc = 0f
    private var lastNanos = 0L
    private var realDt = 0f
    private var running = true
    private var elapsed = 0f
    private var spawnT = 0f
    private var dangerT = 0f
    private var shake = 0f
    private var score = 0
    private var shownScore = 0f
    private var popped = 0
    private var combo = 1
    private var lastPop = -10f
    private var overT = 0f
    private var newBest = false
    private var best = prefs.getInt("best", 0)

    // ---------- buttons ----------
    private val btnPlay = Btn(tr(R.string.play), palette[0])
    private val btnZen = Btn(tr(R.string.zen_mode), palette[2])
    private val btnDaily = Btn("", palette[5])
    private val btnSound = Btn("", 0x33FFFFFF)
    private val btnResume = Btn(tr(R.string.resume), palette[2])
    private val btnMenu = Btn(tr(R.string.menu), palette[4])
    private val btnRetry = Btn(tr(R.string.retry), palette[0])
    private val btnSkins = Btn(tr(R.string.skins), palette[4])
    private val btnSettings = Btn(tr(R.string.settings), palette[3])
    private val btnPauseSettings = Btn(tr(R.string.settings), palette[3])
    private val btnReset = Btn(tr(R.string.reset), palette[0])
    private val stepRows = List(3) { RectF() }
    private val btnLang = Btn("", 0x33FFFFFF)
    private val btnMusic = Btn("", 0x33FFFFFF)
    private val btnVibe = Btn("", 0x33FFFFFF)
    private val btnBack = Btn(tr(R.string.back), palette[4])
    private val btnPrev = Btn("‹", 0x33FFFFFF)
    private val btnNext = Btn("›", 0x33FFFFFF)
    private var toastText = ""
    private var toastT = 0f
    private var swipeX = 0f
    private var swipeY = 0f
    private var pressed: Btn? = null
    private val cards = List(5) { RectF() }
    private var previews: List<Blob> = emptyList()

    // ---------- paints ----------
    private val font = Typeface.create("sans-serif-black", Typeface.NORMAL)
    private val allBodyPaints = skins.map { s ->
        s.colors.map { c ->
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(-0.3f, -0.4f, 1.45f,
                    intArrayOf(mix(c, Color.WHITE, 0.45f), c, mix(c, Color.BLACK, 0.28f)),
                    floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            }
        }
    }
    private val allBridgePaints = skins.map { s ->
        s.colors.map { c ->
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c; strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
        }
    }
    private val whiteStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        color = Color.WHITE; strokeWidth = 0.085f
    }
    private val whisker = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = 0x992B1B4A.toInt(); strokeWidth = 0.035f
    }
    private fun tri(vararg p: Float) = Path().apply { moveTo(p[0], p[1]); lineTo(p[2], p[3]); lineTo(p[4], p[5]); close() }
    private val earL = tri(-0.92f, -0.2f, -0.72f, -1.12f, -0.2f, -0.86f)
    private val earR = tri(0.92f, -0.2f, 0.72f, -1.12f, 0.2f, -0.86f)
    private val earInL = tri(-0.78f, -0.45f, -0.68f, -0.95f, -0.38f, -0.8f)
    private val earInR = tri(0.78f, -0.45f, 0.68f, -0.95f, 0.38f, -0.8f)
    private val hornL = tri(-0.55f, -0.72f, -0.42f, -1.22f, -0.22f, -0.9f)
    private val hornR = tri(0.55f, -0.72f, 0.42f, -1.22f, 0.22f, -0.9f)
    private val fangL = tri(-0.22f, 0.406f, -0.09f, 0.443f, -0.16f, 0.56f)
    private val fangR = tri(0.22f, 0.406f, 0.09f, 0.443f, 0.16f, 0.56f)
    private val catNose = tri(-0.07f, 0.1f, 0.07f, 0.1f, 0f, 0.18f)
    private val catMouth = Path().apply { moveTo(-0.16f, 0.2f); quadTo(-0.08f, 0.3f, 0f, 0.2f); quadTo(0.08f, 0.3f, 0.16f, 0.2f) }
    private val grin = Path().apply { moveTo(-0.38f, 0.32f); quadTo(0f, 0.58f, 0.38f, 0.32f) }
    private val sleepL = Path().apply { moveTo(-0.42f, -0.04f); quadTo(-0.3f, 0.08f, -0.18f, -0.04f) }
    private val sleepR = Path().apply { moveTo(0.18f, -0.04f); quadTo(0.3f, 0.08f, 0.42f, -0.04f) }
    private val pandaMouth = Path().apply { moveTo(-0.1f, 0.31f); quadTo(0f, 0.39f, 0.1f, 0.31f) }
    // shapes for the ad-unlocked skins
    private val pigEarL = tri(-0.85f, -0.45f, -0.78f, -1.02f, -0.36f, -0.8f)
    private val pigEarR = tri(0.85f, -0.45f, 0.78f, -1.02f, 0.36f, -0.8f)
    private val owlTuftL = tri(-0.82f, -0.42f, -0.72f, -1.18f, -0.3f, -0.84f)
    private val owlTuftR = tri(0.82f, -0.42f, 0.72f, -1.18f, 0.3f, -0.84f)
    private val frogMouth = Path().apply { moveTo(-0.46f, 0.12f); quadTo(0f, 0.5f, 0.46f, 0.12f) }
    private val beakPath = tri(-0.13f, 0.1f, 0.13f, 0.1f, 0f, 0.3f)
    private val beakOpen = Path().apply {
        moveTo(-0.13f, 0.06f); lineTo(0.13f, 0.06f); lineTo(0f, 0.18f); close()
        moveTo(-0.11f, 0.22f); lineTo(0.11f, 0.22f); lineTo(0f, 0.34f); close()
    }
    private val owlBeak = tri(-0.08f, 0.14f, 0.08f, 0.14f, 0f, 0.32f)
    private val unitCircle = Path().apply { addCircle(0f, 0f, 1f, Path.Direction.CW) }
    private val ninjaTail = Path().apply {
        moveTo(0.92f, -0.22f); lineTo(1.32f, -0.42f); lineTo(1.24f, -0.18f); lineTo(1.36f, 0.02f); lineTo(0.94f, -0.02f); close()
    }
    private val vampHair = Path().apply {
        moveTo(-1.1f, -1.1f); lineTo(1.1f, -1.1f); lineTo(1.1f, -0.42f); quadTo(0.6f, -0.72f, 0.32f, -0.6f)
        lineTo(0f, -0.36f); lineTo(-0.32f, -0.6f); quadTo(-0.6f, -0.72f, -1.1f, -0.42f); close()
    }
    private val smirk = Path().apply { moveTo(-0.16f, 0.28f); quadTo(0.06f, 0.38f, 0.24f, 0.22f) }
    private val crown = Path().apply {
        moveTo(-0.42f, -0.66f); lineTo(-0.48f, -1.12f); lineTo(-0.22f, -0.9f); lineTo(0f, -1.2f)
        lineTo(0.22f, -0.9f); lineTo(0.48f, -1.12f); lineTo(0.42f, -0.66f); close()
    }
    private val starEye = Path().apply {
        for (i in 0 until 10) {
            val a = -Math.PI / 2 + i * Math.PI / 5
            val rr = if (i % 2 == 0) 0.2f else 0.09f
            val x = (cos(a) * rr).toFloat(); val y = (sin(a) * rr).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = SweepGradient(0f, 0f, palette + palette[0], null)
    }
    private val starRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(0f, 0f, 1f, intArrayOf(0x00000000, 0x00000000, 0x55000000),
            floatArrayOf(0f, 0.7f, 1f), Shader.TileMode.CLAMP)
    }
    private val hiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB3FFFFFF.toInt() }
    private val zapPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(-0.3f, -0.4f, 1.45f,
            intArrayOf(0xFFB8FBFF.toInt(), 0xFF22B5FF.toInt(), 0xFF0B4FB3.toInt()),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
    }
    private val sparkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = 0xFFFFF7B0.toInt(); strokeWidth = 0.07f
    }
    private val boltFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFE45C.toInt() }
    private val boltEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; color = 0xFF2B1B4A.toInt(); strokeWidth = 0.07f
    }
    private val boltPath = Path().apply {
        moveTo(0.14f, -0.66f); lineTo(-0.3f, 0.06f); lineTo(-0.03f, 0.06f)
        lineTo(-0.16f, 0.66f); lineTo(0.32f, -0.1f); lineTo(0.05f, -0.1f); close()
    }
    private val glowStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val handStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; color = 0xFF2B1B4A.toInt(); strokeWidth = 0.14f
    }
    private val boltLine = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val faceStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        color = ink; strokeWidth = 0.085f
    }
    private val faceFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink }
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val cheek = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55FF3D7F }
    private val textFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = font; textAlign = Paint.Align.CENTER }
    private val textStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = font; textAlign = Paint.Align.CENTER; style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND; color = ink
    }
    private val bgPaint = Paint()
    private val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val starPath = Path()
    private val smile = Path().apply { moveTo(-0.14f, 0.2f); quadTo(0f, 0.34f, 0.14f, 0.2f) }
    private val squintL = Path().apply { moveTo(-0.42f, -0.12f); lineTo(-0.22f, -0.03f); lineTo(-0.42f, 0.06f) }
    private val squintR = Path().apply { moveTo(0.42f, -0.12f); lineTo(0.22f, -0.03f); lineTo(0.42f, 0.06f) }
    private val jarPath = Path()
    private val rect = RectF()
    private val bokeh = List(14) { floatArrayOf(Random.nextFloat(), Random.nextFloat(), 0.04f + Random.nextFloat() * 0.12f, Random.nextFloat() * 6f) }

    init {
        // 5-point star, radius 0.55
        for (i in 0 until 10) {
            val a = -Math.PI / 2 + i * Math.PI / 5
            val rr = if (i % 2 == 0) 0.58f else 0.25f
            val x = (cos(a) * rr).toFloat(); val y = (sin(a) * rr).toFloat()
            if (i == 0) starPath.moveTo(x, y) else starPath.lineTo(x, y)
        }
        starPath.close()
        sounds.enabled = prefs.getBoolean("sound", true)
        sounds.music.enabled = prefs.getBoolean("music", true)
        loadSettings(0)
        isHapticFeedbackEnabled = true
    }

    // ======================================================================
    // Layout
    // ======================================================================

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        W = w.toFloat(); H = h.toFloat()
        safeTop = (rootWindowInsets?.displayCutout?.safeInsetTop ?: 0).toFloat()
        jl = 10 * dp; jr = W - 10 * dp
        jt = safeTop + max(H * 0.15f, 96 * dp)
        jb = H - 14 * dp
        baseR = (jr - jl) / 13f
        dangerY = jt + baseR * 0.9f

        bgPaint.shader = LinearGradient(0f, 0f, 0f, H,
            intArrayOf(0xFF2B1B4A.toInt(), 0xFF4A1F5C.toInt(), 0xFF7A2E6B.toInt()), null, Shader.TileMode.CLAMP)
        dashPaint.pathEffect = DashPathEffect(floatArrayOf(10 * dp, 8 * dp), 0f)
        dashPaint.strokeWidth = 2.5f * dp

        val cr = 28 * dp
        jarPath.reset()
        jarPath.moveTo(jl, jt - baseR)
        jarPath.lineTo(jl, jb - cr)
        jarPath.quadTo(jl, jb, jl + cr, jb)
        jarPath.lineTo(jr - cr, jb)
        jarPath.quadTo(jr, jb, jr, jb - cr)
        jarPath.lineTo(jr, jt - baseR)

        val bw = min(W * 0.62f, 300 * dp); val bh = min(64 * dp, H * 0.072f)
        val y0 = H * 0.44f
        place(btnPlay, W / 2, y0, bw, bh)
        place(btnDaily, W / 2, y0 + bh * 1.3f, bw, bh)
        place(btnZen, W / 2, y0 + bh * 2.75f, bw, bh)
        val sw = (bw - 12 * dp) / 2
        place(btnSkins, W / 2 - sw / 2 - 6 * dp, y0 + bh * 4.05f, sw, bh)
        place(btnSettings, W / 2 + sw / 2 + 6 * dp, y0 + bh * 4.05f, sw, bh)
        place(btnPauseSettings, W / 2, H * 0.5f + bh * 1.3f, bw, bh)
        place(btnReset, W / 2, H - 56 * dp - bh * 1.3f, bw * 0.7f, bh)

        // settings rows
        val tabTop = safeTop + 112 * dp
        val tabH = 48 * dp
        val tabW = (W - 32 * dp - 10 * dp) / 2
        tabRects[0].set(16 * dp, tabTop, 16 * dp + tabW, tabTop + tabH)
        tabRects[1].set(W - 16 * dp - tabW, tabTop, W - 16 * dp, tabTop + tabH)
        val rTop = tabTop + tabH + 16 * dp
        val rBottom = btnReset.cy - bh / 2 - 110 * dp
        val rGap = 14 * dp
        val rowH = min(104 * dp, (rBottom - rTop - rGap * 2) / 3)
        for (i in stepRows.indices) {
            val y = rTop + i * (rowH + rGap)
            stepRows[i].set(16 * dp, y, W - 16 * dp, y + rowH)
        }
        place(btnSound, W / 2 - sw / 2 - 6 * dp, y0 + bh * 5.25f, sw, bh * 0.7f)
        place(btnMusic, W / 2 + sw / 2 + 6 * dp, y0 + bh * 5.25f, sw, bh * 0.7f)
        place(btnLang, W / 2 - sw / 2 - 6 * dp, y0 + bh * 6.1f, sw, bh * 0.7f)
        place(btnVibe, W / 2 + sw / 2 + 6 * dp, y0 + bh * 6.1f, sw, bh * 0.7f)
        place(btnBack, W / 2, H - 56 * dp, bw * 0.7f, bh)
        val arrowW = min(bh * 1.3f, (W - bw * 0.7f) / 2 - 24 * dp)
        place(btnPrev, W / 2 - bw * 0.35f - 12 * dp - arrowW / 2, H - 56 * dp, arrowW, bh)
        place(btnNext, W / 2 + bw * 0.35f + 12 * dp + arrowW / 2, H - 56 * dp, arrowW, bh)

        // skin cards: 2 columns, last one centred
        val gap = 14 * dp
        val top = safeTop + 130 * dp
        val bottom = H - 122 * dp
        val cw = (W - gap * 3) / 2
        val ch = min(cw * 1.05f, (bottom - top - gap * 2) / 3)
        for (i in cards.indices) {
            val x = if (i == 4) (W - cw) / 2 else gap + (i % 2) * (cw + gap)
            val y = top + (i / 2) * (ch + gap)
            cards[i].set(x, y, x + cw, y + ch)
        }
        val colorsForCards = intArrayOf(0, 2, 4, 3, 1)
        previews = cards.mapIndexed { i, r ->
            Blob(r.centerX(), r.top + r.height() * 0.42f, min(r.width(), r.height()) * 0.22f, colorsForCards[i], false)
        }
        place(btnResume, W / 2, H * 0.5f, bw, bh)
        place(btnMenu, W / 2, H * 0.5f + bh * 1.3f, bw, bh)
        place(btnRetry, W / 2, H * 0.6f, bw, bh)

        if (blobs.isEmpty()) seed(16)
    }

    private fun place(b: Btn, cx: Float, cy: Float, w: Float, h: Float) {
        b.cx = cx; b.cy = cy; b.w = w; b.h = h
    }

    private fun pauseBtnHit(x: Float, y: Float): Boolean {
        val cx = W - 34 * dp; val cy = safeTop + 40 * dp
        return (x - cx) * (x - cx) + (y - cy) * (y - cy) < (34 * dp) * (34 * dp)
    }

    // ======================================================================
    // Game flow
    // ======================================================================

    private fun startGame(zenMode: Boolean, dailyMode: Boolean = false) {
        zen = zenMode
        loadSettings(if (zenMode) 1 else 0)
        daily = dailyMode
        rng = if (daily) Random(today() * 7919L + 104729L) else Random(System.nanoTime())
        blobs.clear(); particles.clear(); rings.clear(); texts.clear()
        score = 0; shownScore = 0f; popped = 0; combo = 1; lastPop = -10f
        elapsed = 0f; spawnT = 0f; dangerT = 0f; newBest = false; timeUp = false
        timeLeft = dailyLength
        todayBest = dailyBest()
        state = State.PLAY
        seed(14)
        bolts.clear(); pendingZaps.clear(); screenFlash = 0f
        hintOn = true; hintTarget = null; hintRetarget = 0f; idleT = 0f; zapGiven = false
        val hint = tr(if (daily) R.string.hint_daily else R.string.hint)
        texts.add(FText(hint, W / 2, jt + (jb - jt) * 0.3f, Color.WHITE, 18 * dp, 3.5f))
    }

    // ---------- daily bookkeeping (UTC days, so the whole world shares one puzzle) ----------
    private fun today() = System.currentTimeMillis() / 86_400_000L
    private fun dailyNumber() = today() - dailyLaunchDay + 1
    private fun dailyBest() = if (prefs.getLong("daily_day", -1L) == today()) prefs.getInt("daily_best", 0) else 0
    private fun streak(): Int {
        val sd = prefs.getLong("streak_day", -1L)
        return if (sd >= today() - 1) prefs.getInt("streak", 0) else 0
    }
    private fun nextDailyIn(): String {
        val left = 86_400_000L - System.currentTimeMillis() % 86_400_000L
        return tr(R.string.next_daily, (left / 3_600_000L).toInt(), ((left / 60_000L) % 60).toInt())
    }

    private fun finishDaily() {
        val d = today()
        val prev = dailyBest()
        val ed = prefs.edit().putLong("daily_day", d)
        if (score > prev) { ed.putInt("daily_best", score); newBest = score > 0; todayBest = score }
        else ed.putInt("daily_best", prev)
        val sd = prefs.getLong("streak_day", -1L)
        val st = when (sd) {
            d -> prefs.getInt("streak", 1)
            d - 1 -> prefs.getInt("streak", 0) + 1
            else -> 1
        }
        ed.putLong("streak_day", d).putInt("streak", st).apply()
    }

    private fun seed(n: Int) {
        if (W == 0f) return
        repeat(n) { i ->
            val r = baseR * (0.85f + rng.nextFloat() * 0.3f)
            val b = Blob(jl + r + rng.nextFloat() * (jr - jl - 2 * r),
                jb - r - (i / 6) * r * 2.1f - rng.nextFloat() * r,
                r, rng.nextInt(if (daily) 5 else 4), false)
            b.age = 2f; b.landed = true
            blobs.add(b)
        }
    }

    /** Vibration, only if the player has it on (separate from sound: it ticks audibly on some devices). */
    private var hapticsOn = prefs.getBoolean("haptics", true)
    private fun buzz(type: Int) { if (hapticsOn) performHapticFeedback(type) }

    private fun gameOver(outOfTime: Boolean = false) {
        state = State.OVER
        overT = 0f
        timeUp = outOfTime
        if (daily) finishDaily()
        else if (score > best) {
            best = score; newBest = true
            prefs.edit().putInt("best", best).apply()
        }
        sounds.over()
        buzz(HapticFeedbackConstants.LONG_PRESS)
    }

    fun onBack(): Boolean = when (state) {
        State.PLAY -> { state = State.PAUSE; true }
        State.PAUSE -> { state = State.PLAY; true }
        State.OVER -> { toMenu(); true }
        State.SKINS -> { state = State.MENU; true }
        State.SETTINGS -> { state = settingsFrom; true }
        State.MENU -> false
    }

    private fun toMenu() {
        state = State.MENU
        daily = false; zen = false
        rng = Random(System.nanoTime())
        blobs.clear(); particles.clear(); rings.clear(); texts.clear()
        bolts.clear(); pendingZaps.clear(); screenFlash = 0f
        dangerT = 0f
        seed(16)
    }

    fun onHostPause() {
        running = false
        if (state == State.PLAY) state = State.PAUSE
    }

    fun onHostResume() {
        running = true
        lastNanos = 0L
        invalidate()
    }

    // ======================================================================
    // Input
    // ======================================================================

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x; val y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = buttonsFor(state).firstOrNull { it.hit(x, y) }
                swipeX = x; swipeY = y
                // on the skins screen a card is chosen on release, so a swipe can turn the page instead
                if (pressed == null && state != State.SKINS) onFieldTap(x, y)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                if (pressed == null) onFieldTap(e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_UP -> {
                val b = pressed
                pressed = null
                if (b != null && b.hit(x, y)) onButton(b)
                else if (b == null && state == State.SKINS) {
                    val dx = x - swipeX; val dy = y - swipeY
                    if (abs(dx) > 50 * dp && abs(dx) > abs(dy)) flipSkinPage(if (dx < 0) 1 else -1)
                    else if (abs(dx) < 20 * dp && abs(dy) < 20 * dp) tapSkinCard(swipeX, swipeY)
                }
            }
            MotionEvent.ACTION_CANCEL -> pressed = null
        }
        return true
    }

    private fun buttonsFor(s: State): List<Btn> = when (s) {
        State.MENU -> listOf(btnPlay, btnDaily, btnZen, btnSkins, btnSettings, btnSound, btnMusic, btnLang, btnVibe)
        State.SKINS -> listOf(btnBack, btnPrev, btnNext)
        State.SETTINGS -> listOf(btnBack, btnReset)
        State.PAUSE -> listOf(btnResume, btnPauseSettings, btnMenu)
        State.OVER -> if (overT > 0.7f) listOf(btnRetry, btnMenu) else emptyList()
        State.PLAY -> emptyList()
    }

    private fun onButton(b: Btn) {
        sounds.click()
        buzz(HapticFeedbackConstants.KEYBOARD_TAP)
        when (b) {
            btnPlay -> startGame(false)
            btnZen -> startGame(true)
            btnDaily -> startGame(false, true)
            btnRetry -> startGame(zen, daily)
            btnResume -> state = State.PLAY
            btnMenu -> toMenu()
            btnSkins -> { state = State.SKINS; if (skinPage > 0) ads.prepare() }
            btnPrev -> flipSkinPage(-1)
            btnNext -> flipSkinPage(1)
            btnSettings -> { settingsFrom = State.MENU; state = State.SETTINGS }
            btnPauseSettings -> { settingsFrom = State.PAUSE; state = State.SETTINGS }
            btnReset -> { setCount = 1; setIntervalT = 10; setSpeedQ = 4; saveSettings() }
            btnBack -> state = if (state == State.SETTINGS) settingsFrom else State.MENU
            btnLang -> {
                // Auto (phone language) -> AZ -> EN -> RU -> Auto
                val order = listOf("", "az", "en", "ru")
                val cur = prefs.getString("lang", "") ?: ""
                val next = order[(order.indexOf(cur).coerceAtLeast(0) + 1) % order.size]
                prefs.edit().putString("lang", next).commit()
                applyLanguage(next)
            }
            btnSound -> {
                sounds.enabled = !sounds.enabled
                prefs.edit().putBoolean("sound", sounds.enabled).apply()
            }
            btnVibe -> {
                hapticsOn = !hapticsOn
                prefs.edit().putBoolean("haptics", hapticsOn).apply()
                buzz(HapticFeedbackConstants.KEYBOARD_TAP)
            }
            btnMusic -> {
                sounds.music.enabled = !sounds.music.enabled
                prefs.edit().putBoolean("music", sounds.music.enabled).apply()
            }
        }
    }

    private fun flipSkinPage(dir: Int) {
        val pages = (skins.size + cards.size - 1) / cards.size
        val next = (skinPage + dir).coerceIn(0, pages - 1)
        if (next == skinPage) return
        skinPage = next
        for (p in previews) { p.wobV += 6f }
        sounds.click()
        buzz(HapticFeedbackConstants.KEYBOARD_TAP)
        if (skinPage > 0) ads.prepare() // start loading an ad only when the player looks at ad skins
    }

    private fun showToast(msg: String) { toastText = msg; toastT = 2.2f }

    private fun tapSkinCard(x: Float, y: Float) {
        for (j in cards.indices) {
            if (!cards[j].contains(x, y)) continue
            val i = skinPage * cards.size + j
            if (i >= skins.size) return
            val p = previews.getOrNull(j) ?: return
            if (isUnlocked(i)) {
                skin = i
                prefs.edit().putInt("skin", i).apply()
                p.wobV += 10f; p.ouch = 0.35f
                sounds.boing()
                buzz(HapticFeedbackConstants.KEYBOARD_TAP)
            } else if (skins[i].ads > 0) {
                // the player chose to watch a rewarded ad for this skin
                sounds.click()
                if (!ads.isReady) {
                    ads.prepare()
                    showToast(tr(if (ads.failed) R.string.ad_failed else R.string.ad_loading))
                    return
                }
                ads.show(
                    onReward = { rewardSkinAd(i) },
                    onFail = { showToast(tr(R.string.ad_failed)) }
                )
            } else {
                p.wobV += 5f
                sounds.click()
            }
            return
        }
    }

    /** One rewarded ad watched for skin i; unlocks and equips it when enough were watched. */
    private fun rewardSkinAd(i: Int) {
        val n = adsWatched(i) + 1
        prefs.edit().putInt("skin_ads_$i", n).apply()
        if (n >= skins[i].ads) {
            skin = i
            prefs.edit().putInt("skin", i).apply()
            showToast(tr(R.string.new_skin))
            previews.getOrNull(i % cards.size)?.let { it.wobV += 12f; it.ouch = 0.4f }
            sounds.pop(8, 1)
        } else {
            showToast(tr(R.string.ad_progress, n, skins[i].ads))
            sounds.boing()
        }
    }

    private fun addPopped(n: Int) {
        val before = totalPopped
        totalPopped += n
        prefs.edit().putInt("total_popped", totalPopped).apply()
        if (skins.any { it.ads == 0 && it.cost in (before + 1)..totalPopped }) {
            texts.add(FText(tr(R.string.new_skin), W / 2, jt + (jb - jt) * 0.42f, palette[1], 34 * dp, 1.8f))
        }
    }

    private fun loadSettings(mode: Int) {
        setMode = mode
        // older versions had one shared setting: use it as the starting point for both modes
        setCount = prefs.getInt("set_count_$mode", prefs.getInt("set_count", 1)).coerceIn(1, 5)
        setIntervalT = prefs.getInt("set_interval_t_$mode", prefs.getInt("set_interval_t", 10)).coerceIn(2, 30)
        setSpeedQ = prefs.getInt("set_speed_q_$mode", prefs.getInt("set_speed_q", 4)).coerceIn(2, 10)
    }

    private fun saveSettings() {
        prefs.edit().putInt("set_count_$setMode", setCount).putInt("set_interval_t_$setMode", setIntervalT)
            .putInt("set_speed_q_$setMode", setSpeedQ).apply()
    }

    private fun minusCenter(r: RectF) = r.left + min(44 * dp, r.height() * 0.45f)
    private fun plusCenter(r: RectF) = r.right - min(44 * dp, r.height() * 0.45f)
    private fun stepY(r: RectF) = r.top + r.height() * 0.62f

    /** Opens this game's policy on politics.bulud.site in the browser; the bundled copy is the fallback. */
    private fun openPrivacyPolicy() {
        val lang = when (res.configuration.locales[0].language) { "az" -> "az"; "ru" -> "ru"; else -> "en" }
        val url = "https://politics.bulud.site/#jellypop-privacy-$lang"
        try {
            context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        } catch (e: android.content.ActivityNotFoundException) {
            context.startActivity(android.content.Intent(context, PrivacyActivity::class.java))
        }
    }

    private fun tapStepper(x: Float, y: Float) {
        if (linkPrivacy.contains(x, y)) {
            sounds.click()
            openPrivacyPolicy()
            return
        }
        if (linkAdPrivacy.contains(x, y)) { sounds.click(); ads.showPrivacyOptions(); return }
        // mode tabs (only from the menu; from pause you edit the mode you are playing)
        if (settingsFrom == State.MENU) {
            for (m in tabRects.indices) {
                if (tabRects[m].contains(x, y) && m != setMode) {
                    loadSettings(m)
                    sounds.click()
                    buzz(HapticFeedbackConstants.KEYBOARD_TAP)
                    return
                }
            }
        }
        for (i in stepRows.indices) {
            val r = stepRows[i]
            if (y < r.top || y > r.bottom) continue
            val dir = when {
                abs(x - minusCenter(r)) < 40 * dp -> -1
                abs(x - plusCenter(r)) < 40 * dp -> 1
                else -> return
            }
            val before = Triple(setCount, setIntervalT, setSpeedQ)
            when (i) {
                0 -> setCount = (setCount + dir).coerceIn(1, 5)
                1 -> setIntervalT = (setIntervalT + dir).coerceIn(2, 30)
                2 -> setSpeedQ = (setSpeedQ + dir).coerceIn(2, 10)
            }
            if (before != Triple(setCount, setIntervalT, setSpeedQ)) {
                stepFlash[i] = 0.18f
                saveSettings()
                sounds.click()
                buzz(HapticFeedbackConstants.KEYBOARD_TAP)
            }
            return
        }
    }

    private fun onFieldTap(x: Float, y: Float) {
        if (state == State.SKINS) { tapSkinCard(x, y); return }
        if (state == State.SETTINGS) { tapStepper(x, y); return }
        if (state == State.MENU && menuPrivacy.contains(x, y)) { sounds.click(); openPrivacyPolicy(); return }
        if (state == State.PLAY && pauseBtnHit(x, y)) {
            sounds.click(); state = State.PAUSE; return
        }
        if (state != State.PLAY && state != State.MENU) return

        var hit: Blob? = null
        var bestD = Float.MAX_VALUE
        for (b in blobs) {
            if (b.zapped) continue
            val d = sqrt((b.x - x) * (b.x - x) + (b.y - y) * (b.y - y)) / b.r
            if (d < 1.2f && d < bestD) { bestD = d; hit = b }
        }
        val b = hit ?: return

        if (b.special) {
            // bomb + electric jelly side by side: they fuse into a mega blast that clears the jar
            val partner = blobs.firstOrNull {
                it !== b && it.special && it.star != b.star && !it.zapped &&
                    (it.x - b.x) * (it.x - b.x) + (it.y - b.y) * (it.y - b.y) < ((it.r + b.r) * 1.3f).let { l -> l * l }
            }
            if (partner != null) { megaBlast(b, partner); return }
        }
        if (b.star) { explode(b); return }
        if (b.zap) { electrify(b); return }
        val group = groupOf(b)
        if (group.size >= 2) popGroup(group)
        else {
            b.wobV += 9f; b.ouch = 0.35f
            b.py += b.r * 0.12f   // small hop
            sounds.boing()
        }
    }

    private fun touching(a: Blob, b: Blob): Boolean {
        val dx = a.x - b.x; val dy = a.y - b.y
        val lim = a.r + b.r + min(a.r, b.r) * stickTol
        return dx * dx + dy * dy < lim * lim
    }

    private fun groupOf(start: Blob): List<Blob> {
        for (b in blobs) b.mark = 0
        val out = ArrayList<Blob>()
        val stack = ArrayDeque<Blob>()
        stack.add(start); start.mark = 1
        while (stack.isNotEmpty()) {
            val c = stack.removeLast()
            out.add(c)
            for (o in blobs) {
                if (o.mark == 0 && !o.special && !o.zapped && o.color == c.color && touching(c, o)) {
                    o.mark = 1; stack.add(o)
                }
            }
        }
        return out
    }

    // ======================================================================
    // Popping
    // ======================================================================

    private fun bumpCombo() {
        combo = if (time - lastPop < 2f) combo + 1 else 1
        lastPop = time
    }

    private fun popGroup(group: List<Blob>) {
        val n = group.size
        bumpCombo()
        val pts = n * n * 5 * combo
        var cx = 0f; var cy = 0f
        for (b in group) { cx += b.x; cy += b.y; burst(b, 7) }
        cx /= n; cy /= n
        blobs.removeAll(group.toSet())
        push(cx, cy, baseR * (3f + n * 0.3f), baseR * 0.12f * min(n, 8))

        if (state == State.PLAY) {
            hintOn = false; idleT = 0f
            popped += n
            addPopped(n)
            if (!zen) score += pts
            texts.add(FText(if (zen) "+$n" else "+$pts", cx, cy, Color.WHITE, (22 + min(n, 10) * 2.5f) * dp, 0.9f))
            if (combo >= 2) texts.add(FText(tr(R.string.combo_n, combo), cx, cy - 40 * dp, palette[1], 20 * dp, 1.1f))
            if (n >= 5) texts.add(FText(words[min((n - 5) / 2, words.size - 1)], W / 2, jt + (jb - jt) * 0.25f, skins[skin].colors[group[0].color], 38 * dp, 1.2f))
        }
        shake = min(shake + n * 0.8f * dp, 14 * dp)
        sounds.pop(n, combo)
        if (n >= 5) buzz(if (n >= 8) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.KEYBOARD_TAP)
    }

    /**
     * Touching specials of the same kind (bombs with bombs, electric with electric),
     * found like a colour group. Their power is multiplied by how many there are.
     */
    private fun specialCluster(start: Blob): List<Blob> {
        val out = arrayListOf(start)
        var i = 0
        while (i < out.size) {
            val c = out[i++]
            for (o in blobs) {
                if (o in out || o.zapped || o.star != start.star || o.zap != start.zap) continue
                val lim = (o.r + c.r) * 1.3f
                if ((o.x - c.x) * (o.x - c.x) + (o.y - c.y) * (o.y - c.y) < lim * lim) out.add(o)
            }
        }
        return out
    }

    /** Big "x2", "x3"... label when several specials fire together. */
    private fun multLabel(base: String, k: Int) = if (k > 1) "$base x$k" else base

    /**
     * Electric jelly: lightning jumps from jelly to nearest jelly, popping up to 12 of them.
     * With k electric jellies side by side, k chains start at once and each hop reaches further.
     */
    private fun electrify(e: Blob) {
        val cluster = specialCluster(e)
        val k = cluster.size
        // Plan the chains now (nearest jelly each hop), then pop them link by link in update().
        val left = blobs.filter { it !in cluster && !it.zapped && !it.special }.toMutableList()
        val reach = baseR * 4.2f * (1f + 0.35f * (k - 1))
        for (src in cluster) {
            var cx = src.x; var cy = src.y
            var step = 0
            while (step < 12 && left.isNotEmpty()) {
                val next = left.minByOrNull { (it.x - cx) * (it.x - cx) + (it.y - cy) * (it.y - cy) } ?: break
                val dx = next.x - cx; val dy = next.y - cy
                if (dx * dx + dy * dy > reach * reach) break
                next.zapped = true
                pendingZaps.add(PendingZap(next, 0.06f + step * 0.075f, cx, cy, step))
                left.remove(next); cx = next.x; cy = next.y; step++
            }
        }
        bumpCombo()
        for (src in cluster) {
            burst(src, 24)
            rings.add(Ring(src.x, src.y, baseR * 3f * k, 0xFF5FF3FF.toInt(), 0.45f + 0.1f * k, 6 * dp))
            rings.add(Ring(src.x, src.y, baseR * 1.8f, Color.WHITE, 0.25f, 4 * dp))
            push(src.x, src.y, baseR * 4f * k, baseR * 0.2f)
        }
        blobs.removeAll(cluster.toSet())
        if (state == State.PLAY) {
            popped += k; addPopped(k)
            if (!zen) score += 20 * k * combo
            texts.add(FText(multLabel(tr(R.string.zap), k), W / 2, jt + (jb - jt) * 0.25f, 0xFFFFE45C.toInt(), 44 * dp, 1.1f + 0.2f * k))
            hintOn = false; idleT = 0f
        }
        flashColor = 0xFF9FF8FF.toInt(); screenFlash = min(1f + 0.3f * (k - 1), 1.8f)
        shake = min(10f + 5f * (k - 1), 24f) * dp
        sounds.zap()
        buzz(HapticFeedbackConstants.LONG_PRESS)
    }

    /**
     * Bomb + electric fusion: a rainbow shock wave spreads out from the pair and
     * rainbow lightning strikes every jelly in the jar as the wave reaches it.
     */
    private fun megaBlast(a: Blob, p: Blob) {
        val cx = (a.x + p.x) / 2; val cy = (a.y + p.y) / 2
        burst(a, 30); burst(p, 30)
        blobs.remove(a); blobs.remove(p)
        val victims = blobs.filter { !it.zapped }
            .sortedBy { (it.x - cx) * (it.x - cx) + (it.y - cy) * (it.y - cy) }
        val speed = H * 1.3f // wave speed, px per second
        for ((i, v) in victims.withIndex()) {
            v.zapped = true
            val d = sqrt((v.x - cx) * (v.x - cx) + (v.y - cy) * (v.y - cy))
            pendingZaps.add(PendingZap(v, 0.12f + d / speed, cx, cy, i, mega = true))
        }
        bumpCombo()
        for (i in palette.indices) rings.add(Ring(cx, cy, H * (0.55f + i * 0.08f), palette[i], 0.7f + i * 0.05f, 10 * dp))
        rings.add(Ring(cx, cy, baseR * 2.5f, Color.WHITE, 0.3f, 8 * dp))
        push(cx, cy, H, baseR * 0.4f)
        if (state == State.PLAY) {
            val n = victims.size + 2
            popped += n; addPopped(n)
            val pts = n * 30 * combo
            if (!zen) score += pts
            texts.add(FText(if (zen) "+$n" else "+$pts", cx, cy, Color.WHITE, 44 * dp, 1.4f))
            texts.add(FText(tr(R.string.mega), W / 2, jt + (jb - jt) * 0.22f, 0xFFFFE45C.toInt(), 46 * dp, 1.6f))
            hintOn = false; idleT = 0f
        }
        flashColor = Color.WHITE; screenFlash = 1.4f
        shake = 24 * dp
        sounds.boom(); sounds.zap()
        buzz(HapticFeedbackConstants.LONG_PRESS)
    }

    /** Runs the queued lightning hops: each one pops a jelly with its own spark and "tsk". */
    private fun updateZaps(dt: Float) {
        if (pendingZaps.isEmpty()) return
        val it = pendingZaps.iterator()
        while (it.hasNext()) {
            val z = it.next()
            z.delay -= dt
            if (z.delay > 0f) continue
            it.remove()
            val b = z.b
            if (b !in blobs) continue
            if (z.mega) {
                // rainbow strike; scoring was done up front
                if (z.step % 2 == 0) bolts.add(Bolt(z.fx, z.fy, b.x, b.y, palette[z.step / 2 % palette.size]))
                burst(b, 12)
                rings.add(Ring(b.x, b.y, b.r * 1.8f, palette[z.step % palette.size], 0.3f, 4 * dp))
                blobs.remove(b)
                shake = max(shake, 8 * dp)
                if (z.step % 3 == 0) sounds.zapTick(z.step / 3)
                // no per-hop buzz: a stream of ticks felt like noise
                continue
            }
            bolts.add(Bolt(z.fx, z.fy, b.x, b.y))
            burst(b, 9)
            rings.add(Ring(b.x, b.y, b.r * 1.6f, 0xFF5FF3FF.toInt(), 0.25f, 3 * dp))
            blobs.remove(b)
            screenFlash = max(screenFlash, 0.45f)
            shake = max(shake, 5 * dp)
            if (state == State.PLAY) {
                popped += 1; addPopped(1)
                val pts = 20 * combo
                if (!zen) score += pts
                texts.add(FText(if (zen) "+1" else "+$pts", b.x, b.y, 0xFF9FF8FF.toInt(), 20 * dp, 0.7f))
            }
            sounds.zapTick(z.step)
            // no per-hop buzz: a stream of ticks felt like noise
        }
    }

    /** Rainbow bomb. k bombs side by side blow up together with a k-times bigger radius. */
    private fun explode(star: Blob) {
        if (state == State.PLAY) { hintOn = false; idleT = 0f }
        val cluster = specialCluster(star)
        val k = cluster.size
        val ox = cluster.sumOf { it.x.toDouble() }.toFloat() / k
        val oy = cluster.sumOf { it.y.toDouble() }.toFloat() / k
        val radius = baseR * 3.6f * k
        val victims = blobs.filter {
            it in cluster || (!it.zapped && (it.x - ox) * (it.x - ox) + (it.y - oy) * (it.y - oy) < radius * radius)
        }
        bumpCombo()
        for (b in victims) burst(b, if (b in cluster) 26 else 6)
        blobs.removeAll(victims.toSet())
        for (i in palette.indices) rings.add(Ring(ox, oy, radius * (1f + i * 0.12f), palette[i], 0.5f + 0.1f * (k - 1) + i * 0.04f, 6 * dp))
        if (k > 1) { flashColor = Color.WHITE; screenFlash = min(0.6f + 0.3f * k, 1.6f) }
        push(ox, oy, radius * 1.8f, baseR * 0.5f)
        if (state == State.PLAY) {
            val pts = victims.size * 15 * combo
            popped += victims.size
            addPopped(victims.size)
            if (!zen) score += pts
            texts.add(FText(if (zen) "+${victims.size}" else "+$pts", ox, oy, palette[1], 40 * dp, 1.1f))
            texts.add(FText(multLabel(tr(R.string.boom), k), W / 2, jt + (jb - jt) * 0.25f, Color.WHITE, 44 * dp, 1.1f + 0.2f * k))
        }
        shake = min(18f + 6f * (k - 1), 30f) * dp
        sounds.boom()
        buzz(HapticFeedbackConstants.LONG_PRESS)
    }

    private fun burst(b: Blob, count: Int) {
        val c = when {
            b.zap -> if (Random.nextBoolean()) 0xFF5FF3FF.toInt() else 0xFFFFE45C.toInt()
            b.star -> palette[Random.nextInt(palette.size)]
            else -> skins[skin].colors[b.color]
        }
        repeat(count) {
            val a = Random.nextFloat() * 6.283f
            val sp = (0.4f + Random.nextFloat()) * b.r * 9f
            val col = if (b.star) palette[Random.nextInt(palette.size)] else c
            particles.add(Particle(b.x + cos(a) * b.r * 0.5f, b.y + sin(a) * b.r * 0.5f,
                cos(a) * sp, sin(a) * sp - b.r * 4f, b.r * (0.16f + Random.nextFloat() * 0.22f), col,
                0.45f + Random.nextFloat() * 0.35f))
        }
        rings.add(Ring(b.x, b.y, b.r * 1.9f, c, 0.32f, 4 * dp))
    }

    /** Shove nearby jellies outward (verlet: move previous position). */
    private fun push(x: Float, y: Float, range: Float, strength: Float) {
        for (o in blobs) {
            val dx = o.x - x; val dy = o.y - y
            val d = sqrt(dx * dx + dy * dy)
            if (d < range && d > 0.01f) {
                val k = strength * (1f - d / range)
                o.px -= dx / d * k
                o.py -= dy / d * k + k * 0.4f
                o.wobV += 4f * (1f - d / range)
            }
        }
    }

    // ======================================================================
    // Simulation
    // ======================================================================

    /** The player's fall-speed setting only applies inside a PLAY/ZEN game, never in Daily or the menu. */
    private fun inGame() = state == State.PLAY || state == State.OVER ||
            (state == State.SETTINGS && settingsFrom == State.PAUSE)
    private fun gravityMul() = if (inGame() && !daily) setSpeedQ / 4f else 1f

    private fun physStep(h: Float) {
        val g = H * 2.3f * gravityMul()
        for (b in blobs) {
            val vx = (b.x - b.px) * 0.995f
            val vy = (b.y - b.py) * 0.995f
            b.px = b.x; b.py = b.y
            b.x += vx; b.y += vy + g * h * h
        }
        val n = blobs.size
        repeat(3) {
            for (i in 0 until n) {
                val a = blobs[i]
                for (j in i + 1 until n) {
                    val b = blobs[j]
                    val dx = b.x - a.x; val dy = b.y - a.y
                    val m = a.r + b.r
                    val d2 = dx * dx + dy * dy
                    if (d2 < m * m && d2 > 0.0001f) {
                        val d = sqrt(d2)
                        val ov = (m - d) * 0.75f
                        val nx = dx / d; val ny = dy / d
                        val ma = a.r * a.r; val mb = b.r * b.r
                        val wa = mb / (ma + mb); val wb = ma / (ma + mb)
                        a.x -= nx * ov * wa; a.y -= ny * ov * wa
                        b.x += nx * ov * wb; b.y += ny * ov * wb
                    } else if (a.color == b.color && !a.special && !b.special) {
                        // Jelly glue: same-colour neighbours that are close pull gently together,
                        // so they stay stuck and the gooey neck between them doesn't flicker.
                        val lim = m + min(a.r, b.r) * stickTol
                        if (d2 < lim * lim && d2 > 0.0001f) {
                            val d = sqrt(d2)
                            val pull = (d - m * 0.97f) * 0.06f
                            val nx = dx / d; val ny = dy / d
                            val ma = a.r * a.r; val mb = b.r * b.r
                            val wa = mb / (ma + mb); val wb = ma / (ma + mb)
                            a.x += nx * pull * wa; a.y += ny * pull * wa
                            b.x -= nx * pull * wb; b.y -= ny * pull * wb
                        }
                    }
                }
            }
            for (b in blobs) {
                if (b.x - b.r < jl) b.x = jl + b.r
                if (b.x + b.r > jr) b.x = jr - b.r
                if (b.y + b.r > jb) {
                    b.y = jb - b.r
                    b.px = b.x - (b.x - b.px) * 0.85f   // floor friction
                }
            }
        }
    }

    private fun update(dt: Float) {
        time += dt
        for (i in stepFlash.indices) stepFlash[i] = max(0f, stepFlash[i] - dt)
        toastT = max(0f, toastT - dt)
        if (state == State.PAUSE || (state == State.SETTINGS && settingsFrom == State.PAUSE)) return

        acc += dt
        while (acc >= step) { physStep(step); acc -= step }

        thudCooldown -= dt
        var danger = false
        for (b in blobs) {
            b.age += dt
            b.blink -= dt
            if (b.blink < -0.12f) b.blink = 2f + Random.nextFloat() * 4f
            b.ouch = max(0f, b.ouch - dt)
            val v = (b.y - b.py) / step
            val impact = abs(v - b.lastV)
            if (impact > H * 0.35f) {
                b.wobV += min(impact / H * 4f, 6f)
                // Sound only on a jelly's FIRST real landing, never for resting contact or nudges.
                if (!b.landed) {
                    b.landed = true
                    if (state == State.PLAY && thudCooldown <= 0f && impact > H * 0.5f) {
                        sounds.thud((impact / H - 0.5f) / 1.5f)
                        thudCooldown = 0.06f
                    }
                }
            }
            b.lastV = v
            b.wobV += (-170f * b.wob - 9f * b.wobV) * dt
            b.wob = (b.wob + b.wobV * dt).coerceIn(-0.3f, 0.3f)
            if (b.age > 1.5f && b.y - b.r < dangerY && abs(v) < H * 0.25f) danger = true
        }

        when (state) {
            State.PLAY -> {
                elapsed += dt
                spawnT -= dt
                idleT += dt
                if (idleT > 7f) hintOn = true   // stuck? show the hand again
                if (zen) {
                    val crowded = blobs.any { it.age > 1f && it.y - it.r < jt + (jb - jt) * 0.35f }
                    if (spawnT <= 0f && !crowded) {
                        val force = !zapGiven && elapsed > 6f
                        if (force) zapGiven = true
                        repeat(setCount) { spawn(5, 0.035f, 0.05f, it, setCount, force && it == 0) }
                        spawnT = setIntervalT / 10f
                    }
                    dangerT = 0f
                } else {
                    if (daily) {
                        timeLeft -= realDt // wall-clock, so slow phones get a fair 60 s
                        if (spawnT <= 0f) { spawn(5, 0.035f, 0.05f); spawnT = 0.5f }
                    } else if (spawnT <= 0f) {
                        val colors = when { elapsed < 40f -> 4; elapsed < 110f -> 5; else -> 6 }
                        val late = elapsed > 8f
                        // one electric jelly is guaranteed early in every game so players meet it
                        val force = !zapGiven && elapsed > 6f
                        if (force) zapGiven = true
                        repeat(setCount) { spawn(colors, if (late) 0.035f else 0f, if (late) 0.05f else 0f, it, setCount, force && it == 0) }
                        // the player's interval, getting up to 60% faster as the game goes on
                        spawnT = setIntervalT / 10f * max(0.4f, 1f - elapsed * 0.005f)
                    }
                    dangerT = if (danger) dangerT + dt else max(0f, dangerT - dt * 2f)
                    if (dangerT > 2.5f) gameOver()
                    else if (daily && timeLeft <= 0f) { timeLeft = 0f; gameOver(true) }
                }
            }
            State.MENU, State.SKINS, State.SETTINGS -> {
                spawnT -= dt
                val crowded = blobs.any { it.age > 1f && it.y - it.r < jt + (jb - jt) * 0.5f }
                if (spawnT <= 0f && !crowded && blobs.size < 40) { spawn(5, 0.04f, 0.06f); spawnT = 0.7f }
            }
            State.OVER -> overT += dt
            State.PAUSE -> {}
        }

        if (state != State.PAUSE) updateZaps(dt)
        bolts.removeAll { it.t += dt; it.t >= 0.32f }
        screenFlash = max(0f, screenFlash - dt * 5f)
        if (state == State.PLAY && hintOn) {
            hintRetarget -= dt
            val t = hintTarget
            if (hintRetarget <= 0f || t == null || t !in blobs) { hintTarget = findHintTarget(); hintRetarget = 1.2f }
        }

        for (p in previews) {
            p.blink -= dt
            if (p.blink < -0.12f) p.blink = 2f + Random.nextFloat() * 4f
            p.ouch = max(0f, p.ouch - dt)
            p.wobV += (-170f * p.wob - 9f * p.wobV) * dt
            p.wob = (p.wob + p.wobV * dt).coerceIn(-0.3f, 0.3f)
        }

        shownScore += (score - shownScore) * min(1f, dt * 10f)
        if (abs(score - shownScore) < 0.5f) shownScore = score.toFloat()
        shake = max(0f, shake - dt * 40 * dp)

        val g = H * 1.6f
        particles.removeAll { p ->
            p.t += dt; p.vy += g * dt; p.x += p.vx * dt; p.y += p.vy * dt
            p.t >= p.life
        }
        rings.removeAll { it.t += dt; it.t >= it.life }
        texts.removeAll { it.t += dt; it.y -= 40 * dp * dt; it.t >= it.life }
    }

    /** slot/slots spread several simultaneous jellies across the jar so they don't stack. */
    private fun spawn(colors: Int, starChance: Float, zapChance: Float, slot: Int = 0, slots: Int = 1, forceZap: Boolean = false) {
        val roll = rng.nextFloat()
        val star = !forceZap && roll < starChance
        val zap = forceZap || (!star && roll < starChance + zapChance)
        val r = if (star || zap) baseR else baseR * (0.82f + rng.nextFloat() * 0.34f)
        val laneW = (jr - jl) / slots
        val lane0 = jl + laneW * slot
        val x = (lane0 + r + rng.nextFloat() * max(0f, laneW - 2 * r)).coerceIn(jl + r, jr - r)
        val b = Blob(x, jt - r * 1.2f - (slot % 2) * r * 0.6f, r, rng.nextInt(colors), star, zap)
        b.px = x + (rng.nextFloat() - 0.5f) * r * 0.05f
        b.py = b.y
        blobs.add(b)
    }

    /** Picks a jelly in the biggest tappable group for the tutorial hand. */
    private fun findHintTarget(): Blob? {
        val seen = HashSet<Blob>()
        var best: List<Blob> = emptyList()
        for (b in blobs) {
            if (b in seen || b.special || b.zapped || b.age < 0.8f || b.y - b.r < dangerY) continue
            val g = groupOf(b)
            seen.addAll(g)
            if (g.size > best.size) best = g
        }
        if (best.size < 2) return blobs.firstOrNull { it.special && it.age > 0.8f }
        val cx = best.sumOf { it.x.toDouble() }.toFloat() / best.size
        val cy = best.sumOf { it.y.toDouble() }.toFloat() / best.size
        return best.minByOrNull { (it.x - cx) * (it.x - cx) + (it.y - cy) * (it.y - cy) }
    }

    // ======================================================================
    // Rendering
    // ======================================================================

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        realDt = if (lastNanos == 0L) 0f else min((now - lastNanos) / 1e9f, 0.5f)
        val dt = min(realDt, 0.05f)
        lastNanos = now
        if (W > 0f) update(dt)

        c.drawRect(0f, 0f, W, H, bgPaint)
        drawBokeh(c)

        c.save()
        if (shake > 0f) c.translate((Random.nextFloat() - 0.5f) * shake, (Random.nextFloat() - 0.5f) * shake)
        drawJarBack(c)
        drawBridges(c)
        for (b in blobs) drawBlob(c, b)
        drawBolts(c)
        drawEffects(c)
        if (state == State.PLAY && hintOn) hintTarget?.let { drawHand(c, it) }
        drawJarFront(c)
        c.restore()
        if (screenFlash > 0f) {
            fill.color = flashColor; fill.alpha = (min(screenFlash, 1f) * 80).toInt()
            c.drawRect(0f, 0f, W, H, fill)
            fill.alpha = 255
        }

        when (state) {
            State.MENU -> drawMenu(c)
            State.PLAY -> drawHud(c)
            State.PAUSE -> { drawHud(c); drawPause(c) }
            State.OVER -> { drawHud(c); drawOver(c) }
            State.SKINS -> drawSkins(c)
            State.SETTINGS -> {
                if (settingsFrom == State.PAUSE) drawHud(c)
                drawSettings(c)
            }
        }

        if (running) postInvalidateOnAnimation()
    }

    private fun drawBokeh(c: Canvas) {
        for (b in bokeh) {
            fill.color = 0x0FFFFFFF
            val y = (b[1] * H - time * 8 * dp * (0.5f + b[2] * 4)).mod(H + 200 * dp) - 100 * dp
            c.drawCircle(b[0] * W + sin(time * 0.3f + b[3]) * 20 * dp, y, b[2] * W, fill)
        }
    }

    private fun drawJarBack(c: Canvas) {
        fill.color = 0x12FFFFFF
        rect.set(jl, jt - baseR, jr, jb)
        c.drawRoundRect(rect, 28 * dp, 28 * dp, fill)

        // danger line
        val pulse = if (dangerT > 0f) (0.5f + 0.5f * sin(time * 18f)) else 0f
        dashPaint.color = if (dangerT > 0f) mix(0xFFFF4D6D.toInt(), Color.WHITE, pulse * 0.4f) else 0x40FFFFFF
        if (state != State.MENU && !zen) c.drawLine(jl + 8 * dp, dangerY, jr - 8 * dp, dangerY, dashPaint)
    }

    private fun drawJarFront(c: Canvas) {
        stroke.color = 0x55FFFFFF; stroke.strokeWidth = 3.5f * dp
        c.drawPath(jarPath, stroke)
        fill.color = 0x14FFFFFF
        rect.set(jl + 10 * dp, jt, jl + 22 * dp, jb - 40 * dp)
        c.drawRoundRect(rect, 6 * dp, 6 * dp, fill)
        if (dangerT > 0f && state != State.MENU) {
            fill.color = Color.argb((min(dangerT / 2.5f, 1f) * 90).toInt(), 255, 40, 80)
            c.drawRect(0f, 0f, W, H, fill)
        }
    }

    /** Gooey necks between touching same-colour jellies: shows the groups at a glance. */
    private fun drawBridges(c: Canvas) {
        val n = blobs.size
        for (i in 0 until n) {
            val a = blobs[i]
            if (a.special || a.zapped) continue
            for (j in i + 1 until n) {
                val b = blobs[j]
                if (b.special || b.zapped || b.color != a.color || !touching(a, b)) continue
                val p = allBridgePaints[skin][a.color]
                p.strokeWidth = min(a.r, b.r) * 1.05f
                c.drawLine(a.x, a.y, b.x, b.y, p)
            }
        }
    }

    private fun drawBlob(c: Canvas, b: Blob, sk: Int = skin) {
        val s = b.wob
        c.save()
        c.translate(b.x, b.y + b.r * s * 0.6f)
        c.scale(b.r * (1f + s), b.r * (1f - s))
        if (b.star) {
            c.save(); c.rotate(time * 140f); c.drawCircle(0f, 0f, 1f, starPaint); c.restore()
            c.drawCircle(0f, 0f, 1f, starRim)
            c.save(); c.rotate(sin(time * 4f) * 15f); c.drawPath(starPath, white); c.restore()
            c.drawOval(-0.62f, -0.7f, -0.15f, -0.42f, hiPaint)
        } else if (b.zap) {
            // pulsing electric aura so it stands out in the pile
            val pulse = 0.5f + 0.5f * sin(time * 9f)
            fill.color = 0xFF5FF3FF.toInt(); fill.alpha = (50 + 60 * pulse).toInt()
            c.drawCircle(0f, 0f, 1.18f + 0.1f * pulse, fill)
            fill.alpha = 255
            c.drawCircle(0f, 0f, 1f, zapPaint)
            // flickering sparks around the rim
            for (k in 0 until 3) {
                val a = Random.nextFloat() * 6.283f
                val ca = cos(a); val sa = sin(a)
                c.drawLine(ca * 0.92f, sa * 0.92f, ca * 1.22f + sa * 0.1f, sa * 1.22f - ca * 0.1f, sparkPaint)
            }
            c.save(); c.scale(1f + sin(time * 20f) * 0.04f, 1f + sin(time * 20f) * 0.04f)
            c.drawPath(boltPath, boltFill); c.drawPath(boltPath, boltEdge)
            c.restore()
            c.drawOval(-0.62f, -0.7f, -0.15f, -0.42f, hiPaint)
        } else {
            val face = skins[sk].face
            drawBehind(c, face, skins[sk].colors[b.color])
            c.drawCircle(0f, 0f, 1f, allBodyPaints[sk][b.color])
            c.drawOval(-0.64f, -0.72f, -0.14f, -0.4f, hiPaint)
            drawFace(c, b, face, skins[sk].colors[b.color])
            if (b.zapped) {
                // charged up and waiting for the lightning: flickering cyan glow
                fill.color = 0xFF7DF9FF.toInt(); fill.alpha = 90 + Random.nextInt(110)
                c.drawCircle(0f, 0f, 1.05f, fill)
                fill.alpha = 255
                for (k in 0 until 2) {
                    val a = Random.nextFloat() * 6.283f
                    val ca = cos(a); val sa = sin(a)
                    c.drawLine(ca * 0.9f, sa * 0.9f, ca * 1.25f + sa * 0.12f, sa * 1.25f - ca * 0.12f, sparkPaint)
                }
            }
        }
        c.restore()
    }

    /** Ears / horns sit behind the body, so they are drawn first. Unit coordinates (body radius = 1). */
    private fun drawBehind(c: Canvas, face: Face, col: Int) {
        when (face) {
            Face.CAT -> {
                fill.color = mix(col, Color.BLACK, 0.12f)
                c.drawPath(earL, fill); c.drawPath(earR, fill)
                fill.color = 0xFFFF9EBB.toInt()
                c.drawPath(earInL, fill); c.drawPath(earInR, fill)
            }
            Face.PANDA -> {
                c.drawCircle(-0.62f, -0.72f, 0.3f, faceFill)
                c.drawCircle(0.62f, -0.72f, 0.3f, faceFill)
            }
            Face.MONSTER -> {
                fill.color = 0xFFFFF1D6.toInt()
                c.drawPath(hornL, fill); c.drawPath(hornR, fill)
            }
            Face.BUNNY -> {
                for (s in intArrayOf(-1, 1)) {
                    c.save(); c.rotate(14f * s)
                    fill.color = mix(col, Color.BLACK, 0.08f)
                    c.drawOval(s * 0.18f - 0.21f, -1.78f, s * 0.18f + 0.21f, -0.5f, fill)
                    fill.color = 0xFFFFB3C9.toInt()
                    c.drawOval(s * 0.18f - 0.1f, -1.62f, s * 0.18f + 0.1f, -0.7f, fill)
                    c.restore()
                }
            }
            Face.BEAR -> {
                for (s in intArrayOf(-1, 1)) {
                    fill.color = mix(col, Color.BLACK, 0.15f); c.drawCircle(s * 0.66f, -0.7f, 0.3f, fill)
                    fill.color = mix(col, Color.WHITE, 0.45f); c.drawCircle(s * 0.66f, -0.7f, 0.15f, fill)
                }
            }
            Face.FROG -> {
                fill.color = mix(col, Color.BLACK, 0.06f)
                c.drawCircle(-0.42f, -0.74f, 0.33f, fill); c.drawCircle(0.42f, -0.74f, 0.33f, fill)
            }
            Face.PIG -> {
                fill.color = mix(col, Color.BLACK, 0.12f)
                c.drawPath(pigEarL, fill); c.drawPath(pigEarR, fill)
            }
            Face.CHICK -> {
                stroke.color = mix(col, Color.BLACK, 0.2f); stroke.alpha = 255; stroke.strokeWidth = 0.1f
                c.drawLine(0f, -0.9f, -0.16f, -1.24f, stroke)
                c.drawLine(0f, -0.9f, 0.02f, -1.3f, stroke)
                c.drawLine(0f, -0.9f, 0.18f, -1.22f, stroke)
            }
            Face.OWL -> {
                fill.color = mix(col, Color.BLACK, 0.18f)
                c.drawPath(owlTuftL, fill); c.drawPath(owlTuftR, fill)
            }
            Face.ALIEN -> {
                stroke.color = ink; stroke.alpha = 255; stroke.strokeWidth = 0.06f
                c.drawLine(-0.3f, -0.9f, -0.52f, -1.36f, stroke); c.drawLine(0.3f, -0.9f, 0.52f, -1.36f, stroke)
                fill.color = 0xFFB6FF3C.toInt()
                c.drawCircle(-0.52f, -1.36f, 0.11f, fill); c.drawCircle(0.52f, -1.36f, 0.11f, fill)
            }
            Face.ROBOT -> {
                stroke.color = ink; stroke.alpha = 255; stroke.strokeWidth = 0.07f
                c.drawLine(0f, -0.95f, 0f, -1.36f, stroke)
                fill.color = 0xFFFF4D4D.toInt(); c.drawCircle(0f, -1.38f, 0.12f, fill)
                fill.color = mix(col, Color.BLACK, 0.25f)
                c.drawRoundRect(-1.12f, -0.2f, -0.9f, 0.2f, 0.06f, 0.06f, fill)
                c.drawRoundRect(0.9f, -0.2f, 1.12f, 0.2f, 0.06f, 0.06f, fill)
            }
            Face.NEON -> {
                fill.color = col; fill.alpha = 70 + (40 * (0.5f + 0.5f * sin(time * 4f))).toInt()
                c.drawCircle(0f, 0f, 1.2f, fill)
                fill.alpha = 255
            }
            else -> {}
        }
    }

    /** Classic dot eyes (squint when hurt, line when blinking). */
    private fun dotEyes(c: Canvas, b: Blob, hurt: Boolean, y: Float = -0.02f, gap: Float = 0.3f, r: Float = 0.13f) {
        if (hurt) {
            c.save(); c.translate(0f, y + 0.02f)
            c.drawPath(squintL, faceStroke); c.drawPath(squintR, faceStroke)
            c.restore()
        } else if (b.blink < 0f) {
            c.drawLine(-gap - 0.12f, y, -gap + 0.1f, y, faceStroke)
            c.drawLine(gap - 0.1f, y, gap + 0.12f, y, faceStroke)
        } else {
            c.drawCircle(-gap, y, r, faceFill); c.drawCircle(gap, y, r, faceFill)
            c.drawCircle(-gap + r * 0.3f, y - r * 0.45f, r * 0.35f, white)
            c.drawCircle(gap + r * 0.3f, y - r * 0.45f, r * 0.35f, white)
        }
    }

    private fun cheeks(c: Canvas, y: Float = 0.18f) {
        c.drawOval(-0.68f, y - 0.06f, -0.44f, y + 0.06f, cheek)
        c.drawOval(0.44f, y - 0.06f, 0.68f, y + 0.06f, cheek)
    }

    /** Faces of the ad-unlocked skins. Unit coordinates, body radius = 1. */
    private fun drawFaceExtra(c: Canvas, b: Blob, face: Face, col: Int, hurt: Boolean) {
        val beak = 0xFFFF8A1F.toInt()
        when (face) {
            Face.BUNNY -> {
                dotEyes(c, b, hurt)
                fill.color = 0xFFFF7AA2.toInt(); c.drawOval(-0.08f, 0.08f, 0.08f, 0.17f, fill)
                if (hurt) c.drawCircle(0f, 0.28f, 0.08f, faceFill) else c.drawPath(catMouth, faceStroke)
                c.drawLine(-0.05f, 0.3f, -0.05f, 0.38f, whiteStroke); c.drawLine(0.05f, 0.3f, 0.05f, 0.38f, whiteStroke)
                cheeks(c)
            }
            Face.BEAR -> {
                dotEyes(c, b, hurt, -0.14f)
                fill.color = mix(col, Color.WHITE, 0.55f); c.drawOval(-0.28f, 0.0f, 0.28f, 0.42f, fill)
                c.drawOval(-0.1f, 0.06f, 0.1f, 0.18f, faceFill)
                if (hurt) c.drawCircle(0f, 0.3f, 0.06f, faceFill) else c.drawPath(pandaMouth, faceStroke)
                cheeks(c, 0.12f)
            }
            Face.FROG -> {
                for (s in intArrayOf(-1, 1)) {
                    val ex = s * 0.42f
                    c.drawCircle(ex, -0.74f, 0.21f, white)
                    if (hurt || b.blink < 0f) c.drawLine(ex - 0.14f, -0.74f, ex + 0.14f, -0.74f, faceStroke)
                    else { c.drawCircle(ex, -0.72f, 0.11f, faceFill); c.drawCircle(ex + 0.04f, -0.77f, 0.04f, white) }
                }
                if (hurt) c.drawOval(-0.14f, 0.14f, 0.14f, 0.34f, faceFill) else c.drawPath(frogMouth, faceStroke)
                cheeks(c, 0.06f)
            }
            Face.PIG -> {
                dotEyes(c, b, hurt, -0.2f, 0.32f, 0.11f)
                fill.color = mix(col, Color.WHITE, 0.4f); c.drawOval(-0.26f, -0.02f, 0.26f, 0.3f, fill)
                stroke.color = mix(col, Color.BLACK, 0.2f); stroke.alpha = 255; stroke.strokeWidth = 0.04f
                c.drawOval(-0.26f, -0.02f, 0.26f, 0.3f, stroke)
                c.drawOval(-0.13f, 0.08f, -0.04f, 0.22f, faceFill); c.drawOval(0.04f, 0.08f, 0.13f, 0.22f, faceFill)
                cheeks(c, 0.1f)
            }
            Face.CHICK -> {
                dotEyes(c, b, hurt, -0.08f)
                fill.color = beak
                c.drawPath(if (hurt) beakOpen else beakPath, fill)
                cheeks(c, 0.14f)
            }
            Face.PENGUIN -> {
                fill.color = Color.WHITE; fill.alpha = 235
                c.drawOval(-0.66f, -0.4f, 0.66f, 0.8f, fill); fill.alpha = 255
                dotEyes(c, b, hurt, -0.04f, 0.26f, 0.1f)
                fill.color = beak; c.drawPath(beakPath, fill)
                cheeks(c, 0.16f)
            }
            Face.OWL -> {
                for (s in intArrayOf(-1, 1)) {
                    val ex = s * 0.32f
                    fill.color = mix(col, Color.WHITE, 0.6f); c.drawCircle(ex, -0.1f, 0.3f, fill)
                    c.drawCircle(ex, -0.1f, 0.21f, white)
                    if (hurt || b.blink < 0f) c.drawLine(ex - 0.15f, -0.1f, ex + 0.15f, -0.1f, faceStroke)
                    else { c.drawCircle(ex, -0.08f, 0.13f, faceFill); c.drawCircle(ex + 0.04f, -0.13f, 0.045f, white) }
                }
                fill.color = beak; c.drawPath(owlBeak, fill)
            }
            Face.ALIEN -> {
                for (s in intArrayOf(-1, 1)) {
                    c.save(); c.translate(s * 0.32f, -0.06f); c.rotate(s * 22f)
                    if (hurt || b.blink < 0f) c.drawLine(-0.2f, 0f, 0.2f, 0f, faceStroke)
                    else { c.drawOval(-0.22f, -0.13f, 0.22f, 0.13f, faceFill); c.drawOval(-0.1f, -0.09f, 0.02f, -0.02f, white) }
                    c.restore()
                }
                stroke.color = ink; stroke.alpha = 255; stroke.strokeWidth = 0.06f
                c.drawCircle(0f, 0.32f, if (hurt) 0.09f else 0.05f, stroke)
            }
            Face.ROBOT -> {
                for (s in intArrayOf(-1, 1)) {
                    val ex = s * 0.32f
                    c.drawRoundRect(ex - 0.18f, -0.22f, ex + 0.18f, 0.1f, 0.06f, 0.06f, white)
                    c.drawRoundRect(ex - 0.18f, -0.22f, ex + 0.18f, 0.1f, 0.06f, 0.06f, faceStroke)
                    if (hurt || b.blink < 0f) c.drawLine(ex - 0.1f, -0.06f, ex + 0.1f, -0.06f, faceStroke)
                    else c.drawRect(ex - 0.07f, -0.13f, ex + 0.07f, 0.01f, faceFill)
                }
                c.drawRoundRect(-0.26f, 0.24f, 0.26f, 0.42f, 0.05f, 0.05f, faceFill)
                for (k in -1..1) c.drawLine(k * 0.11f, 0.27f, k * 0.11f, 0.39f, whiteStroke)
            }
            Face.NINJA -> {
                c.save(); c.clipPath(unitCircle)
                fill.color = ink; c.drawRect(-1f, -0.3f, 1f, 0.12f, fill)
                c.restore()
                fill.color = ink; c.drawPath(ninjaTail, fill)
                for (s in intArrayOf(-1, 1)) {
                    val ex = s * 0.3f
                    if (hurt || b.blink < 0f) c.drawLine(ex - 0.13f, -0.09f, ex + 0.13f, -0.09f, whiteStroke)
                    else { c.drawOval(ex - 0.15f, -0.17f, ex + 0.15f, -0.01f, white); c.drawCircle(ex, -0.09f, 0.055f, faceFill) }
                }
                cheeks(c, 0.26f)
            }
            Face.VAMPIRE -> {
                c.save(); c.clipPath(unitCircle)
                fill.color = 0xFF1E1230.toInt(); c.drawPath(vampHair, fill)
                c.restore()
                dotEyes(c, b, hurt, 0f)
                c.drawPath(grin, faceStroke)
                c.drawPath(fangL, white); c.drawPath(fangR, white)
                cheeks(c, 0.22f)
            }
            Face.COOL -> {
                c.drawRoundRect(-0.58f, -0.22f, -0.06f, 0.1f, 0.1f, 0.1f, faceFill)
                c.drawRoundRect(0.06f, -0.22f, 0.58f, 0.1f, 0.1f, 0.1f, faceFill)
                c.drawLine(-0.08f, -0.14f, 0.08f, -0.14f, faceStroke)
                c.drawLine(-0.46f, -0.14f, -0.36f, -0.02f, whiteStroke)
                c.drawLine(0.18f, -0.14f, 0.28f, -0.02f, whiteStroke)
                if (hurt) c.drawCircle(0f, 0.3f, 0.08f, faceFill) else c.drawPath(smirk, faceStroke)
                cheeks(c, 0.22f)
            }
            Face.KING -> {
                dotEyes(c, b, hurt, 0f)
                if (hurt) c.drawCircle(0f, 0.27f, 0.09f, faceFill) else c.drawPath(smile, faceStroke)
                cheeks(c, 0.2f)
                fill.color = 0xFFFFD23F.toInt(); c.drawPath(crown, fill)
                stroke.color = ink; stroke.alpha = 255; stroke.strokeWidth = 0.05f; c.drawPath(crown, stroke)
                fill.color = 0xFFFF4D6D.toInt(); c.drawCircle(0f, -0.76f, 0.07f, fill)
            }
            Face.STAR -> {
                if (hurt) { c.drawPath(squintL, faceStroke); c.drawPath(squintR, faceStroke) }
                else for (s in intArrayOf(-1, 1)) {
                    c.save(); c.translate(s * 0.3f, -0.04f)
                    val k = if (b.blink < 0f) 0.4f else 1f
                    c.scale(1f, k)
                    fill.color = 0xFFFFE45C.toInt(); c.drawPath(starEye, fill)
                    stroke.color = ink; stroke.alpha = 255; stroke.strokeWidth = 0.04f; c.drawPath(starEye, stroke)
                    c.restore()
                }
                c.drawArc(-0.16f, 0.08f, 0.16f, 0.4f, 0f, 180f, true, faceFill)
                fill.color = 0xFFFF7AA2.toInt(); c.drawArc(-0.09f, 0.22f, 0.09f, 0.38f, 0f, 180f, true, fill)
                cheeks(c, 0.18f)
            }
            Face.NEON -> {
                dotEyes(c, b, hurt)
                if (hurt) c.drawCircle(0f, 0.25f, 0.1f, faceFill) else c.drawPath(smile, faceStroke)
                cheeks(c)
            }
            else -> {}
        }
    }

    private fun drawFace(c: Canvas, b: Blob, face: Face, col: Int) {
        val hurt = b.ouch > 0f || abs(b.wob) > 0.14f
        when (face) {
            Face.BUNNY, Face.BEAR, Face.FROG, Face.PIG, Face.CHICK, Face.PENGUIN, Face.OWL, Face.ALIEN,
            Face.ROBOT, Face.NINJA, Face.VAMPIRE, Face.COOL, Face.KING, Face.STAR, Face.NEON ->
                drawFaceExtra(c, b, face, col, hurt)
            Face.CLASSIC, Face.CAT -> {
                if (hurt) {
                    c.drawPath(squintL, faceStroke); c.drawPath(squintR, faceStroke)
                } else if (b.blink < 0f) {
                    c.drawLine(-0.42f, -0.02f, -0.2f, -0.02f, faceStroke)
                    c.drawLine(0.2f, -0.02f, 0.42f, -0.02f, faceStroke)
                } else {
                    c.drawCircle(-0.3f, -0.02f, 0.13f, faceFill)
                    c.drawCircle(0.3f, -0.02f, 0.13f, faceFill)
                    c.drawCircle(-0.26f, -0.08f, 0.045f, white)
                    c.drawCircle(0.34f, -0.08f, 0.045f, white)
                }
                if (face == Face.CAT) {
                    c.drawLine(-0.45f, 0.12f, -0.95f, 0.04f, whisker); c.drawLine(-0.45f, 0.2f, -0.95f, 0.27f, whisker)
                    c.drawLine(0.45f, 0.12f, 0.95f, 0.04f, whisker); c.drawLine(0.45f, 0.2f, 0.95f, 0.27f, whisker)
                    fill.color = 0xFFFF7AA2.toInt(); c.drawPath(catNose, fill)
                    if (hurt) c.drawCircle(0f, 0.27f, 0.09f, faceFill) else c.drawPath(catMouth, faceStroke)
                } else {
                    if (hurt) c.drawCircle(0f, 0.25f, 0.1f, faceFill) else c.drawPath(smile, faceStroke)
                }
                c.drawOval(-0.68f, 0.12f, -0.44f, 0.24f, cheek)
                c.drawOval(0.44f, 0.12f, 0.68f, 0.24f, cheek)
            }
            Face.SLEEPY -> {
                if (hurt) {
                    c.drawPath(squintL, faceStroke); c.drawPath(squintR, faceStroke)
                    c.drawCircle(0f, 0.25f, 0.09f, faceFill)
                } else {
                    c.drawPath(sleepL, faceStroke); c.drawPath(sleepR, faceStroke)
                    c.drawPath(smile, faceStroke)
                }
                c.drawOval(-0.74f, 0.08f, -0.4f, 0.27f, cheek)
                c.drawOval(0.4f, 0.08f, 0.74f, 0.27f, cheek)
            }
            Face.PANDA -> {
                c.drawOval(-0.56f, -0.24f, -0.1f, 0.16f, faceFill)
                c.drawOval(0.1f, -0.24f, 0.56f, 0.16f, faceFill)
                if (hurt) {
                    c.drawPath(squintL, whiteStroke); c.drawPath(squintR, whiteStroke)
                } else if (b.blink < 0f) {
                    c.drawLine(-0.42f, -0.03f, -0.2f, -0.03f, whiteStroke)
                    c.drawLine(0.2f, -0.03f, 0.42f, -0.03f, whiteStroke)
                } else {
                    c.drawCircle(-0.3f, -0.03f, 0.1f, white); c.drawCircle(0.3f, -0.03f, 0.1f, white)
                    c.drawCircle(-0.28f, -0.02f, 0.055f, faceFill); c.drawCircle(0.32f, -0.02f, 0.055f, faceFill)
                }
                c.drawOval(-0.08f, 0.15f, 0.08f, 0.25f, faceFill)
                c.drawPath(pandaMouth, faceStroke)
            }
            Face.MONSTER -> {
                fill.color = 0xFFFFF1D6.toInt()
                c.drawPath(fangL, fill); c.drawPath(fangR, fill)
                c.drawPath(grin, faceStroke)
                if (b.blink < 0f) {
                    c.drawLine(-0.3f, -0.15f, 0.3f, -0.15f, faceStroke)
                } else {
                    c.drawCircle(0f, -0.15f, 0.34f, white)
                    c.drawCircle(0f, -0.15f, 0.34f, faceStroke)
                    val lx = sin(time * 0.7f + b.r) * 0.1f
                    val ly = cos(time * 0.9f + b.x * 0.01f) * 0.06f
                    c.drawCircle(lx, -0.15f + ly, if (hurt) 0.08f else 0.16f, faceFill)
                    c.drawCircle(lx + 0.05f, -0.2f + ly, 0.045f, white)
                }
            }
        }
    }

    /** Jagged lightning between chained jellies; re-randomised every frame so it flickers. */
    private fun drawBolts(c: Canvas) {
        for (b in bolts) {
            val k = 1f - b.t / 0.32f
            boltLine.reset()
            boltLine.moveTo(b.x1, b.y1)
            val dx = b.x2 - b.x1; val dy = b.y2 - b.y1
            val len = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
            val nx = -dy / len; val ny = dx / len
            val segs = 8
            var bx = 0f; var by = 0f
            for (s in 1 until segs) {
                val f = s / segs.toFloat()
                // bigger kinks in the middle, pinned at both jellies
                val off = (Random.nextFloat() - 0.5f) * 26 * dp * sin(f * 3.1416f)
                val px = b.x1 + dx * f + nx * off; val py = b.y1 + dy * f + ny * off
                boltLine.lineTo(px, py)
                if (s == segs / 2) { bx = px; by = py }
            }
            boltLine.lineTo(b.x2, b.y2)
            // a short fork that splits off the middle
            val side = if (Random.nextBoolean()) 1f else -1f
            boltLine.moveTo(bx, by)
            boltLine.lineTo(bx + dx * 0.15f + nx * side * 14 * dp, by + dy * 0.15f + ny * side * 14 * dp)
            boltLine.lineTo(bx + dx * 0.22f + nx * side * 26 * dp + (Random.nextFloat() - 0.5f) * 8 * dp,
                by + dy * 0.22f + ny * side * 26 * dp + (Random.nextFloat() - 0.5f) * 8 * dp)
            // three layers: wide soft glow, cyan body, white-hot core
            glowStroke.color = 0xFF2FB8FF.toInt(); glowStroke.alpha = (k * 70).toInt(); glowStroke.strokeWidth = 16 * dp
            c.drawPath(boltLine, glowStroke)
            glowStroke.color = b.color; glowStroke.alpha = (k * 200).toInt(); glowStroke.strokeWidth = 6 * dp
            c.drawPath(boltLine, glowStroke)
            glowStroke.color = Color.WHITE; glowStroke.alpha = (k * 255).toInt(); glowStroke.strokeWidth = 2.5f * dp
            c.drawPath(boltLine, glowStroke)
            // bright spark where it lands
            fill.color = Color.WHITE; fill.alpha = (k * 230).toInt()
            c.drawCircle(b.x2, b.y2, (5 + 6 * k) * dp, fill)
            fill.alpha = 255
        }
    }

    /** Tutorial: a cartoon hand that keeps tapping a jelly you can pop. */
    private fun drawHand(c: Canvas, t: Blob) {
        val ph = (time * 1.4f) % 1f
        val press = when {
            ph < 0.45f -> 0f
            ph < 0.55f -> (ph - 0.45f) / 0.1f
            ph < 0.7f -> 1f
            else -> 1f - (ph - 0.7f) / 0.3f
        }
        if (ph in 0.55f..0.95f) {
            val k = (ph - 0.55f) / 0.4f
            stroke.color = Color.WHITE; stroke.alpha = ((1f - k) * 220).toInt(); stroke.strokeWidth = 3 * dp
            c.drawCircle(t.x, t.y, t.r * (0.5f + k * 0.9f), stroke)
        }
        // The phone's own colour emoji 👆 (a real picture, matches each phone's style).
        val hand = "👆"
        handPaint.textAlign = Paint.Align.LEFT
        handPaint.textSize = max(64 * dp, t.r * 2.2f)
        handPaint.getTextBounds(hand, 0, hand.length, handBounds)
        val lift = (1f - press) * 18 * dp
        c.save()
        // fingertip (top-centre of the glyph) sits on the jelly's centre
        c.translate(t.x, t.y + lift)
        c.rotate(-12f)
        handPaint.alpha = 255
        c.drawText(hand, -handBounds.exactCenterX(), -handBounds.top.toFloat(), handPaint)
        c.restore()
    }

    private fun drawSettings(c: Canvas) {
        fill.color = 0xF21A0F30.toInt()
        c.drawRect(0f, 0f, W, H, fill)
        outlined(c, tr(R.string.settings), W / 2, safeTop + 70 * dp, 38 * dp, Color.WHITE, 1f)
        // which mode these settings belong to
        val tabNames = intArrayOf(R.string.play, R.string.zen)
        for (m in tabRects.indices) {
            val r = tabRects[m]
            val on = m == setMode
            val locked = settingsFrom == State.PAUSE && !on
            fill.color = if (on) palette[if (m == 0) 0 else 2] else 0x1AFFFFFF
            c.drawRoundRect(r, r.height() / 2, r.height() / 2, fill)
            outlined(c, tr(tabNames[m]), r.centerX(), r.centerY() + 7 * dp, 20 * dp,
                if (locked) 0x55FFFFFF else Color.WHITE, 1f, r.width() - 20 * dp)
        }
        val labels = intArrayOf(R.string.set_count, R.string.set_interval, R.string.set_speed)
        val sp = setSpeedQ / 4f
        val spText = (if (sp % 1f == 0f) sp.toInt().toString() else "%.2f".format(sp).trimEnd('0')) + "x"
        val values = arrayOf(setCount.toString(), tr(R.string.sec_fmt, setIntervalT / 10f), spText)
        val atMin = booleanArrayOf(setCount <= 1, setIntervalT <= 2, setSpeedQ <= 2)
        val atMax = booleanArrayOf(setCount >= 5, setIntervalT >= 30, setSpeedQ >= 10)
        for (i in stepRows.indices) {
            val r = stepRows[i]
            fill.color = 0x1AFFFFFF
            c.drawRoundRect(r, 22 * dp, 22 * dp, fill)
            val labelSize = min(17 * dp, r.height() * 0.2f)
            outlined(c, tr(labels[i]), r.centerX(), r.top + labelSize * 1.5f, labelSize, 0xCCFFFFFF.toInt(), 1f, r.width() - 40 * dp)
            val vy = stepY(r)
            val vs = min(38 * dp, r.height() * 0.38f) * (1f + stepFlash[i] * 1.2f)
            outlined(c, values[i], r.centerX(), vy + vs * 0.36f, vs, palette[1], 1f, r.width() * 0.5f)
            val br = min(26 * dp, r.height() * 0.28f)
            drawStepBtn(c, minusCenter(r), vy, br, false, atMin[i])
            drawStepBtn(c, plusCenter(r), vy, br, true, atMax[i])
        }
        val noteY = stepRows[2].bottom + 28 * dp
        outlined(c, tr(R.string.settings_note), W / 2, noteY, 14 * dp, 0xB3FFFFFF.toInt(), 1f, W - 40 * dp)
        // privacy links (Google Play / AdMob requirements), one per line
        val linkY = noteY + 34 * dp
        val pText = tr(R.string.privacy_policy)
        textFill.textSize = 15 * dp
        val pw = min(textFill.measureText(pText), W - 60 * dp)
        linkPrivacy.set(W / 2 - pw / 2 - 12 * dp, linkY - 22 * dp, W / 2 + pw / 2 + 12 * dp, linkY + 8 * dp)
        outlined(c, pText, W / 2, linkY, 15 * dp, palette[3], 1f, W - 60 * dp)
        if (ads.privacyOptionsRequired) {
            val aText = tr(R.string.ad_privacy)
            val aw = min(textFill.measureText(aText), W - 60 * dp)
            val ay = linkY + 30 * dp
            linkAdPrivacy.set(W / 2 - aw / 2 - 12 * dp, ay - 22 * dp, W / 2 + aw / 2 + 12 * dp, ay + 8 * dp)
            outlined(c, aText, W / 2, ay, 15 * dp, palette[3], 1f, W - 60 * dp)
        } else linkAdPrivacy.setEmpty()
        drawButton(c, btnReset)
        drawButton(c, btnBack)
    }

    private fun drawStepBtn(c: Canvas, x: Float, y: Float, r: Float, plus: Boolean, disabled: Boolean) {
        fill.color = if (disabled) 0x26FFFFFF else palette[if (plus) 2 else 0]
        c.drawCircle(x, y, r, fill)
        stroke.color = if (disabled) 0x66FFFFFF else Color.WHITE
        stroke.strokeWidth = r * 0.22f
        c.drawLine(x - r * 0.45f, y, x + r * 0.45f, y, stroke)
        if (plus) c.drawLine(x, y - r * 0.45f, x, y + r * 0.45f, stroke)
    }

    private fun drawLock(c: Canvas, x: Float, y: Float, s: Float) {
        stroke.color = Color.WHITE; stroke.alpha = 255; stroke.strokeWidth = s * 0.28f
        c.drawArc(x - s * 0.55f, y - s * 1.15f, x + s * 0.55f, y + s * 0.05f, 180f, 180f, false, stroke)
        fill.color = Color.WHITE
        rect.set(x - s * 0.85f, y - s * 0.4f, x + s * 0.85f, y + s * 0.85f)
        c.drawRoundRect(rect, s * 0.2f, s * 0.2f, fill)
    }

    private fun drawSkins(c: Canvas) {
        fill.color = 0xF21A0F30.toInt()
        c.drawRect(0f, 0f, W, H, fill)
        outlined(c, tr(R.string.skins_title), W / 2, safeTop + 66 * dp, 36 * dp, Color.WHITE, 1f)
        val pageAds = skins.getOrNull(skinPage * cards.size)?.ads ?: 0
        val sub = if (pageAds == 0) tr(R.string.popped_total, totalPopped) else tr(R.string.ads_each, pageAds)
        outlined(c, sub, W / 2, safeTop + 100 * dp, 16 * dp, palette[1], 1f, W - 32 * dp)
        for (j in cards.indices) {
            val i = skinPage * cards.size + j
            if (i >= skins.size) break
            val r = cards[j]; val sk = skins[i]
            val unlocked = isUnlocked(i)
            val sel = i == skin
            fill.color = if (sel) 0x33FFD23F else 0x1AFFFFFF
            c.drawRoundRect(r, 22 * dp, 22 * dp, fill)
            if (sel) {
                stroke.color = palette[1]; stroke.alpha = 255; stroke.strokeWidth = 3 * dp
                c.drawRoundRect(r, 22 * dp, 22 * dp, stroke)
            }
            val p = previews.getOrNull(j) ?: continue
            drawBlob(c, p, i)
            if (!unlocked) {
                // light dim so the face stays visible, lock badge in the corner
                fill.color = 0x4D190E2E
                c.drawCircle(p.x, p.y - p.r * 0.1f, p.r * 1.3f, fill)
                val bx = p.x + p.r * 0.85f; val by = p.y + p.r * 0.8f
                fill.color = 0xFF3A2560.toInt()
                c.drawCircle(bx, by, p.r * 0.42f, fill)
                drawLock(c, bx, by + p.r * 0.06f, p.r * 0.2f)
            }
            val nameY = r.top + r.height() * 0.8f
            outlined(c, tr(sk.nameRes), r.centerX(), nameY, 18 * dp, Color.WHITE, 1f, r.width() - 16 * dp)
            val (status, col) = when {
                sel -> tr(R.string.selected) to palette[1]
                unlocked -> tr(R.string.tap_to_use) to 0xB3FFFFFF.toInt()
                sk.ads > 0 -> tr(R.string.watch_ad_n, adsWatched(i), sk.ads) to 0xFF7DF9FF.toInt()
                else -> tr(R.string.unlock_at, sk.cost) to 0xCCFFFFFF.toInt()
            }
            outlined(c, status, r.centerX(), r.top + r.height() * 0.93f, 13 * dp, col, 1f, r.width() - 16 * dp)
        }
        // page dots
        val pages = (skins.size + cards.size - 1) / cards.size
        val dotY = H - 104 * dp
        for (k in 0 until pages) {
            fill.color = if (k == skinPage) palette[1] else 0x55FFFFFF
            c.drawCircle(W / 2 + (k - (pages - 1) / 2f) * 18 * dp, dotY, if (k == skinPage) 5 * dp else 4 * dp, fill)
        }
        if (skinPage > 0) drawButton(c, btnPrev, size = 34 * dp)
        if (skinPage < pages - 1) drawButton(c, btnNext, size = 34 * dp)
        drawButton(c, btnBack)
        if (toastT > 0f) {
            val a = min(1f, toastT * 3f)
            val ty = H * 0.5f
            fill.color = 0xE6000000.toInt(); fill.alpha = (a * 220).toInt()
            rect.set(24 * dp, ty - 34 * dp, W - 24 * dp, ty + 34 * dp)
            c.drawRoundRect(rect, 34 * dp, 34 * dp, fill)
            fill.alpha = 255
            outlined(c, toastText, W / 2, ty + 7 * dp, 20 * dp, Color.WHITE, a, W - 64 * dp)
        }
    }

    private fun drawEffects(c: Canvas) {
        for (r in rings) {
            val k = r.t / r.life
            stroke.color = r.color; stroke.alpha = ((1f - k) * 220).toInt()
            stroke.strokeWidth = r.width * (1f - k) + 1f
            c.drawCircle(r.x, r.y, r.maxR * (0.4f + 0.6f * easeOut(k)), stroke)
        }
        for (p in particles) {
            val k = 1f - p.t / p.life
            fill.color = p.color; fill.alpha = (min(1f, k * 2f) * 255).toInt()
            c.drawCircle(p.x, p.y, p.size * (0.4f + 0.6f * k), fill)
        }
        for (t in texts) {
            val k = t.t / t.life
            val pop = if (t.t < 0.12f) 0.6f + 0.4f * (t.t / 0.12f) * 1.15f else 1f
            val alpha = if (k > 0.7f) (1f - (k - 0.7f) / 0.3f) else 1f
            textFill.textSize = t.size * pop
            val half = textFill.measureText(t.text) / 2 + 8 * dp
            val x = if (half * 2 >= W) W / 2 else t.x.coerceIn(half, W - half)
            outlined(c, t.text, x, t.y, t.size * pop, t.color, alpha)
        }
    }

    private fun drawHud(c: Canvas) {
        val top = safeTop + 16 * dp
        textFill.textAlign = Paint.Align.LEFT; textStroke.textAlign = Paint.Align.LEFT
        val label = when { zen -> tr(R.string.zen); daily -> tr(R.string.daily_n, dailyNumber().toInt()); else -> tr(R.string.score) }
        outlined(c, label, 20 * dp, top + 14 * dp, 14 * dp, 0xCCFFFFFF.toInt(), 1f)
        outlined(c, if (zen) tr(R.string.popped_n, popped) else shownScore.toInt().toString(), 20 * dp, top + 50 * dp, 36 * dp, Color.WHITE, 1f)
        if (daily && todayBest > 0) outlined(c, tr(R.string.today_n, todayBest), 20 * dp, top + 72 * dp, 13 * dp, 0x99FFFFFF.toInt(), 1f)
        else if (!zen && !daily && best > 0) outlined(c, tr(R.string.best_n, best), 20 * dp, top + 72 * dp, 13 * dp, 0x99FFFFFF.toInt(), 1f)
        textFill.textAlign = Paint.Align.CENTER; textStroke.textAlign = Paint.Align.CENTER

        // daily countdown
        var comboY = top + 40 * dp
        if (daily) {
            val s = kotlin.math.ceil(timeLeft).toInt()
            val urgent = timeLeft < 10f && state == State.PLAY
            val k = if (urgent) 1f + max(0f, 0.25f - (timeLeft - kotlin.math.floor(timeLeft))) * 0.6f else 1f
            outlined(c, "%d:%02d".format(s / 60, s % 60), W / 2, top + 42 * dp, 34 * dp * k,
                if (urgent) palette[0] else Color.WHITE, 1f)
            comboY = top + 84 * dp
        }

        // combo meter
        val left = 2f - (time - lastPop)
        if (combo >= 2 && left > 0f) {
            outlined(c, "x$combo", W / 2, comboY, 30 * dp, palette[1], 1f)
            fill.color = palette[1]
            val bw = 70 * dp * (left / 2f)
            rect.set(W / 2 - bw / 2, comboY + 10 * dp, W / 2 + bw / 2, comboY + 15 * dp)
            c.drawRoundRect(rect, 3 * dp, 3 * dp, fill)
        }

        // pause button
        val cx = W - 34 * dp; val cy = safeTop + 40 * dp
        fill.color = 0x33FFFFFF
        c.drawCircle(cx, cy, 22 * dp, fill)
        fill.color = Color.WHITE
        rect.set(cx - 7 * dp, cy - 8 * dp, cx - 2.5f * dp, cy + 8 * dp); c.drawRoundRect(rect, 2 * dp, 2 * dp, fill)
        rect.set(cx + 2.5f * dp, cy - 8 * dp, cx + 7 * dp, cy + 8 * dp); c.drawRoundRect(rect, 2 * dp, 2 * dp, fill)
    }

    private fun drawMenu(c: Canvas) {
        fill.color = 0x66190E2E
        c.drawRect(0f, 0f, W, H, fill)
        val title = "JELLY POP"
        val size = min(W / 6.2f, 72 * dp)
        textFill.textSize = size
        val total = textFill.measureText(title)
        var x = W / 2 - total / 2
        val baseY = H * 0.3f
        for ((i, ch) in title.withIndex()) {
            val s = ch.toString()
            val w = textFill.measureText(s)
            if (ch != ' ') {
                val bob = sin(time * 3f + i * 0.6f) * 7 * dp
                c.save()
                c.translate(x + w / 2, baseY + bob)
                c.scale(1f + sin(time * 3f + i * 0.6f) * 0.05f, 1f - sin(time * 3f + i * 0.6f) * 0.05f)
                outlined(c, s, 0f, 0f, size, palette[i % palette.size], 1f)
                c.restore()
            }
            x += w
        }
        outlined(c, tr(R.string.tagline), W / 2, baseY + 40 * dp, 16 * dp, 0xDDFFFFFF.toInt(), 1f)
        val st = streak(); val tb = dailyBest()
        val info = listOfNotNull(
            if (tb > 0) tr(R.string.daily_today_n, tb) else tr(R.string.daily_new),
            if (st > 0) tr(R.string.streak_short_n, st) else null
        ).joinToString("  ·  ")
        val infoSize = min(15 * dp, btnDaily.h * 0.27f)
        outlined(c, info, W / 2, btnDaily.cy + btnDaily.h * 0.725f + infoSize * 0.35f + 2 * dp, infoSize, palette[1], 1f)
        if (best > 0) outlined(c, tr(R.string.best_n, best), W / 2, safeTop + 40 * dp, 18 * dp, palette[1], 1f)
        drawButton(c, btnPlay)
        drawButton(c, btnDaily, tr(R.string.daily_n, dailyNumber().toInt()))
        drawButton(c, btnZen)
        drawButton(c, btnSkins)
        drawButton(c, btnSettings)
        val small = min(16 * dp, btnSound.h * 0.36f)
        drawButton(c, btnSound, tr(if (sounds.enabled) R.string.sound_on else R.string.sound_off), small)
        drawButton(c, btnMusic, tr(if (sounds.music.enabled) R.string.music_on else R.string.music_off), small)
        drawButton(c, btnVibe, tr(if (hapticsOn) R.string.vibe_on else R.string.vibe_off), small)
        val lang = prefs.getString("lang", "") ?: ""
        drawButton(c, btnLang, tr(R.string.lang_label, if (lang.isEmpty()) tr(R.string.lang_auto) else lang.uppercase()), small)
        // privacy policy link under the last button row
        val pText = tr(R.string.privacy_policy)
        val py = min(btnVibe.cy + btnVibe.h / 2 + 30 * dp, H - 14 * dp)
        textFill.textSize = 15 * dp
        val pw = min(textFill.measureText(pText), W - 60 * dp)
        menuPrivacy.set(W / 2 - pw / 2 - 14 * dp, py - 24 * dp, W / 2 + pw / 2 + 14 * dp, py + 10 * dp)
        outlined(c, pText, W / 2, py, 15 * dp, palette[3], 1f, W - 60 * dp)
    }

    private fun drawPause(c: Canvas) {
        fill.color = 0xB3190E2E.toInt()
        c.drawRect(0f, 0f, W, H, fill)
        outlined(c, tr(R.string.paused), W / 2, H * 0.36f, 52 * dp, Color.WHITE, 1f)
        btnMenu.cy = btnResume.cy + btnResume.h * 2.6f
        drawButton(c, btnResume)
        drawButton(c, btnPauseSettings)
        drawButton(c, btnMenu)
    }

    private fun drawOver(c: Canvas) {
        val k = min(1f, overT / 0.4f)
        fill.color = Color.argb((170 * k).toInt(), 25, 14, 46)
        c.drawRect(0f, 0f, W, H, fill)
        val drop = (1f - easeOut(k)) * 60 * dp
        outlined(c, tr(if (timeUp) R.string.times_up else R.string.jar_full), W / 2, H * 0.28f - drop, 50 * dp,
            if (timeUp) palette[1] else palette[0], k)
        outlined(c, if (daily) tr(R.string.daily_n, dailyNumber().toInt()) else tr(R.string.score), W / 2, H * 0.37f, 16 * dp, 0xCCFFFFFF.toInt(), k)
        outlined(c, score.toString(), W / 2, H * 0.37f + 56 * dp, 60 * dp, Color.WHITE, k)
        if (newBest) {
            val s = 1f + sin(time * 6f) * 0.06f
            outlined(c, tr(if (daily) R.string.new_today_best else R.string.new_best), W / 2, H * 0.37f + 92 * dp, 22 * dp * s, palette[1], k)
        } else {
            outlined(c, if (daily) tr(R.string.today_best_n, todayBest) else tr(R.string.best_n, best), W / 2, H * 0.37f + 92 * dp, 18 * dp, 0xCCFFFFFF.toInt(), k)
        }
        if (daily) {
            outlined(c, tr(R.string.streak_n, streak()), W / 2, H * 0.37f + 122 * dp, 18 * dp, palette[5], k)
        }
        if (daily && overT > 0.7f) {
            val y = btnRetry.cy + btnRetry.h * 1.3f + btnMenu.h / 2 + 34 * dp
            outlined(c, tr(R.string.same_for_everyone), W / 2, y, 14 * dp, 0xCCFFFFFF.toInt(), 1f)
            outlined(c, nextDailyIn(), W / 2, y + 22 * dp, 14 * dp, palette[1], 1f)
        }
        if (overT > 0.7f) { drawButton(c, btnRetry); drawButton(c, btnMenu.also { it.cy = btnRetry.cy + btnRetry.h * 1.3f }) }
        else btnMenu.cy = H * 0.5f + btnMenu.h * 1.3f
    }

    private fun drawButton(c: Canvas, b: Btn, label: String = b.label, size: Float = min(26 * dp, b.h * 0.42f)) {
        val down = pressed === b
        val s = if (down) 0.94f else 1f + sin(time * 2.5f) * 0.012f
        val w = b.w * s; val h = b.h * s
        val y = b.cy + if (down) 3 * dp else 0f
        // base / shadow
        fill.color = if (b.color == 0x33FFFFFF) 0x33000000 else mix(b.color, Color.BLACK, 0.35f)
        rect.set(b.cx - w / 2, y - h / 2 + 5 * dp, b.cx + w / 2, y + h / 2 + 5 * dp)
        if (!down) c.drawRoundRect(rect, h / 2, h / 2, fill)
        fill.color = b.color
        rect.set(b.cx - w / 2, y - h / 2, b.cx + w / 2, y + h / 2)
        c.drawRoundRect(rect, h / 2, h / 2, fill)
        fill.color = 0x40FFFFFF
        rect.set(b.cx - w / 2 + h * 0.3f, y - h / 2 + h * 0.12f, b.cx + w / 2 - h * 0.3f, y - h * 0.08f)
        c.drawRoundRect(rect, h / 4, h / 4, fill)
        textFill.textSize = size
        val fit = min(1f, (w - h * 0.6f) / max(1f, textFill.measureText(label)))
        outlined(c, label, b.cx, y + size * fit * 0.36f, size * fit, Color.WHITE, 1f)
    }

    /**
     * Debug-only helper (started with: am start ... --ez export_art true): draws the Google Play
     * icon (512x512) and feature graphic (1024x500) with the game's own jelly art, as PNG files.
     */
    fun exportStoreArt(dir: java.io.File): List<java.io.File> {
        fun jelly(c: Canvas, x: Float, y: Float, r: Float, color: Int, sk: Int) {
            val b = Blob(x, y, r, color, false); b.blink = 2f
            drawBlob(c, b, sk)
        }
        fun save(bmp: android.graphics.Bitmap, name: String): java.io.File {
            val f = java.io.File(dir, name)
            f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            return f
        }
        val out = ArrayList<java.io.File>()

        // ---- icon 512x512 (Play adds the rounded mask itself) ----
        val icon = android.graphics.Bitmap.createBitmap(512, 512, android.graphics.Bitmap.Config.ARGB_8888)
        Canvas(icon).let { c ->
            c.drawRect(0f, 0f, 512f, 512f, Paint().apply {
                shader = RadialGradient(256f, 190f, 430f,
                    intArrayOf(0xFFFF9CC0.toInt(), 0xFFFF5C9E.toInt(), 0xFFD93A7C.toInt()),
                    floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            })
            jelly(c, 256f, 262f, 158f, 2, 0)   // big mint jelly
            jelly(c, 102f, 418f, 78f, 1, 0)    // lemon
            jelly(c, 414f, 420f, 74f, 3, 0)    // blueberry
        }
        out += save(icon, "play_icon_512.png")

        // ---- feature graphic 1024x500 ----
        val fw = 1024f; val fh = 500f
        val feat = android.graphics.Bitmap.createBitmap(1024, 500, android.graphics.Bitmap.Config.ARGB_8888)
        Canvas(feat).let { c ->
            c.drawRect(0f, 0f, fw, fh, Paint().apply {
                shader = LinearGradient(0f, 0f, 0f, fh,
                    intArrayOf(0xFF2B1B4A.toInt(), 0xFF4A1F5C.toInt(), 0xFF7A2E6B.toInt()), null, Shader.TileMode.CLAMP)
            })
            // soft bokeh
            fill.color = Color.WHITE
            for ((bx, by, br) in listOf(Triple(120f, 90f, 70f), Triple(880f, 70f, 90f), Triple(520f, 40f, 50f), Triple(960f, 260f, 40f))) {
                fill.alpha = 18; c.drawCircle(bx, by, br, fill)
            }
            fill.alpha = 255
            // a happy pile of different skins along the bottom
            val pile = listOf(
                Triple(0, 0, 70f), Triple(1, 1, 64f), Triple(5, 4, 66f), Triple(6, 3, 72f), Triple(17, 5, 70f),
                Triple(7, 2, 66f), Triple(12, 4, 64f), Triple(18, 1, 70f), Triple(16, 3, 66f), Triple(2, 0, 68f)
            )
            for ((k, p) in pile.withIndex()) {
                val (sk, col, r) = p
                val x = 60f + k * (fw - 120f) / (pile.size - 1)
                val y = fh - 40f - (if (k % 2 == 0) 0f else 46f)
                jelly(c, x, y, r, col, sk)
            }
            // title, letter by letter in the jelly colours
            val title = "JELLY POP"
            val size = 132f
            textFill.textSize = size
            var x = fw / 2 - textFill.measureText(title) / 2
            for ((i, ch) in title.withIndex()) {
                val w = textFill.measureText(ch.toString())
                if (ch != ' ') {
                    c.save(); c.translate(x + w / 2, 190f + (if (i % 2 == 0) -6f else 6f))
                    outlined(c, ch.toString(), 0f, 0f, size, palette[i % palette.size], 1f, 10000f)
                    c.restore()
                }
                x += w
            }
        }
        out += save(feat, "play_feature_1024x500.png")
        return out
    }

    private fun outlined(c: Canvas, s: String, x: Float, y: Float, sizeIn: Float, color: Int, alpha: Float, maxW: Float = 0f) {
        // Shrink anything that would run off screen (long Russian/Azerbaijani words).
        textFill.textSize = sizeIn
        val avail = when {
            maxW > 0f -> maxW
            textFill.textAlign == Paint.Align.LEFT -> W - x - 70 * dp
            else -> W - 24 * dp
        }
        val tw = textFill.measureText(s)
        val size = if (W > 0f && tw > avail && avail > 0f) sizeIn * avail / tw else sizeIn
        val a = (alpha.coerceIn(0f, 1f) * 255).toInt()
        textStroke.textSize = size; textStroke.strokeWidth = size * 0.16f; textStroke.alpha = a
        textFill.textSize = size; textFill.color = color; textFill.alpha = (Color.alpha(color) * alpha.coerceIn(0f, 1f)).toInt()
        c.drawText(s, x, y, textStroke)
        c.drawText(s, x, y, textFill)
    }

    private fun easeOut(k: Float) = 1f - (1f - k) * (1f - k) * (1f - k)

    private fun mix(a: Int, b: Int, t: Float): Int = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
    )
}
