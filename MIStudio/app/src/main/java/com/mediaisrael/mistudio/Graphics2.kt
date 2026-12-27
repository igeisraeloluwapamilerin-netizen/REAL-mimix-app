package com.mediaisrael.mistudio

/** How a template is drawn. shape picks the design, align (0 left, 1 centre, 2 right) and anim (0 slide, 1 rise, 2 fade, 3 zoom, 4 slide from right). */
class GLook(val shape: Int, val align: Int = 0, val anim: Int = 0, val bgUsed: Boolean = true)

/** Expanded MI MIX graphics catalogue: 70 title/lower-third designs, 50 text designs and 24 stickers. */
object Gfx2 {
    val looks = HashMap<String, GLook>()

    private fun title(id: String, label: String, shape: Int, align: Int, anim: Int, bgUsed: Boolean,
                      font: String, color: Long, accent: Long, bg: Long, bgA: Float): Tpl {
        // Animation ids: 0 slide-left, 1 rise, 2 fade, 3 pop, 4 slide-right,
        // 5 wipe-left-to-right, 6 wipe-right-to-left, 7 drop/bounce, 8 expand, 9 rise/fade.
        looks[id] = GLook(shape, align, anim, bgUsed)
        return Tpl(id, label, "lower", font, color, accent, bg, bgA, 40f, 0f, "Pastor John", "Preaching: Faith")
    }

    private fun text(id: String, label: String, shape: Int, bgUsed: Boolean, font: String, color: Long, accent: Long,
                     bg: Long, bgA: Float, sample: String, sample2: String = ""): Tpl {
        looks[id] = GLook(shape, 1, (shape % 6), bgUsed)
        return Tpl(id, label, "plain", font, color, accent, bg, bgA, 40f, 0.2f, sample, sample2)
    }

    private fun sticker(id: String, label: String, shape: Int, accent: Long, emoji: String, text2: String = ""): Tpl {
        looks[id] = GLook(shape, 1, 3, false)
        return Tpl(id, label, "sticker", "bold", 0xFFFFFFFFL, accent, 0xFF000000L, 0.85f, 50f, 0f, emoji, text2)
    }

    private const val WH = 0xFFFFFFFFL
    private const val BK = 0xFF000000L
    private const val NV = 0xFF0B1F44L
    private const val DK = 0xFF111827L

