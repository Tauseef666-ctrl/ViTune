@file:Suppress("FunctionName", "FunctionNaming", "ktlint:standard:function-naming")

package app.vitune.desktop.mpris

import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.TypeRef
import org.freedesktop.dbus.annotations.DBusBoundProperty
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.messages.DBusSignal
import org.freedesktop.dbus.types.Variant

/**
 * MPRIS2 root interface.
 *
 * See https://specifications.freedesktop.org/mpris-spec/latest/.
 */
@DBusInterfaceName("org.mpris.MediaPlayer2")
interface MediaPlayer2 : DBusInterface {
    fun Raise()
    fun Quit()

    @DBusBoundProperty(name = "Identity")
    fun getIdentity(): String

    @DBusBoundProperty(name = "DesktopEntry")
    fun getDesktopEntry(): String

    @DBusBoundProperty(name = "SupportedUriSchemes")
    fun getSupportedUriSchemes(): Array<String>

    @DBusBoundProperty(name = "SupportedMimeTypes")
    fun getSupportedMimeTypes(): Array<String>

    @DBusBoundProperty(name = "CanQuit")
    fun getCanQuit(): Boolean

    @DBusBoundProperty(name = "CanRaise")
    fun getCanRaise(): Boolean

    @DBusBoundProperty(name = "HasTrackList")
    fun getHasTrackList(): Boolean
}

/**
 * MPRIS2 player interface.
 *
 * The property getters deliberately use JavaBean-style names because dbus-java
 * derives the D-Bus property names from them.
 */
@Suppress("TooManyFunctions")
@DBusInterfaceName("org.mpris.MediaPlayer2.Player")
interface MediaPlayer2Player : DBusInterface {
    fun Next()
    fun Previous()
    fun Pause()
    fun PlayPause()
    fun Stop()
    fun Play()
    fun Seek(offset: Long)
    fun SetPosition(trackId: DBusPath, position: Long)
    fun OpenUri(uri: String)

    @DBusBoundProperty(name = "PlaybackStatus")
    fun getPlaybackStatus(): String

    @DBusBoundProperty(name = "LoopStatus")
    fun getLoopStatus(): String

    @DBusBoundProperty(name = "LoopStatus")
    fun setLoopStatus(status: String)

    @DBusBoundProperty(name = "Rate")
    fun getRate(): Double

    @DBusBoundProperty(name = "Rate")
    fun setRate(rate: Double)

    @DBusBoundProperty(name = "Shuffle")
    fun getShuffle(): Boolean

    @DBusBoundProperty(name = "Shuffle")
    fun setShuffle(shuffle: Boolean)

    @DBusBoundProperty(name = "Metadata", type = MetadataMap::class)
    fun getMetadata(): Map<String, Variant<*>>

    @DBusBoundProperty(name = "Volume")
    fun getVolume(): Double

    @DBusBoundProperty(name = "Volume")
    fun setVolume(volume: Double)

    @DBusBoundProperty(name = "Position")
    fun getPosition(): Long

    @DBusBoundProperty(name = "MinimumRate")
    fun getMinimumRate(): Double

    @DBusBoundProperty(name = "MaximumRate")
    fun getMaximumRate(): Double

    @DBusBoundProperty(name = "CanGoNext")
    fun getCanGoNext(): Boolean

    @DBusBoundProperty(name = "CanGoPrevious")
    fun getCanGoPrevious(): Boolean

    @DBusBoundProperty(name = "CanPlay")
    fun getCanPlay(): Boolean

    @DBusBoundProperty(name = "CanPause")
    fun getCanPause(): Boolean

    @DBusBoundProperty(name = "CanSeek")
    fun getCanSeek(): Boolean

    @DBusBoundProperty(name = "CanControl")
    fun getCanControl(): Boolean

    class Seeked(path: String, position: Long) : DBusSignal(path, position)
}

/** Explicit D-Bus type for the MPRIS metadata dictionary (`a{sv}`). */
interface MetadataMap : TypeRef<Map<String, Variant<*>>>
