package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.wakelocks.TagNames
import org.junit.Assert.assertEquals
import org.junit.Test

class TagNamesTest {
    private fun d(t: String) = TagNames.describe(t).let { it.title to it.detail }

    @Test fun jobs() {
        assertEquals("AlarmService" to "Job • com.whatsapp", d("*job*r/com.whatsapp/.alarmservice.AlarmService"))
        assertEquals("XmppLifecycleWorker" to "Job • com.whatsapp",
            d("*job*e/#XmppLifecycleWorker#@androidx.work.systemjobscheduler@com.whatsapp/androidx.work.impl.background.systemjob.SystemJobService"))
        assertEquals("Sync" to "com.android.contacts • com.google:android", d("*job*r/@SyncManager@com.android.contacts/com.google:android"))
    }

    @Test fun gms() {
        assertEquals("GamesSyncService" to "Play services task • com.google.android.gms",
            d("*gms_scheduler*/com.google.android.gms/.games.chimera.GamesSyncService"))
        assertEquals("Play services scheduler" to "internal", d("*gms_scheduler*:internal"))
        assertEquals("CLOUD_SYNC_HEARTBEAT_NOTIFICATION" to "Play services alarm • com.google.android.gms.wearable.node",
            d("GmsAlarm:com.google.android.gms.wearable.node.CLOUD_SYNC_HEARTBEAT_NOTIFICATION"))
        assertEquals("delay_request" to "Play services alarm • FusedLocation", d("GmsAlarm:FusedLocation:delay_request"))
        assertEquals("PersistentIntentOperationService" to "Intent operation • com.google.android.gms",
            d("IntentOp:com.google.android.gms/.chimera.PersistentIntentOperationService"))
    }

    @Test fun system() {
        assertEquals("Alarm" to "System", d("*alarm*"))
        assertEquals("Telephony radio" to "System", d("*telephony-radio*"))
        assertEquals("Sync" to "com.android.contacts • com.google", d("*sync*/com.android.contacts/com.google"))
        assertEquals("GCM_WORK" to null, d("GCM_WORK"))
        assertEquals("Audio playback" to "Held by Android's audio system for this app", d("AudioMix"))
        assertEquals("Notification posted" to "com.whatsapp", d("NotificationManagerService:post:com.whatsapp"))
    }
}
