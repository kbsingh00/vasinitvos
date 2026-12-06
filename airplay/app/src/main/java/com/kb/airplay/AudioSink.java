package com.kb.airplay;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.util.Log;

import com.github.serezhka.jap2lib.rtsp.AudioStreamInfo;

import java.nio.ByteBuffer;

/** Mirroring audio is AAC-ELD, 44.1 kHz stereo. Anything else is ignored. A failure here never touches the picture. */
final class AudioSink {
    private MediaCodec codec;
    private AudioTrack track;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private boolean failed;
    private long packets, decoded;

    synchronized void format(AudioStreamInfo s) {
        release();
        failed = s.getCompressionType() != AudioStreamInfo.CompressionType.AAC_ELD;
        Log.i(MainActivity.TAG, "audio " + s.getCompressionType() + " " + s.getAudioFormat());
    }

    synchronized void push(byte[] packet) {
        if (failed) return;
        try {
            if (codec == null) open();
            int in = codec.dequeueInputBuffer(5000);
            if (in >= 0) {
                ByteBuffer b = codec.getInputBuffer(in);
                b.clear();
                b.put(packet);
                codec.queueInputBuffer(in, 0, packet.length, System.nanoTime() / 1000, 0);
            }
            int out;
            while ((out = codec.dequeueOutputBuffer(info, 0)) >= 0) {
                ByteBuffer pcm = codec.getOutputBuffer(out);
                if (pcm != null && info.size > 0) track.write(pcm, info.size, AudioTrack.WRITE_NON_BLOCKING);
                codec.releaseOutputBuffer(out, false);
                decoded += info.size;
            }
            if (++packets % 1000 == 0) { // about every 11 s: enough to see from logcat whether sound is flowing
                Log.i(MainActivity.TAG, "audio packets " + packets + ", pcm bytes " + decoded);
            }
        } catch (Exception e) {
            Log.e(MainActivity.TAG, "audio failed, muting", e);
            release();
            failed = true;
        }
    }

    private void open() throws Exception {
        MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 44100, 2);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectELD);
        f.setByteBuffer("csd-0", ByteBuffer.wrap(new byte[]{(byte) 0xF8, (byte) 0xE8, 0x50, 0x00})); // AAC-ELD, 44.1 kHz, stereo, 480 samples
        codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        codec.configure(f, null, null, 0);
        codec.start();
        int min = AudioTrack.getMinBufferSize(44100, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
        track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(44100).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(min * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setSessionId(AudioManager.AUDIO_SESSION_ID_GENERATE)
                .build();
        track.play();
    }

    synchronized void release() {
        if (codec != null) { try { codec.stop(); codec.release(); } catch (Exception ignored) { } codec = null; }
        if (track != null) { try { track.release(); } catch (Exception ignored) { } track = null; }
    }
}
