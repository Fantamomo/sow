package com.fantamomo.sow

/** Shared between the Ktor server and the watch app. */
object Greeting {
    const val HELLO = "Hello World"

    fun hello(): String = HELLO
}
