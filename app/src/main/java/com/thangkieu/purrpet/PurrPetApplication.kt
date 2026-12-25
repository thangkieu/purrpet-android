package com.thangkieu.purrpet

import android.app.Application
import com.thangkieu.purrpet.widgets.PetTick

class PurrPetApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PetTick.schedule(this)
    }
}
