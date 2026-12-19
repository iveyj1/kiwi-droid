package org.kiwidroid.app

import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.ExternalResource
import org.kiwidroid.core.BinauralControls

/** Existing tests may select SAS/IQ; temporarily disable dual mode without losing user preferences. */
class SingleReceiverModeRule : ExternalResource() {
    private lateinit var radio: RadioController
    private var saved: Triple<Boolean, String?, BinauralControls>? = null
    override fun before() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        radio = (instrumentation.targetContext.applicationContext as KiwiApplication).radio
        val deadline = SystemClock.elapsedRealtime() + 10000
        while (!radio.state.value.loaded && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(20)
        check(radio.state.value.loaded)
        val s = radio.state.value.settings
        saved = Triple(s.binauralEnabled, s.binauralReceiverUrl, s.binauralControls)
        instrumentation.runOnMainSync {
            radio.stop()
            check(radio.configureBinaural(false, s.binauralReceiverUrl, s.binauralControls))
        }
    }
    override fun after() {
        saved?.let { s ->
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.runOnMainSync {
                radio.stop()
                check(radio.configureBinaural(s.first, s.second, s.third))
            }
            val expected = radio.state.value.settings
            kotlinx.coroutines.runBlocking {
                kotlinx.coroutines.withTimeout(5000) {
                    val store = SettingsStore(instrumentation.targetContext)
                    while (store.load() != expected) kotlinx.coroutines.delay(20)
                }
            }
        }
    }
}
