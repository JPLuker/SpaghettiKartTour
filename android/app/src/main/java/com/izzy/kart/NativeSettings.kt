package com.izzy.kart

/**
 * The game's own settings store (libultraship console variables, plus the
 * sound mode kept in the save file). Writes are applied on the game thread
 * between frames, with the side effects the old port menu applied, and saved.
 * Before the game has started (the launcher) nothing is available.
 */
internal object NativeSettings {
    const val INT = 0
    const val FLOAT = 1
    const val SOUND_MODE = 2

    init {
        System.loadLibrary("SDL2")
        System.loadLibrary("Spaghettify")
    }

    @JvmStatic external fun available(): Boolean
    @JvmStatic external fun get(name: String, kind: Int, fallback: Float): Float
    @JvmStatic external fun set(name: String, kind: Int, value: Float)
}
