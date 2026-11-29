package com.tutozz.blespam

interface Spammer {
    fun start()
    fun isSpamming(): Boolean
    fun stop()
    fun setBlinkRunnable(runnable: Runnable?)
    fun getBlinkRunnable(): Runnable?
}
