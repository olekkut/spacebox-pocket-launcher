package app.pocketfoundry.core.game

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import app.pocketfoundry.core.system.Paths
import app.pocketfoundry.core.system.TAG
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

/**
 * Spacebox's sound. Its OpenAL Soft (1.23, bundled in the game) can play through PulseAudio, ALSA, nothing, or into a
 * WAV file: the runtime has no sound server, so the "wave" output writes into a named pipe ([fifo]), and this plays
 * what comes out of it on Android, as AudioBridge does for SDL. OpenAL Soft paces the wave output in real time.
 */
object SpaceboxAudio {
    private const val RATE = 48_000
    /** The lag to the speaker, in frames: OpenAL Soft's own mixing period is 1024 at this rate. */
    private const val LAG_FRAMES = 2048
    private const val READ_FRAMES = 1024
    private const val WAVE_FORMAT_PCM = 1
    private const val WAVE_FORMAT_FLOAT = 3
    private const val WAVE_FORMAT_EXTENSIBLE = 0xFFFE

    @Volatile private var reader: Thread? = null

    fun fifo(paths: Paths) = File(paths.tmp, "spacebox-audio.wav")
    private fun config(paths: Paths) = File(paths.tmp, "spacebox-alsoft.conf")

    /** What the game is started with: OpenAL Soft reads its settings from ALSOFT_CONF. */
    fun environment(paths: Paths) = mapOf("ALSOFT_CONF" to config(paths).path, "ALSOFT_DRIVERS" to "wave")

    /** Before the game: the pipe, OpenAL Soft's settings, and the thread that plays what comes through. */
    @Synchronized
    fun start(paths: Paths) {
        val fifo = fifo(paths)
        if (!isFifo(fifo)) {
            fifo.delete()
            try {
                Os.mkfifo(fifo.path, 0x180)   // 0600
            } catch (e: ErrnoException) {
                Log.w(TAG, "No pipe for the game's sound: $e")
                return
            }
        }
        config(paths).writeText("""
            [general]
            drivers = wave
            channels = stereo
            sample-type = float32
            frequency = $RATE
            period_size = 1024
            [wave]
            file = ${fifo.path}
        """.trimIndent() + "\n")
        if (reader?.isAlive == true) return
        reader = thread(name = "spacebox-audio", isDaemon = true) {
            while (true) {
                try {
                    // Blocks till the game opens its audio device; ends when it closes it.
                    DataInputStream(FileInputStream(fifo).buffered(64 * 1024)).use(::play)
                } catch (e: IOException) {
                    Log.w(TAG, "Spacebox audio stream ended: $e")
                    Thread.sleep(500)
                }
            }
        }
    }

    private fun isFifo(file: File) = try {
        OsConstants.S_ISFIFO(Os.stat(file.path).st_mode)
    } catch (e: ErrnoException) {
        false
    }

    class Format(val rate: Int, val channels: Int, val float: Boolean, val bits: Int)

    private fun play(input: DataInputStream) {
        val format = readHeader(input)
        val track = newTrack(format)
        Log.i(TAG, "Spacebox audio: ${format.rate} Hz, ${format.channels} channels, " +
                   "${if (format.float) "float" else "${format.bits}-bit"}")
        val frameBytes = format.channels * format.bits / 8
        val bytes = ByteArray(frameBytes * READ_FRAMES)
        track.play()
        try {
            if (format.float) {
                val samples = FloatArray(bytes.size / 4)
                val view = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                while (true) {
                    input.readFully(bytes)
                    view.rewind()
                    view.get(samples)
                    track.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
                }
            } else {
                while (true) {
                    input.readFully(bytes)
                    track.write(bytes, 0, bytes.size, AudioTrack.WRITE_BLOCKING)
                }
            }
        } catch (e: EOFException) {
            // The game closed its audio device.
        } finally {
            track.stop()
            track.release()
        }
    }

    /** A WAV header as OpenAL Soft's wave output writes it: RIFF, then chunks, fmt among them, up to data. */
    internal fun readHeader(input: DataInputStream): Format {
        val head = ByteArray(12)
        input.readFully(head)
        if (String(head, 0, 4, Charsets.US_ASCII) != "RIFF" || String(head, 8, 4, Charsets.US_ASCII) != "WAVE") {
            throw IOException("Not a WAV stream")
        }
        var format: Format? = null
        while (true) {
            val chunk = ByteArray(8)
            input.readFully(chunk)
            val id = String(chunk, 0, 4, Charsets.US_ASCII)
            val size = ByteBuffer.wrap(chunk, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (id == "data") return format ?: throw IOException("WAV data before its format")
            val body = ByteArray(size.coerceIn(0, 1 shl 16))
            input.readFully(body)
            if (size % 2 == 1) input.skipBytes(1)
            if (id == "fmt ") {
                val b = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN)
                var tag = b.getShort(0).toInt() and 0xffff
                val channels = b.getShort(2).toInt()
                val rate = b.getInt(4)
                val bits = b.getShort(14).toInt()
                // The extensible format names the real one in its sub-format GUID's first two bytes.
                if (tag == WAVE_FORMAT_EXTENSIBLE && body.size >= 26) tag = b.getShort(24).toInt() and 0xffff
                format = Format(rate, channels, tag == WAVE_FORMAT_FLOAT, bits)
                if (tag != WAVE_FORMAT_FLOAT && tag != WAVE_FORMAT_PCM) throw IOException("WAV format $tag")
            }
        }
    }

    private fun newTrack(format: Format): AudioTrack {
        val mask = if (format.channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val encoding = if (format.float) AudioFormat.ENCODING_PCM_FLOAT else AudioFormat.ENCODING_PCM_16BIT
        val minimum = AudioTrack.getMinBufferSize(format.rate, mask, encoding)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(encoding).setSampleRate(format.rate)
                .setChannelMask(mask).build())
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_NONE)
            .setBufferSizeInBytes(maxOf(minimum, format.channels * format.bits / 8 * LAG_FRAMES))
            .build()
        track.bufferSizeInFrames = LAG_FRAMES
        return track
    }
}
