package com.droid.dolphy.util

import android.content.Intent
import android.os.Build
import android.os.Parcelable

/**
 * Reads a parcelable extra without the deprecated `getParcelableExtra(String)` overload.
 * API 33 introduced the class-keyed variant; older releases still need the string-keyed one,
 * which is isolated here so no other call site has to suppress anything.
 */
inline fun <reified T : Parcelable> Intent.parcelableExtra(name: String): T? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    getParcelableExtra(name, T::class.java)
} else {
    @Suppress("DEPRECATION")
    getParcelableExtra(name)
}
