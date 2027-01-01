package com.example.data

import com.example.R

enum class TvPerformanceProfile(val id: String, val label: String, val description: String, val fpsLimit: Int) {
    SLOW("slow", "Low-Power TV", "30 FPS, reduced detail & no blur for older TV boxes", 30),
    STANDARD("standard", "Balanced TV", "60 FPS, full neon glow & motion trails", 60),
    HIGH("high", "Performance (Max Hz)", "Max display frame rate, full density & smooth trails", 0),
}

enum class DrawingEngine(val id: String, val label: String, val description: String) {
    COMPOSE_CANVAS("compose", "Compose Canvas", "Standard Android Skia / HWUI renderer"),
    GLES2("gles2", "OpenGL ES 2.0 (GLES2)", "Lightweight GLSL ES 1.00 pipeline similar to Godot 3.6 GLES2"),
    GLES3("gles3", "OpenGL ES 3.0 (GLES3)", "Modern GLSL ES 3.00 pipeline similar to Godot 4 (auto-fallback to ES 2.0)"),
    SURFACE_HARDWARE("surface", "Direct SurfaceView", "Dedicated thread hardware canvas bypassing Compose redraws");

    companion object {
        fun fromId(id: String?): DrawingEngine =
            entries.firstOrNull { it.id == id } ?: COMPOSE_CANVAS
    }
}

enum class VideoDecoderMode(val id: String, val label: String, val description: String) {
    HARDWARE_SURFACE("hw_surface", "Hardware Direct (SurfaceView)", "Zero-copy MediaCodec straight to hardware overlay — fastest on TV"),
    HARDWARE_TEXTURE("hw_texture", "Hardware Texture (TextureView)", "GPU MediaCodec texture with live video-matched bar colors"),
    AUTO_COMPAT("auto_compat", "Auto Compatibility", "Hardware-first decoding with software fallback for tricky clips");

    companion object {
        fun fromId(id: String?): VideoDecoderMode =
            entries.firstOrNull { it.id == id } ?: HARDWARE_TEXTURE
    }
}

enum class VisualThemeType(val id: String, val displayName: String, val shortDesc: String) {
    VIDEO_DANCERS("video_dancers", "Video Dancers", "Portrait looping video & GIF dancers with reactive EQ"),
    AI_THEME("ai_theme", "AI Visualizer", "Generative club scenes powered by AI"),
    MINIMAL("minimal", "Minimal Pulse", "Mirrored linear waveform & kick spikes"),
    STROBE("strobe", "Strobe Flash", "Shutter blinds, crosshair pulse & EQ grid"),
    CYBER("cyber", "Cyber Rave", "Outrun horizon sun & scrolling 3D grid"),
    LIQUID("liquid", "Liquid Plasma", "Organic radial-gradient harmonic orb"),
    SILHOUETTE("silhouette", "Silhouette Club", "Hue-shifting backlight & dancing crowd");

    companion object {
        val SWIPE_ORDER = listOf(
            VIDEO_DANCERS,
            AI_THEME,
            MINIMAL,
            STROBE,
            CYBER,
            LIQUID,
            SILHOUETTE
        )

        fun fromId(id: String?): VisualThemeType = when (id) {
            "tm_dancers", "video_dancers", "dancer", "duo" -> VIDEO_DANCERS
            "ai_theme" -> AI_THEME
            "minimal" -> MINIMAL
            "strobe" -> STROBE
            "cyber" -> CYBER
            "liquid" -> LIQUID
            "silhouette" -> SILHOUETTE
            else -> VIDEO_DANCERS
        }
    }
}

enum class AIThemeGeometry(val id: String, val label: String) {
    TUNNEL("tunnel", "Tunnel"),
    PARTICLES_ORBIT("particles_orbit", "Orbit Particles"),
    WAVEFORM_MESH("waveform_mesh", "Waveform Mesh"),
    MANDALA_FRACTAL("mandala_fractal", "Mandala Fractal"),
    MATRIX_CASCADE("matrix_cascade", "Matrix Cascade"),
    AURORA_WAVES("aurora_waves", "Aurora Waves"),
    PLASMA_BLOBS("plasma_blobs", "Plasma Blobs"),
    EQUALIZER_PILLARS("equalizer_pillars", "EQ Pillars"),
    SOUND_RINGS("sound_rings", "Sound Rings");

