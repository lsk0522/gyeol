package io.github.lsk0522.gyeol.core.edit

/**
 * Something people say about a photo, and the values that do it.
 *
 * There is no language model behind this, only these words.
 *
 * @property steps how far each value moves from where it is
 * @property words in every language of the app at once, without spaces and in small letters
 * @property related other values that are worth trying
 */
enum class Wish(
    val steps: List<Pair<Adjustment, Int>>, private val words: List<String>, val related: List<Adjustment> = emptyList(),
) {
    BRIGHTER(
        listOf(Adjustment.EXPOSURE to 35),
        listOf("밝게", "환하게", "어두워", "어둡다", "너무어두", "어두컴컴", "brighter", "lighter", "toodark", "underexposed"),
        listOf(Adjustment.SHADOWS, Adjustment.WHITES),
    ),
    DARKER(
        listOf(Adjustment.EXPOSURE to -35),
        listOf("어둡게", "밝아요", "밝다", "너무밝", "눈부", "darker", "toobright", "overexposed"),
        listOf(Adjustment.HIGHLIGHTS, Adjustment.BLACKS),
    ),
    WARMER(
        listOf(Adjustment.TEMPERATURE to 20),
        listOf("따뜻", "따듯", "노랗게", "노을", "푸르스름", "차가워", "warmer", "golden", "toocold", "toocool", "tooblue"),
        listOf(Adjustment.TINT, Adjustment.VIBRANCE),
    ),
    COOLER(
        listOf(Adjustment.TEMPERATURE to -20),
        listOf("차갑게", "시원", "파랗게", "누렇", "누래", "노래요", "cooler", "colder", "toowarm", "tooyellow"),
        listOf(Adjustment.TINT),
    ),
    CLEARER(
        listOf(Adjustment.DEHAZE to 30),
        listOf("뿌연", "뿌옇", "안개", "맑게", "깨끗하게", "미세먼지", "haze", "hazy", "fog", "misty", "washedout"),
        listOf(Adjustment.CONTRAST, Adjustment.CLARITY, Adjustment.BLACKS),
    ),
    SHARPER(
        listOf(Adjustment.SHARPEN to 40),
        listOf("선명", "또렷", "흐릿", "흐려", "초점", "sharp", "crisp", "blurry", "outoffocus"),
        listOf(Adjustment.TEXTURE, Adjustment.CLARITY),
    ),
    SOFTER(
        listOf(Adjustment.CLARITY to -20, Adjustment.TEXTURE to -10),
        listOf("부드럽게", "뽀샤시", "매끈", "피부", "soften", "softer", "smooth", "skin"),
        listOf(Adjustment.GLOW, Adjustment.HIGHLIGHTS),
    ),
    VIVID(
        listOf(Adjustment.VIBRANCE to 30),
        listOf("화사", "생생", "알록달록", "색진하게", "색을진하게", "칙칙", "vivid", "colorful", "colourful", "dull", "morecolor", "pop"),
        listOf(Adjustment.SATURATION, Adjustment.CONTRAST),
    ),
    MUTED(
        listOf(Adjustment.SATURATION to -25),
        listOf("차분", "은은", "색연하게", "색을연하게", "색빼기", "색이진해", "촌스", "muted", "faded", "lesscolor", "toocolorful"),
        listOf(Adjustment.VIBRANCE),
    ),
    PUNCHIER(
        listOf(Adjustment.CONTRAST to 20),
        listOf("쨍하게", "쨍한", "밋밋", "강하게", "진하게", "뚜렷", "punchy", "flat", "dramatic", "stronger"),
        listOf(Adjustment.CLARITY, Adjustment.BLACKS, Adjustment.WHITES),
    ),
    GENTLER(
        listOf(Adjustment.CONTRAST to -20),
        listOf("잔잔", "연하게", "너무강", "너무세", "gentle", "tooharsh", "harsh"),
        listOf(Adjustment.HIGHLIGHTS, Adjustment.SHADOWS),
    ),
    KEEP_SKY(
        listOf(Adjustment.HIGHLIGHTS to -45),
        listOf("하늘", "구름", "날아", "하얗게", "sky", "clouds", "blownout", "burnt"),
        listOf(Adjustment.WHITES, Adjustment.DEHAZE, Adjustment.MIX_BLUE_BRIGHTNESS),
    ),
    LIFT_SHADOWS(
        listOf(Adjustment.SHADOWS to 40),
        listOf("역광", "그늘", "그림자", "얼굴이어두", "backlit", "backlight", "shade", "facetoodark"),
        listOf(Adjustment.EXPOSURE, Adjustment.BLACKS),
    ),
    CLEANER(
        listOf(Adjustment.NOISE to 35, Adjustment.COLOR_NOISE to 35),
        listOf("노이즈", "자글", "지글", "거칠어", "밤사진", "noise", "noisy", "grainy"),
        listOf(Adjustment.NOISE_DETAIL),
    ),
    FILM(
        listOf(Adjustment.GRAIN to 25, Adjustment.CONTRAST to -10, Adjustment.TEMPERATURE to 8),
        listOf("필름", "빈티지", "감성", "옛날", "film", "vintage", "retro", "analog"),
        listOf(Adjustment.GRAIN_SIZE, Adjustment.VIGNETTE),
    ),
    FOCUS_MIDDLE(
        listOf(Adjustment.VIGNETTE to -30),
        listOf("가장자리", "모서리", "가운데", "비네팅", "비네트", "vignette", "darkedges", "corners"),
        listOf(Adjustment.VIGNETTE_FEATHER),
    ),
    DREAMY(
        listOf(Adjustment.GLOW to 35),
        listOf("몽환", "꿈", "빛번짐", "반짝", "dreamy", "glow", "bloom", "magical"),
        listOf(Adjustment.GLOW_SPREAD, Adjustment.CLARITY),
    ),
    COLORLESS(
        listOf(Adjustment.MONO to 1),
        listOf("흑백", "무채색", "blackandwhite", "b&w", "mono", "grayscale", "greyscale"),
    ),
    ;

    /** What to try, the values of the wish first. */
    val tools: List<Adjustment> get() = steps.map { it.first } + related

    /** Moves the values on from where they are in [edits], as far as they go. */
    fun applyTo(edits: Edits): Edits =
        steps.fold(edits) { now, (adjustment, by) -> now.with(adjustment, now[adjustment] + by) }

    /** How much of [query] this is about, 0 when nothing. */
    private fun match(query: String): Int = words.maxOf { word ->
        when {
            word in query -> word.length
            query.length > 1 && word.startsWith(query) -> query.length
            else -> 0
        }
    }

    companion object {
        /** The one that fits best to what was typed. Null when none does. */
        fun find(text: String): Wish? {
            val query = text.lowercase().filterNot { it.isWhitespace() }
            return entries.maxByOrNull { it.match(query) }?.takeIf { it.match(query) > 0 }
        }
    }
}