    /** 25 new titles. The 5 original lower thirds (Classic, News, Glass, Minimal, Pill) stay first in the list. */
    val TITLES: List<Tpl> = listOf(
        title("t_bar", "Bar", 0, 0, 0, true, "bold", WH, 0xFF3B82F6L, BK, 0.85f),
        title("t_round", "Rounded", 1, 0, 1, true, "bold", WH, 0xFF10B981L, NV, 0.85f),
        title("t_cap", "Capsule", 2, 0, 0, true, "bold", WH, 0xFFF59E0BL, DK, 0.85f),
        title("t_line", "Left line", 3, 0, 2, false, "bold", WH, 0xFFE11D48L, BK, 0.85f),
        title("t_under", "Underline", 4, 0, 1, false, "bold", WH, 0xFFFACC15L, BK, 0.85f),
        title("t_two", "Two-tone", 5, 0, 0, true, "bold", WH, 0xFF8B5CF6L, BK, 0.85f),
        title("t_out", "Outline", 6, 0, 3, false, "bold", WH, 0xFF06B6D4L, BK, 0.85f),
        title("t_fade", "Fade", 7, 0, 0, true, "bold", WH, 0xFFF97316L, BK, 0.9f),
        title("t_slant", "Slant", 8, 0, 4, true, "bold", WH, 0xFFEC4899L, BK, 0.85f),
        title("t_dash", "Dash", 9, 0, 2, false, "serif", WH, 0xFFD4AF37L, BK, 0.85f),
        title("t_frame", "Frame", 10, 0, 3, true, "bold", WH, 0xFFE11D48L, BK, 0.8f),
        title("t_init", "Initial", 11, 0, 0, true, "bold", WH, 0xFF3B82F6L, DK, 0.9f),
        title("t_rib", "Ribbon", 12, 0, 0, true, "bold", WH, 0xFFE11D48L, BK, 0.85f),
        title("t_brk", "Brackets", 13, 0, 3, false, "bold", WH, 0xFF38BDF8L, BK, 0.85f),
        title("t_glow", "Glow", 14, 0, 2, false, "bold", WH, 0xFFEC4899L, BK, 0.85f),
        title("t_cbar", "Centre bar", 0, 1, 1, true, "bold", WH, 0xFF14B8A6L, NV, 0.88f),
        title("t_cround", "Centre round", 1, 1, 3, true, "bold", WH, 0xFFF59E0BL, DK, 0.88f),
        title("t_ccap", "Centre capsule", 2, 1, 1, true, "bold", WH, 0xFF8B5CF6L, BK, 0.85f),
        title("t_cline", "Centre line", 4, 1, 2, false, "bold", WH, WH, BK, 0.85f),
        title("t_rtwo", "Right two-tone", 5, 2, 4, true, "bold", WH, 0xFFE11D48L, BK, 0.85f),
        title("t_rline", "Right line", 3, 2, 4, false, "bold", WH, 0xFF22C55EL, BK, 0.85f),
        title("t_rslant", "Right slant", 8, 2, 4, true, "bold", WH, 0xFF3B82F6L, BK, 0.85f),
        title("t_gold", "Gold fade", 7, 0, 0, true, "serif", 0xFFFDE68AL, 0xFFD4AF37L, 0xFF7F1D1DL, 0.9f),
        title("t_red", "Red ribbon", 12, 1, 1, true, "bold", WH, 0xFFB91C1CL, BK, 0.85f),
        title("t_blue", "Blue frame", 10, 2, 4, true, "bold", WH, 0xFF2563EBL, NV, 0.85f)
    ) + listOf(
        title("t_newsflash", "News Flash", 12, 0, 0, true, "bold", WH, 0xFFE11D48L, DK, 0.92f),
        title("t_sport", "Sports Bar", 0, 0, 1, true, "bold", WH, 0xFF16A34AL, DK, 0.9f),
        title("t_score", "Score Strip", 5, 1, 0, true, "bold", WH, 0xFF2563EBL, BK, 0.9f),
        title("t_goldline", "Gold Line", 3, 0, 2, false, "serif", 0xFFFDE68AL, 0xFFD4AF37L, BK, 0.9f),
        title("t_purple", "Purple Glass", 1, 0, 3, true, "bold", WH, 0xFFA78BFA, 0xFF312E81L, 0.72f),
        title("t_teal", "Teal Modern", 2, 0, 1, true, "bold", WH, 0xFF2DD4BFL, 0xFF134E4AL, 0.9f),
        title("t_orange", "Orange Alert", 12, 0, 4, true, "bold", WH, 0xFFF97316L, 0xFF431407L, 0.9f),
        title("t_minibar", "Minimal Bar", 4, 0, 2, false, "bold", WH, 0xFF94A3B8L, BK, 0.85f),
        title("t_center_gold", "Gold Centre", 7, 1, 3, true, "serif", 0xFFFDE68AL, 0xFFD4AF37L, 0xFF292524L, 0.9f),
        title("t_center_red", "Red Centre", 1, 1, 1, true, "bold", WH, 0xFFEF4444L, 0xFF450A0AL, 0.9f),
        title("t_right_blue", "Right Blue", 0, 2, 4, true, "bold", WH, 0xFF60A5FAL, 0xFF172554L, 0.9f),
        title("t_right_gold", "Right Gold", 5, 2, 4, true, "serif", 0xFFFDE68AL, 0xFFD4AF37L, BK, 0.9f),
        title("t_live", "Live Now", 2, 0, 0, true, "bold", WH, 0xFFDC2626L, 0xFF450A0AL, 0.95f),
        title("t_event", "Event Name", 10, 0, 3, true, "bold", WH, 0xFF0EA5E9L, 0xFF082F49L, 0.9f),
        title("t_worship", "Worship", 7, 1, 2, true, "serif", WH, 0xFFD4AF37L, 0xFF1C1917L, 0.78f),
        title("t_scripture", "Scripture", 4, 1, 1, false, "serif", 0xFFFDE68AL, 0xFFD4AF37L, BK, 0.85f),
        title("t_guest", "Guest Speaker", 1, 0, 0, true, "bold", WH, 0xFF10B981L, 0xFF052E16L, 0.9f),
        title("t_interview", "Interview", 3, 0, 2, false, "bold", WH, 0xFF38BDF8L, BK, 0.9f),
        title("t_podcast", "Podcast", 2, 0, 3, true, "bold", WH, 0xFFEC4899L, 0xFF500724L, 0.9f),
        title("t_premiere", "Premiere", 8, 0, 4, true, "bold", WH, 0xFFA78BFA, 0xFF1E1B4B, 0.9f),
        title("t_cyan", "Cyan Edge", 3, 0, 1, false, "bold", WH, 0xFF22D3EE, BK, 0.9f),
        title("t_green", "Green Edge", 4, 0, 1, false, "bold", WH, 0xFF4ADE80, BK, 0.9f),
        title("t_white", "White Clean", 0, 0, 2, true, "bold", DK, 0xFFE2E8F0, WH, 0.96f),
        title("t_slate", "Slate", 1, 0, 3, true, "bold", WH, 0xFF94A3B8, 0xFF1E293B, 0.9f),
        title("t_maroon", "Maroon", 12, 0, 0, true, "serif", WH, 0xFFBE123C, 0xFF4C0519, 0.9f),
        title("t_royal", "Royal Blue", 5, 0, 2, true, "bold", WH, 0xFF818CF8, 0xFF1E1B4B, 0.9f),
        title("t_amber", "Amber", 2, 0, 1, true, "bold", 0xFF1F2937, 0xFFFBBF24, 0xFFFFFBEB, 0.96f),
        title("t_coral", "Coral", 1, 0, 3, true, "bold", WH, 0xFFFB7185, 0xFF881337, 0.9f),
        title("t_forest", "Forest", 0, 0, 0, true, "bold", WH, 0xFF4ADE80, 0xFF14532D, 0.9f),
        title("t_midnight", "Midnight", 10, 0, 3, true, "bold", WH, 0xFF64748B, 0xFF020617, 0.92f),
        title("t_sunrise", "Sunrise", 7, 1, 2, true, "serif", WH, 0xFFF59E0B, 0xFF7C2D12, 0.88f),
        title("t_violet", "Violet", 8, 0, 4, true, "bold", WH, 0xFFC4B5FD, 0xFF4C1D95, 0.9f),
        title("t_mint", "Mint", 4, 0, 2, false, "bold", WH, 0xFF6EE7B7, BK, 0.9f),
        title("t_champagne", "Champagne", 5, 1, 1, true, "serif", 0xFFFFFBEB, 0xFFD6B98C, 0xFF292524, 0.9f),
        title("t_carbon", "Carbon", 0, 0, 0, true, "bold", WH, 0xFF64748B, 0xFF0F172A, 0.95f),
        title("t_steel", "Steel", 3, 0, 2, false, "bold", WH, 0xFFCBD5E1, BK, 0.9f),
        title("t_magenta", "Magenta", 12, 1, 1, true, "bold", WH, 0xFFD946EF, 0xFF701A75, 0.9f),
        title("t_lime", "Lime", 2, 0, 3, true, "bold", 0xFF172554, 0xFFA3E635, 0xFFECFCCB, 0.96f),
        title("t_broadcast", "Broadcast ID", 10, 2, 4, true, "bold", WH, 0xFF0EA5E9, 0xFF0C4A6E, 0.9f)
    ) + listOf(
        title("t_wipe_blue", "Blue Wipe", 0, 0, 5, true, "bold", WH, 0xFF38BDF8L, 0xFF082F49L, 0.94f),
        title("t_wipe_gold", "Gold Reveal", 12, 1, 6, true, "serif", 0xFFFFF7D6L, 0xFFD4AF37L, 0xFF292524L, 0.94f),
        title("t_drop", "Drop Bounce", 1, 0, 7, true, "bold", WH, 0xFF22C55EL, 0xFF052E16L, 0.92f),
        title("t_expand", "Expand Bar", 5, 1, 8, true, "bold", WH, 0xFF818CF8L, 0xFF1E1B4BL, 0.92f),
        title("t_reveal_red", "Red Reveal", 8, 0, 5, true, "bold", WH, 0xFFFB7185L, 0xFF4C0519L, 0.94f),
        title("t_reveal_silver", "Silver Wipe", 10, 2, 6, true, "bold", WH, 0xFFE2E8F0L, 0xFF0F172AL, 0.94f),
        title("t_bounce_live", "Live Bounce", 2, 0, 7, true, "bold", WH, 0xFFFBBF24L, 0xFF451A03L, 0.94f),
        title("t_clean_slide", "Clean Slide", 4, 1, 9, false, "bold", WH, 0xFF38BDF8L, BK, 0.88f)
    )