    companion object {
        fun fromId(id: String?): AIThemeGeometry =
            entries.firstOrNull { it.id == id } ?: TUNNEL
    }
}

data class AIThemeConfig(
    val id: String,
    val name: String,
    val prompt: String,
    val description: String,
    val backgroundColor: String = "#04020a",
    val palette: List<String> = listOf("#00f0ff", "#ff007f", "#7928ca", "#00ff88", "#ffe600"),
    val geometry: AIThemeGeometry = AIThemeGeometry.TUNNEL,
    val particleShape: String = "star",
    val elementCount: Int = 64,
    val speed: Float = 1.4f,
    val trailPersistence: Float = 0.35f,
    val glowIntensity: Float = 0.85f,
    val symmetry: Int = 6,
    val bassReaction: String = "expand",
    val beatReaction: String = "pulse_particles",
    val kickReaction: String = "camera_shake",
    val trebleReaction: String = "sparkle",
    val blendMode: String = "lighter",
    val wireframe: Boolean = true,
    val lineThickness: Float = 2f,
    val audioScale: Float = 1.6f,
    val createdAt: Long = System.currentTimeMillis(),
    val isLiked: Boolean = false,
)

val DEFAULT_AI_THEME = AIThemeConfig(
    id = "builtin_ai_odyssey",
    name = "Cosmic Neon Odyssey",
    prompt = "Hyper-dimensional neon wormhole with sound-reactive twisting tentacles, holographic plasma rings, and ultraviolet stardust",
    description = "Deep cosmic hyperspace portal warping through neon geometry with reactive bass gravity and kaleidoscopic stardust.",
    backgroundColor = "#04020a",
    palette = listOf("#00f0ff", "#ff007f", "#7928ca", "#00ff88", "#ffe600"),
    geometry = AIThemeGeometry.TUNNEL,
    particleShape = "star",
    elementCount = 64,
    speed = 1.4f,
    trailPersistence = 0.35f,
    glowIntensity = 0.85f,
    symmetry = 6,
    bassReaction = "expand",
    beatReaction = "pulse_particles",
    kickReaction = "camera_shake",
    trebleReaction = "sparkle",
    blendMode = "lighter",
    wireframe = true,
    lineThickness = 2f,
    audioScale = 1.6f,
    createdAt = 1700000000000L,
    isLiked = true,
)

val SAMPLE_AI_PROMPTS = listOf(
    "Hyper-dimensional neon wormhole with sound-reactive twisting tentacles, holographic plasma rings, and ultraviolet stardust",
    "80s Outrun synthwave sunset grid with glowing wireframe mountains and neon horizon sun pumping to bass kicks",
    "Deep ocean bioluminescent jellyfish and electric coral pulsing with golden ambient frequencies",
    "Sacred geometry mandala kaleidoscope with spinning golden fractals and kaleidoscopic stardust",
    "Cyberpunk digital matrix rain storm with glowing glyphs and electric purple lightning",
    "Acid techno laser labyrinth with high-frequency strobe pillars and emerald mirrors",
    "Interstellar black hole accretion disk with sound-reactive gravitational lensing and plasma flares",
)

enum class StrobeTriggerMode(val id: String, val label: String) {
    BASS_BPM("bass_bpm", "Bass / BPM Sync"),
    MANUAL_SPEED("manual_speed", "Manual Speed");

    companion object {
        fun fromId(id: String?): StrobeTriggerMode = when (id) {
            "manual_speed", "speed_meter" -> MANUAL_SPEED
            else -> BASS_BPM
        }
    }
}

enum class StrobeStyle(val id: String, val label: String) {
    FLASH("flash", "Flash Light"),
    LIGHTNING("lightning", "Lightning");

    companion object {
        fun fromId(id: String?): StrobeStyle = when (id) {
            "lightning" -> LIGHTNING
            else -> FLASH
        }
    }
}

