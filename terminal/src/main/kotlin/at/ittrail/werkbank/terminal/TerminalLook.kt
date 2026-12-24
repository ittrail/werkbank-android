package at.ittrail.werkbank.terminal

import androidx.compose.runtime.Immutable

/** Farben des Terminals und seiner Tastenleiste, 0xRRGGBB. Die sechzehn Grundfarben sind die vom Desktop. */
@Immutable
class TerminalLook private constructor(
    internal val background: Int, internal val dark: Boolean,
    internal val bar: Int, internal val key: Int, internal val keyDown: Int, internal val line: Int, internal val ink: Int, internal val ink2: Int,
) {
    internal val foreground = 0xDCE3DA
    internal val cursor = 0xFFD02B
    internal val selection = 0x3E5A4C
    internal val handle = 0x8CCB9B
    internal val found = 0x6B5A12
    internal val foundNow = 0xFFD02B
    /** Nur für „Claude braucht dich“ */
    internal val sign = 0xFFD02B
    internal val signDown = 0xD9A900
    internal val signInk = 0x1C1902
    internal val ansi: IntArray = intArrayOf(
        0x1E2722, 0xF08070, 0x8CCB9B, 0xE9C46A, 0x7FB2E5, 0xC9A0DC, 0x7CCBC4, 0xDCE3DA,
        0x7E8C83, 0xFF9F90, 0xA9E0B5, 0xFFDE8A, 0xA5CCF3, 0xDEBDEB, 0xA0E2DC, 0xFFFFFF,
    )

    companion object {
        private val day = TerminalLook(0x141B17, false, bar = 0x3E5246, key = 0x4C6255, keyDown = 0x2F4036, line = 0x5C7265, ink = 0xF1F4EA, ink2 = 0xD5DED2)
        private val night = TerminalLook(0x101613, true, bar = 0x222C26, key = 0x2E3A33, keyDown = 0x18201B, line = 0x3D4A42, ink = 0xE4EAE1, ink2 = 0xA9B6AC)
        fun day(): TerminalLook = day
        fun night(): TerminalLook = night
    }
}
