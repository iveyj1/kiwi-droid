package org.kiwidroid.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import org.kiwidroid.core.Mode
import org.kiwidroid.core.MwStation
import org.kiwidroid.core.Passband
import org.kiwidroid.core.SoundSettings

/** Recreated activities attach to the same controls and active foreground service. */
class RadioViewModel(application: Application) : AndroidViewModel(application) {
    private val radio = (application as KiwiApplication).radio
    val state = radio.state
    val stations = (application as KiwiApplication).stations.state
    fun play() = radio.play()
    fun stop() = radio.stop()
    fun tune(text: String) = radio.tune(text)
    fun step(direction: Int) = radio.step(direction)
    fun tuneToStation(khz: Int) = radio.tuneToStation(khz)
    fun tuneTo(frequencyHz: Long, mode: Mode) = radio.tuneTo(frequencyHz, mode)
    val logEntries = radio.logbook.entries
    fun previousFrequency() = radio.previousFrequency()
    fun previousReceiver() = radio.previousReceiver()
    fun complementMode() = radio.complementMode()
    fun draftLog(sideB: Boolean = false) = radio.draftLog(sideB)
    fun saveLog(entry: org.kiwidroid.core.LogEntry) = radio.saveLog(entry)
    fun deleteLog(id: String) = radio.deleteLog(id)
    fun exportLog(uri: android.net.Uri) = radio.exportLog(uri)
    fun setMode(mode: Mode) = radio.setMode(mode)
    fun setPassband(band: Passband) = radio.setPassband(band)
    fun setStep(text: String) = radio.setStep(text)
    fun setKeepReceiverSeconds(seconds: Int) = radio.setKeepReceiverSeconds(seconds)
    fun matchBinauralFrequency(reset: Boolean = false) = radio.matchBinauralFrequency(reset)
    fun configureBinaural(enabled: Boolean, url: String?, controls: org.kiwidroid.core.BinauralControls) = radio.configureBinaural(enabled, url, controls)
    fun setBinaural(enabled: Boolean) = radio.setBinaural(enabled)
    fun setBinauralReceiver(url: String) = radio.setBinauralReceiver(url)
    fun setBinauralControls(controls: org.kiwidroid.core.BinauralControls) = radio.setBinauralControls(controls)
    fun setSound(sound: SoundSettings) = radio.setSound(sound)
    fun setMwIncludePermits(include: Boolean) = radio.setMwIncludePermits(include)
    fun setMwIncludeSilent(include: Boolean) = radio.setMwIncludeSilent(include)
    fun setMwIncludeUnverified(include: Boolean) = radio.setMwIncludeUnverified(include)
    fun toggleHidden(station: MwStation) = radio.toggleHidden(station)
    fun setRadioAudio(enabled: Boolean) = radio.setRadioAudio(enabled)
    fun setRssiTones(enabled: Boolean) = radio.setRssiTones(enabled)
    fun selectReceiver(index: Int) = radio.selectReceiver(index)
    fun saveReceiver(index: Int?, name: String, url: String, latitude: String, longitude: String) =
        radio.saveReceiver(index, name, url, latitude, longitude)
    fun toggleFavorite(station: MwStation) = radio.toggleFavorite(station)
    suspend fun lookupReceiverLocation(url: String) = radio.lookupReceiverLocation(url)
    fun removeReceiver(index: Int) = radio.removeReceiver(index)
}