enum class AudioSourceType(val id: String, val label: String) {
    NONE("none", "Autonomous"),
    SYSTEM_AUDIO("system_audio", "Device Sound (No Mic)"),
    MIC("mic", "Microphone"),
    DEVICE("device", "Device Mic Raw"),
    FILE("file", "Track / File");

    companion object {
        fun fromId(id: String?): AudioSourceType =
            entries.firstOrNull { it.id == id } ?: NONE
    }
}

data class MusicFeatures(
    val bass: Float = 0f,
    val mid: Float = 0f,
    val high: Float = 0f,
    val energy: Float = 0f,
    val rawBass: Float = 0f,
    val rawMid: Float = 0f,
    val rawHigh: Float = 0f,
    val isBeat: Boolean = false,
    val beatPulse: Float = 0f,
    val isKick: Boolean = false,
    val kickPulse: Float = 0f,
    val beatCount: Int = 0,
    val bpm: Int = 128,
    val isQuiet: Boolean = false,
    val isAutoFallback: Boolean = false,
    val frequencyData: FloatArray = FloatArray(128),
    val timeDomainData: FloatArray = FloatArray(128),
)

enum class BeatCadence(val id: String, val label: String, val shortLabel: String) {
    EVERY_BEAT("every_beat", "Every Beat (1/1)", "1/1"),
    EVERY_OTHER_BEAT("every_other_beat", "Half-Time (1/2)", "1/2"),
    QUARTER_BEAT("quarter_beat", "Quarter Pulse (1/4)", "1/4"),
    SOFT_BREATH("soft_breath", "Soft Breath", "BREATH");

    companion object {
        fun fromId(id: String?): BeatCadence =
            entries.firstOrNull { it.id == id } ?: EVERY_BEAT
    }
}

enum class BeatColorMode(val id: String, val label: String) {
    CYCLE("cycle", "Cycle"),
    RANDOM("random", "Random");

    companion object {
        fun fromId(id: String?): BeatColorMode =
            entries.firstOrNull { it.id == id } ?: CYCLE
    }
}

enum class BeatBreathStyle(val id: String, val label: String) {
    BREATH("breath", "Breath"),
    PULSE("pulse", "Pulse"),
    GLOW_AURA("glow_aura", "Glow Aura"),
    VIGNETTE("vignette", "Vignette");

    companion object {
        fun fromId(id: String?): BeatBreathStyle =
            entries.firstOrNull { it.id == id } ?: BREATH
    }
}

data class BeatRhythmConfig(
    val enabled: Boolean = true,
    val cadence: BeatCadence = BeatCadence.EVERY_BEAT,
    val colorMode: BeatColorMode = BeatColorMode.CYCLE,
    val intensity: Float = 0.65f,
    val style: BeatBreathStyle = BeatBreathStyle.BREATH,
    val showBpmHud: Boolean = true,
)

enum class VisualizerBarsStyle(val id: String, val label: String) {
    SPECTRUM("spectrum", "Spectrum"),
    MIRRORED("mirrored", "Mirrored"),
    WAVEFORM("waveform", "Waveform"),
    GLOW_PILLARS("glow_pillars", "Glow Pillars");

    companion object {
        fun fromId(id: String?): VisualizerBarsStyle =
            entries.firstOrNull { it.id == id } ?: SPECTRUM
    }
}

data class TMDancersConfig(
    val tileCount: Int = 3,
    val fitMode: String = "fit", // "fit" | "fill"
    val playMode: String = "loop", // "loop" | "random"
    val assignedClipIds: List<String> = listOf(
        "builtin-dancer-ballroom",
        "builtin-dancer-back-tattoo",
        "builtin-dancer-neon-line"
    ),
    val showVisualizerBars: Boolean = true,
    val visualizerBarsStyle: VisualizerBarsStyle = VisualizerBarsStyle.MIRRORED,
    val visualizerBarsLayer: String = "front", // "front" | "behind"
    val tileGapDp: Int = 20,
)

data class LyricLine(
    val timeSec: Float,
    val text: String,
)

