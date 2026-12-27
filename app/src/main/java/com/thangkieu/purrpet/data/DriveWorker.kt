package com.thangkieu.purrpet.data

import android.content.Context
import androidx.work.WorkerParameters
import uk.purrspective.drive.DriveSyncWorker

/** Drive while the app is closed, since you look after your pets on the widget. Android starts it by name, so never rename it. */
class DriveWorker(context: Context, params: WorkerParameters) : DriveSyncWorker(context, params) {
    override fun drive() = Backups.pets(applicationContext).drive
}