    /** Original text templates plus 26 additional treatments. */
    val TEXTS: List<Tpl> = listOf(
        text("x_marker", "Marker", 0, false, "bold", DK, 0xFFFACC15L, BK, 0.85f, "Highlight this"),
        text("x_stamp", "Stamp", 1, false, "bold", 0xFFE11D48L, 0xFFE11D48L, BK, 0.85f, "SUNDAY SERVICE"),
        text("x_3d", "3D", 2, false, "bold", WH, 0xFF1D4ED8L, BK, 0.85f, "Welcome"),
        text("x_glow", "Glow", 3, false, "bold", WH, 0xFF38BDF8L, BK, 0.85f, "Welcome"),
        text("x_under", "Underline", 4, false, "bold", WH, 0xFFF59E0BL, BK, 0.85f, "Good evening"),
        text("x_cap", "Capsule", 5, false, "bold", WH, 0xFF8B5CF6L, BK, 0.85f, "Now playing"),
        text("x_frame", "Frame", 6, true, "bold", WH, WH, BK, 0.6f, "Special Guest"),
        text("x_skew", "Skew", 7, false, "bold", WH, 0xFFE11D48L, BK, 0.85f, "Don't miss it"),
        text("x_caps", "Spaced", 8, false, "bold", WH, 0xFFD4AF37L, BK, 0.85f, "welcome home"),
        text("x_quote", "Quote", 9, false, "italic", WH, 0xFFD4AF37L, BK, 0.85f, "Be still and know that I am God", "Psalm 46:10"),
        text("x_gold", "Gold", 10, false, "serif", 0xFFD4AF37L, 0xFFD4AF37L, BK, 0.85f, "Grace and Peace"),
        text("x_fire", "Fire", 11, false, "bold", WH, 0xFFF97316L, BK, 0.85f, "ON FIRE"),
        text("x_ice", "Ice", 12, false, "bold", WH, 0xFF67E8F9L, BK, 0.85f, "Cool Down"),
        text("x_retro", "Retro", 13, false, "bold", 0xFFFEF08AL, 0xFFEC4899L, BK, 0.85f, "Retro Night"),
        text("x_bubble", "Bubble", 14, true, "bold", DK, 0xFF3B82F6L, WH, 0.95f, "Hello everyone")
    ) + listOf(
        text("x_news", "News Headline", 0, true, "condensed", WH, 0xFFDC2626, DK, 0.92f, "LATEST NEWS"),
        text("x_sport", "Sports Score", 1, true, "bold", WH, 0xFF16A34A, DK, 0.9f, "HOME  2 - 1  AWAY"),
        text("x_gold", "Gold Foil", 2, false, "serif", 0xFFFDE68A, 0xFFD4AF37, BK, 0.85f, "SPECIAL GUEST"),
        text("x_blue", "Blue Glow", 3, false, "bold", WH, 0xFF38BDF8, BK, 0.85f, "WELCOME"),
        text("x_red", "Red Alert", 4, false, "bold", WH, 0xFFEF4444, BK, 0.85f, "BREAKING"),
        text("x_green", "Green Label", 5, false, "bold", WH, 0xFF22C55E, BK, 0.85f, "ON AIR"),
        text("x_violet", "Violet Card", 6, true, "bold", WH, 0xFFA78BFA, 0xFF312E81, 0.88f, "COMING UP"),
        text("x_clean", "Clean White", 7, false, "bold", WH, 0xFFE2E8F0, BK, 0.85f, "GOOD EVENING"),
        text("x_cyan", "Cyan Marker", 8, false, "bold", WH, 0xFF22D3EE, BK, 0.85f, "LIVE STREAM"),
        text("x_amber", "Amber Tag", 9, false, "bold", 0xFF1F2937, 0xFFFBBF24, BK, 0.85f, "ANNOUNCEMENT"),
        text("x_pink", "Pink Pop", 10, false, "bold", WH, 0xFFEC4899, BK, 0.85f, "SPECIAL MOMENT"),
        text("x_slate", "Slate Label", 11, true, "bold", WH, 0xFF94A3B8, 0xFF1E293B, 0.9f, "PROGRAMME"),
        text("x_serif", "Editorial", 12, false, "serif", WH, 0xFFD4AF37, BK, 0.85f, "A MOMENT OF GRACE"),
        text("x_italic", "Elegant Italic", 13, false, "italic", WH, 0xFF38BDF8, BK, 0.85f, "Thank you for joining"),
        text("x_frame2", "Double Frame", 14, true, "bold", WH, 0xFF10B981, 0xFF052E16, 0.9f, "WELCOME HOME"),
        text("x_live", "Live Badge", 0, true, "bold", WH, 0xFFDC2626, 0xFF450A0A, 0.95f, "LIVE NOW"),
        text("x_quote2", "Quote Card", 1, true, "serif", WH, 0xFFD4AF37, 0xFF292524, 0.9f, "Faith moves mountains", "Matthew 17:20"),
        text("x_minimal", "Minimal Type", 2, false, "bold", WH, 0xFF64748B, BK, 0.85f, "NEXT"),
        text("x_gradient", "Colour Block", 3, true, "bold", WH, 0xFF8B5CF6, 0xFF312E81, 0.9f, "UP NEXT"),
        text("x_outline2", "Outline Type", 4, false, "bold", WH, 0xFF06B6D4, BK, 0.85f, "MI MIX STUDIO"),
        text("x_event", "Event Tag", 5, true, "bold", WH, 0xFFF97316, 0xFF431407, 0.9f, "SPECIAL EVENT"),
        text("x_worship", "Worship", 6, false, "serif", 0xFFFDE68A, 0xFFD4AF37, BK, 0.85f, "PRAISE & WORSHIP"),
        text("x_church", "Church Notice", 7, true, "bold", WH, 0xFF10B981, 0xFF064E3B, 0.9f, "SERVICE STARTS SOON"),
        text("x_interview", "Interview ID", 8, true, "bold", WH, 0xFF0EA5E9, 0xFF082F49, 0.9f, "IN CONVERSATION"),
        text("x_podcast", "Podcast Label", 9, true, "bold", WH, 0xFFEC4899, 0xFF500724, 0.9f, "NOW RECORDING"),
        text("x_subtitle", "Subtitle", 10, false, "italic", WH, 0xFFCBD5E1, BK, 0.85f, "Stories that matter")
    )

