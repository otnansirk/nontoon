package io.github.otnansirk.nontoon

import android.app.Application
import io.github.otnansirk.nontoon.data.Extractor

class NontoonApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Extractor.init()
    }
}