enum class LyricFont(val displayName: String) {
    OUTFIT("Outfit"),
    SYNE("Syne"),
    JETBRAINS_MONO("JetBrains Mono"),
    OSWALD("Oswald"),
    ORBITRON("Orbitron"),
    CINZEL("Cinzel");

    companion object {
        fun fromName(name: String?): LyricFont =
            entries.firstOrNull { it.displayName == name || it.name == name } ?: OUTFIT
    }
}

enum class LyricEffect(val id: String, val label: String) {
    RANDOM("random", "Random"),
    NEON("neon", "Neon"),
    FIRE("fire", "Fire"),
    GLASS("glass", "Glass"),
    FROZEN("frozen", "Frozen"),
    SMOKE("smoke", "Smoke"),
    GLITCH("glitch", "Glitch"),
    HOLOGRAM("hologram", "Hologram"),
    CHROME("chrome", "Chrome"),
    ELECTRIC("electric", "Electric"),
    PERSPECTIVE("perspective", "3D Perspective"),
    SHATTER("shatter", "Shatter"),
    LIQUID("liquid", "Liquid");

    companion object {
        val CONCRETE_EFFECTS = entries.filter { it != RANDOM }
        fun fromId(id: String?): LyricEffect =
            entries.firstOrNull { it.id == id } ?: NEON
    }
}

enum class LyricSourceType(val id: String, val label: String) {
    ONLINE("online", "Online (LRCLIB)"),
    EMBEDDED("embedded", "Built-in Lyrics"),
    LRC_FILE("lrc_file", "Local .LRC File");

    companion object {
        fun fromId(id: String?): LyricSourceType =
            entries.firstOrNull { it.id == id } ?: EMBEDDED
    }
}

data class LyricSourceStatus(
    val type: LyricSourceType,
    val label: String,
    val available: Boolean,
    val count: Int,
    val description: String,
    val fileName: String? = null,
)

data class DancerClip(
    val id: String,
    val name: String,
    val uriString: String,
    val isGif: Boolean = false,
    val isUser: Boolean = false,
    val rawResId: Int? = null,
)

val BUILT_IN_DANCER_CLIPS = listOf(
    DancerClip(
        id = "builtin-dancer-ballroom",
        name = "Ballroom Dancer",
        uriString = "res://dancer_ballroom",
        rawResId = R.raw.dancer_ballroom,
    ),
    DancerClip(
        id = "builtin-dancer-back-tattoo",
        name = "Back Tattoo Dancer",
        uriString = "res://dancer_back_tattoo",
        rawResId = R.raw.dancer_back_tattoo,
    ),
    DancerClip(
        id = "builtin-dancer-neon-line",
        name = "Neon Line Dancer",
        uriString = "res://dancer_neon_line",
        rawResId = R.raw.dancer_neon_line,
    ),
    DancerClip(
        id = "builtin-dancer-royal-club",
        name = "Royal Club Dancer",
        uriString = "res://dancer_royal_club",
        rawResId = R.raw.dancer_royal_club,
    ),
)

enum class SynthTrackStyle { TECHNO, CYBER, BASS }

data class ClubTrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val durationSec: Float,
    val genre: String,
    val style: SynthTrackStyle? = null,
    val bpm: Int = 128,
    val lyrics: List<LyricLine> = emptyList(),
    val externalUri: String? = null,
) {
    val isBuiltIn: Boolean get() = style != null
}

