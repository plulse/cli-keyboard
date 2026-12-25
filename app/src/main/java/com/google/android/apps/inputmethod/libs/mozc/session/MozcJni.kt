package com.google.android.apps.inputmethod.libs.mozc.session

/** The way into Mozc's own library. The library looks for exactly this name, so this file can't move. */
internal object MozcJni {
    @JvmStatic external fun initialize(): Boolean
    @JvmStatic external fun evalCommand(command: ByteArray): ByteArray
    @JvmStatic external fun onPostLoad(profileFolder: String, dataFile: String): Boolean
    @JvmStatic external fun getDataVersion(): String
}
