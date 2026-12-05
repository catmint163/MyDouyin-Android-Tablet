package dev.margbug.mydouyin.tv.core

/** JNI entry points exported by the upstream MyDouyin Android core. */
internal object CoreBridge {
    init {
        System.loadLibrary("mydouyin_core")
    }

    external fun startCore(dataDir: String, cacheDir: String, configJson: String): String
}
