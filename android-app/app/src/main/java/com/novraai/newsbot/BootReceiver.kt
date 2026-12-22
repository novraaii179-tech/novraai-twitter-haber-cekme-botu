package com.novraai.newsbot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            val store = ConfigStore(context)
            if (store.autoSyncEnabled) {
                NewsSyncWorker.schedule(context, store.intervalMinutes)
                BotForegroundService.start(context)
            }
        }
    }
}