val BUILT_IN_TRACKS = listOf(
    ClubTrackItem(
        id = "track-1",
        title = "Nightcore Pulse",
        artist = "Kinetix",
        durationSec = 120f,
        genre = "Peak-Time Techno",
        style = SynthTrackStyle.TECHNO,
        bpm = 134,
        lyrics = listOf(
            LyricLine(7.2f, "Feel the sub frequency rising in the dark"),
            LyricLine(14.3f, "Laser beams slice through the midnight air"),
            LyricLine(21.5f, "Synchronize your heartbeat with the strobe"),
            LyricLine(28.6f, "No yesterday, no tomorrow, only now"),
            LyricLine(35.8f, "ARE YOU READY FOR THE DROP?"),
            LyricLine(42.9f, "LIGHT UP THE ARENA!"),
            LyricLine(50.1f, "Frequency modulation sweeping overhead"),
            LyricLine(57.3f, "Can you feel the floor shake under your feet?"),
            LyricLine(64.5f, "Step into the sonic spectrum"),
            LyricLine(71.6f, "Surrender to the velocity of the sound"),
            LyricLine(78.8f, "Rhythm in our veins, neon in our eyes"),
            LyricLine(86.0f, "BURST INTO THE LIGHT!"),
            LyricLine(93.1f, "Sub-bass pressure reaching maximum"),
            LyricLine(100.3f, "Echoes bouncing off the concrete walls"),
            LyricLine(107.5f, "Keep the rhythm going until daylight breaks"),
        )
    ),
    ClubTrackItem(
        id = "track-2",
        title = "Cybernetic Horizon",
        artist = "Neon Drift",
        durationSec = 135f,
        genre = "Cyberpunk Wave",
        style = SynthTrackStyle.CYBER,
        bpm = 124,
        lyrics = listOf(
            LyricLine(0f, "[Analog Synthesizers Initializing]"),
            LyricLine(7.7f, "Cold chrome reflections on the wet asphalt"),
            LyricLine(15.5f, "Wires and pulses connecting our thoughts"),
            LyricLine(23.2f, "Digital shadows dancing in the smoke"),
            LyricLine(31.0f, "Break the firewalls of your mind"),
            LyricLine(38.7f, "OVERCLOCK THE SENSES"),
            LyricLine(46.5f, "High voltage coursing through the grid"),
            LyricLine(54.2f, "Holographic signals flashing bright"),
            LyricLine(62.0f, "We are the pulse in the machine"),
            LyricLine(69.7f, "Run the loop forever without end"),
            LyricLine(77.4f, "TRANSMISSION COMPLETE"),
        )
    ),
    ClubTrackItem(
        id = "track-3",
        title = "Subterranean Bass",
        artist = "Deep Velocity",
        durationSec = 110f,
        genre = "UK Bass / Rave",
        style = SynthTrackStyle.BASS,
        bpm = 140,
        lyrics = listOf(
            LyricLine(0f, "[Sub-Bass Rumble Rolling]"),
            LyricLine(6.8f, "Deep underground where the sound is heavy"),
            LyricLine(13.7f, "Bassline pressure shaking the speakers"),
            LyricLine(20.5f, "Sweat on the walls, strobe on the ceiling"),
            LyricLine(27.4f, "DROP THE BASS"),
            LyricLine(34.3f, "Rumble low, shake the ground"),
            LyricLine(41.1f, "Move your body to the relentless tempo"),
            LyricLine(48.0f, "Bassline overload, no escape"),
            LyricLine(54.8f, "ENERGY AT ONE HUNDRED PERCENT"),
            LyricLine(61.7f, "Keep dancing in the underground!"),
        )
    ),
)

data class Preset(
    val id: String,
    val name: String,
    val theme: VisualThemeType,
    val backgroundColor: String = "#000000",
    val intensity: Float = 1.0f,
    val bassSensitivity: Float = 1.0f,
    val beatSensitivity: Float = 1.0f,
    val strobeEnabled: Boolean = false,
    val strobeIntensity: Float = 0.85f,
    val strobeSensitivity: Float = 0.75f,
    val strobeColor: String = "#ffffff",
    val strobeMode: StrobeTriggerMode = StrobeTriggerMode.BASS_BPM,
    val strobeStyle: StrobeStyle = StrobeStyle.FLASH,
    val strobeSpeedHz: Float = 8f,
    val reducedFlashMode: Boolean = false,
    val blurAmount: Float = 0f,
    val motionBlur: Float = 0.35f,
    val fpsLimit: Int = 30,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val isBuiltIn: Boolean = false,
    val isDefault: Boolean = false,
)

