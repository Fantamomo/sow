package com.fantamomo.sow.server

import kotlinx.coroutines.runBlocking

fun main(args: Array<String>) {
    App.init(args)

    runBlocking {
        App.start(args)
    }
}
