package com.kb.airplay;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.util.Log;
import android.view.Surface;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Arrays;

/** Hardware H.264 decode straight to the surface. Every frame is shown as soon as it is decoded: latency over smoothness. */
final class VideoSink {
    interface SizeListener { void onSize(int width, int height); }

    private static final int MAX_PENDING = 30;
    private final SizeListener sizeListener;
    private final ArrayDeque<byte[]> pending = new ArrayDeque<>();
    private final ArrayDeque<Integer> freeInputs = new ArrayDeque<>();
    private Surface surface;
    private MediaCodec codec;
    private byte[] config;

    VideoSink(SizeListener l) { sizeListener = l; }

    synchronized void setSurface(Surface s) {
        surface = s;
        closeCodec();
        if (s != null && config != null) open();
    }

    synchronized void push(byte[] packet) {
        boolean isConfig = packet.length > 4 && (packet[4] & 0x1F) == 7;
        if (isConfig) {
            // New SPS/PPS: stream start, rotation or a resolution change.
            if (codec != null && Arrays.equals(packet, config)) return;
            config = packet;
            closeCodec();
            if (surface != null) open();
            return;
        }
        if (codec == null) return;
        if (pending.size() >= MAX_PENDING) pending.clear(); // decoder stalled: drop to the newest rather than fall behind
        pending.add(packet);
        pump();
    }

    synchronized void stop() {
        config = null;
        closeCodec();
    }

    synchronized void release() { stop(); }

    private void open() {
        try {
            MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, 1920, 1080);
            f.setInteger(MediaFormat.KEY_LOW_LATENCY, 1);
            f.setInteger(MediaFormat.KEY_PRIORITY, 0);
            f.setInteger("vendor.low-latency.enable", 1);
            final MediaCodec c = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            c.setCallback(new MediaCodec.Callback() {
                @Override public void onInputBufferAvailable(MediaCodec mc, int index) {
                    synchronized (VideoSink.this) {
                        if (mc != codec) return;
                        freeInputs.add(index);
                        pump();
                    }
                }
                @Override public void onOutputBufferAvailable(MediaCodec mc, int index, MediaCodec.BufferInfo info) {
                    try { mc.releaseOutputBuffer(index, true); } catch (IllegalStateException ignored) { }
                }
                @Override public void onError(MediaCodec mc, MediaCodec.CodecException e) {
                    Log.e(MainActivity.TAG, "decoder error", e);
                    synchronized (VideoSink.this) { if (mc == codec) closeCodec(); }
                }
                @Override public void onOutputFormatChanged(MediaCodec mc, MediaFormat format) {
                    int w = format.getInteger(MediaFormat.KEY_WIDTH), h = format.getInteger(MediaFormat.KEY_HEIGHT);
                    if (format.containsKey("crop-right")) {
                        w = format.getInteger("crop-right") - format.getInteger("crop-left") + 1;
                        h = format.getInteger("crop-bottom") - format.getInteger("crop-top") + 1;
                    }
                    Log.i(MainActivity.TAG, "video " + w + "x" + h);
                    sizeListener.onSize(w, h);
                }
            });
            c.configure(f, surface, null, 0);
            codec = c;
            pending.clear();
            freeInputs.clear();
            pending.add(config);
            c.start();
        } catch (Exception e) {
            Log.e(MainActivity.TAG, "decoder open failed", e);
            codec = null;
        }
    }

    private void pump() {
        while (codec != null && !pending.isEmpty() && !freeInputs.isEmpty()) {
            byte[] p = pending.poll();
            int i = freeInputs.poll();
            try {
                ByteBuffer b = codec.getInputBuffer(i);
                if (b == null || b.capacity() < p.length) { codec.queueInputBuffer(i, 0, 0, 0, 0); continue; }
                b.clear();
                b.put(p);
                codec.queueInputBuffer(i, 0, p.length, System.nanoTime() / 1000, p == config ? MediaCodec.BUFFER_FLAG_CODEC_CONFIG : 0);
            } catch (IllegalStateException e) {
                Log.e(MainActivity.TAG, "decoder feed failed", e);
                closeCodec();
            }
        }
    }

    private void closeCodec() {
        pending.clear();
        freeInputs.clear();
        MediaCodec c = codec;
        codec = null;
        if (c != null) {
            try { c.stop(); } catch (Exception ignored) { }
            try { c.release(); } catch (Exception ignored) { }
        }
    }
}
