package com.dhruv.lyricmotion;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import com.dhruv.lyricmotion.core.Yuv;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Writes a silent H.264 video from frames painted one by one. Every frame carries its own time, so
 * a slow phone takes longer but never drops or repeats anything. Painting and encoding overlap on
 * two threads. Call it off the main thread.
 */
final class ClipEncoder {
    interface Painter {
        void paint(Canvas c, int frame);
    }

    interface Progress {
        /** return false to stop */
        boolean at(int frame, int frames);
    }

    static final class Stopped extends IOException {
        Stopped() {
            super("stopped");
        }
    }

    private static final long WAIT_US = 10_000;

    private ClipEncoder() {
    }

    static void write(File out, final int w, final int h, final int fps, final int frames, final Painter painter, Progress progress) throws IOException {
        MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        // grain and gradients need more than a talking head: about 0.22 bits for every pixel
        f.setInteger(MediaFormat.KEY_BIT_RATE, (int) Math.min(16_000_000L, (long) (w * (long) h * fps * 0.22)));
        f.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        f.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709);
        f.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED);
        f.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);

        final ArrayBlockingQueue<Bitmap> free = new ArrayBlockingQueue<>(2);
        final ArrayBlockingQueue<Bitmap> painted = new ArrayBlockingQueue<>(2);
        final Throwable[] failed = new Throwable[1];
        for (int i = 0; i < 2; i++) free.add(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888));
        Thread artist = new Thread("clip-painter") {
            @Override
            public void run() {
                try {
                    Canvas c = new Canvas();
                    for (int i = 0; i < frames; i++) {
                        Bitmap b = free.take();
                        c.setBitmap(b);
                        c.drawColor(0xFF000000);
                        int s = c.save();
                        painter.paint(c, i);
                        c.restoreToCount(s);
                        painted.put(b);
                    }
                } catch (InterruptedException e) {
                    // stopped from outside
                } catch (Throwable e) {
                    synchronized (failed) {
                        failed[0] = e;
                    }
                }
            }
        };

        MediaCodec codec = null;
        MediaMuxer mux = null;
        boolean muxing = false, done = false, unfinished = false;
        try {
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            codec.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            codec.start();
            mux = new MediaMuxer(out.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            artist.start();

            Yuv yuv = new Yuv(w);
            int[] px = new int[w * h];
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int sent = 0, track = -1;
            boolean ended = false;
            while (true) {
                if (!ended) {
                    int in = codec.dequeueInputBuffer(WAIT_US);
                    if (in >= 0) {
                        if (sent == frames) {
                            codec.queueInputBuffer(in, 0, 0, sent * 1_000_000L / fps, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            ended = true;
                        } else {
                            Bitmap b = next(painted, failed, artist);
                            b.getPixels(px, 0, w, 0, 0, w, h);
                            free.add(b);
                            ByteBuffer raw = codec.getInputBuffer(in);
                            int size = raw == null ? w * h * 3 / 2 : raw.capacity();
                            Image img = codec.getInputImage(in);        // this makes `raw` stale, so its size was read first
                            if (img == null) throw new IOException("this encoder does not take pictures");
                            Image.Plane[] p = img.getPlanes();
                            yuv.write(px, w, h, p[0].getBuffer(), p[0].getRowStride(), p[0].getPixelStride(),
                                    p[1].getBuffer(), p[1].getRowStride(), p[1].getPixelStride(),
                                    p[2].getBuffer(), p[2].getRowStride(), p[2].getPixelStride());
                            codec.queueInputBuffer(in, 0, size, sent * 1_000_000L / fps, 0);
                            sent++;
                            if (progress != null && !progress.at(sent, frames)) throw new Stopped();
                        }
                    }
                }
                int o = codec.dequeueOutputBuffer(info, ended ? WAIT_US : 0);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = mux.addTrack(codec.getOutputFormat());
                    mux.start();
                    muxing = true;
                } else if (o >= 0) {
                    ByteBuffer data = codec.getOutputBuffer(o);
                    boolean config = (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                    if (data != null && info.size > 0 && !config && muxing) {
                        data.position(info.offset);
                        data.limit(info.offset + info.size);
                        mux.writeSampleData(track, data, info);
                    }
                    codec.releaseOutputBuffer(o, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
            if (!muxing) throw new IOException("the encoder returned nothing");
            done = true;
        } catch (IllegalStateException e) {
            throw new IOException("video encoder failed", e);
        } finally {
            artist.interrupt();
            try {
                artist.join(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (codec != null) {
                try {
                    codec.stop();
                } catch (IllegalStateException e) {
                    // it never got going
                }
                codec.release();
            }
            if (mux != null) {
                try {
                    if (muxing) mux.stop();         // writes the index; without it the file does not open
                } catch (IllegalStateException e) {
                    done = false;
                    unfinished = true;
                }
                mux.release();
            }
            if (!done) out.delete();
        }
        if (unfinished) throw new IOException("the video file could not be finished");
    }

    private static Bitmap next(ArrayBlockingQueue<Bitmap> painted, Throwable[] failed, Thread artist) throws IOException {
        while (true) {
            Bitmap b;
            try {
                b = painted.poll(100, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                throw new Stopped();
            }
            if (b != null) return b;
            synchronized (failed) {
                if (failed[0] != null) throw new IOException("could not paint a frame", failed[0]);
            }
            if (!artist.isAlive() && painted.isEmpty()) throw new IOException("painting ended early");
        }
    }
}