    /** 24 stickers (emoji badges and word badges). */
    val STICKERS: List<Tpl> = listOf(
        sticker("s_heart", "Heart", 1, 0xFFE11D48L, "\u2764\uFE0F"),
        sticker("s_star", "Star", 0, 0xFFF59E0BL, "\u2B50"),
        sticker("s_fire", "Fire", 0, 0xFFF97316L, "\uD83D\uDD25"),
        sticker("s_like", "Like", 1, 0xFF3B82F6L, "\uD83D\uDC4D"),
        sticker("s_pray", "Pray", 1, 0xFF8B5CF6L, "\uD83D\uDE4F"),
        sticker("s_party", "Party", 0, 0xFFEC4899L, "\uD83C\uDF89"),
        sticker("s_clap", "Clap", 2, 0xFFF59E0BL, "\uD83D\uDC4F"),
        sticker("s_smile", "Smile", 0, 0xFFFACC15L, "\uD83D\uDE0A"),
        sticker("s_cross", "Cross", 1, 0xFFD4AF37L, "\u271D\uFE0F"),
        sticker("s_dove", "Dove", 1, 0xFF38BDF8L, "\uD83D\uDD4A\uFE0F"),
        sticker("s_bell", "Bell", 4, 0xFFF59E0BL, "\uD83D\uDD14"),
        sticker("s_book", "Bible", 2, 0xFF14B8A6L, "\uD83D\uDCD6"),
        sticker("s_music", "Music", 1, 0xFFEC4899L, "\uD83C\uDFB5"),
        sticker("s_mic", "Mic", 2, 0xFF8B5CF6L, "\uD83C\uDFA4"),
        sticker("s_tv", "TV", 2, 0xFF3B82F6L, "\uD83D\uDCFA"),
        sticker("s_play", "Play", 1, 0xFFE11D48L, "\u25B6\uFE0F"),
        sticker("s_mega", "Shout", 4, 0xFFF97316L, "\uD83D\uDCE3"),
        sticker("s_check", "Check", 0, 0xFF22C55EL, "\u2705"),
        sticker("s_new", "New", 4, 0xFFE11D48L, "NEW"),
        sticker("s_live", "Live", 3, 0xFFE11D48L, "LIVE"),
        sticker("s_sub", "Subscribe", 3, 0xFFDC2626L, "SUBSCRIBE"),
        sticker("s_share", "Like & share", 3, 0xFF2563EBL, "LIKE & SHARE"),
        sticker("s_welcome", "Welcome", 5, 0xFF10B981L, "WELCOME"),
        sticker("s_onair", "On air", 3, 0xFFB91C1CL, "ON AIR")
    )

    /** Quick emoji choices in the editor, so you do not need an emoji keyboard. */
    val QUICK_EMOJI = listOf("\u2764\uFE0F", "\u2B50", "\uD83D\uDD25", "\uD83D\uDC4D", "\uD83D\uDE4F", "\uD83C\uDF89", "\uD83D\uDC4F", "\uD83D\uDE0A",
        "\u271D\uFE0F", "\uD83D\uDD4A\uFE0F", "\uD83D\uDD14", "\uD83D\uDCD6", "\uD83C\uDFB5", "\uD83C\uDFA4", "\uD83D\uDCFA", "\u25B6\uFE0F",
        "\uD83D\uDCE3", "\u2705", "\uD83D\uDCAF", "\uD83C\uDF1F", "\uD83D\uDE4C", "\uD83D\uDC96", "\uD83C\uDF08", "\uD83C\uDF0D")
}