val BUILT_IN_PRESETS = listOf(
    Preset("preset-main-dancers", "Club Dancers Main", VisualThemeType.VIDEO_DANCERS, "#000000", 1.0f, 1.0f, 1.0f, false, motionBlur = 0.35f, isBuiltIn = true, isDefault = true),
    Preset("preset-ai-odyssey", "AI Cosmic Odyssey", VisualThemeType.AI_THEME, "#04020a", 1.15f, 1.1f, 1.0f, false, motionBlur = 0.45f, isBuiltIn = true),
    Preset("preset-cyber-rave", "Cyber Rave Sunset", VisualThemeType.CYBER, "#0e0417", 1.2f, 1.15f, 1.05f, false, motionBlur = 0.3f, isBuiltIn = true),
    Preset("preset-strobe-peak", "Peak Strobe Arena", VisualThemeType.STROBE, "#000000", 1.25f, 1.2f, 1.2f, true, 0.8f, 0.75f, "#ffffff", StrobeTriggerMode.BASS_BPM, StrobeStyle.FLASH, 10f, true, motionBlur = 0.25f, isBuiltIn = true),
    Preset("preset-liquid-bass", "Liquid Deep Bass", VisualThemeType.LIQUID, "#010c14", 1.1f, 1.3f, 0.9f, false, blurAmount = 2f, motionBlur = 0.55f, isBuiltIn = true),
    Preset("preset-silhouette-club", "Silhouette Crowd", VisualThemeType.SILHOUETTE, "#050814", 1.0f, 1.1f, 1.0f, false, motionBlur = 0.2f, isBuiltIn = true),
)

data class VisualizerState(
    val theme: VisualThemeType = VisualThemeType.VIDEO_DANCERS,
    val audioSource: AudioSourceType = AudioSourceType.NONE,
    val backgroundColor: String = "#000000",
    val intensity: Float = 1.0f,
    val bassSensitivity: Float = 1.0f,
    val beatSensitivity: Float = 1.0f,
    val blurAmount: Float = 3f,
    val motionBlur: Float = 0.35f,
    val fpsLimit: Int = 30,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val strobeEnabled: Boolean = false,
    val strobeIntensity: Float = 0.85f,
    val strobeSensitivity: Float = 0.75f,
    val strobeColor: String = "#ffffff",
    val strobeMode: StrobeTriggerMode = StrobeTriggerMode.BASS_BPM,
    val strobeStyle: StrobeStyle = StrobeStyle.FLASH,
    val strobeSpeedHz: Float = 8f,
    val reducedFlashMode: Boolean = false,
    val strobeWarningAck: Boolean = false,
    val tmConfig: TMDancersConfig = TMDancersConfig(),
    val beatRhythm: BeatRhythmConfig = BeatRhythmConfig(),
    val aiTheme: AIThemeConfig = DEFAULT_AI_THEME,
    val savedAiThemes: List<AIThemeConfig> = listOf(DEFAULT_AI_THEME),
    val presets: List<Preset> = BUILT_IN_PRESETS,
    val dancerClips: List<DancerClip> = BUILT_IN_DANCER_CLIPS,
    val currentTrackIndex: Int = 0,
    val currentTrack: ClubTrackItem = BUILT_IN_TRACKS.first(),
    val volume: Float = 0.8f,
    val lyricsEnabled: Boolean = true,
    val lyricSourceChoice: LyricSourceType = LyricSourceType.EMBEDDED,
    val activeFonts: List<LyricFont> = listOf(LyricFont.SYNE, LyricFont.ORBITRON, LyricFont.OUTFIT),
    val selectedLyricEffect: LyricEffect = LyricEffect.RANDOM,
    val customLrcFileName: String? = null,
    val customLrcText: String? = null,
    val lyricsLines: List<LyricLine> = BUILT_IN_TRACKS.first().lyrics,
    val tvProfile: TvPerformanceProfile = TvPerformanceProfile.STANDARD,
    val tvPairCode: String = "482913",
    val visualizersEnabled: Boolean = true,
    val drawingEngine: DrawingEngine = DrawingEngine.COMPOSE_CANVAS,
    val videoDecoderMode: VideoDecoderMode = VideoDecoderMode.HARDWARE_TEXTURE,
)
